import asyncio
import sqlite3
from contextlib import asynccontextmanager
from datetime import UTC, datetime
from secrets import compare_digest
from typing import Annotated
from uuid import UUID

from fastapi import Depends, FastAPI, HTTPException, Query, Request, Response
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from app.ai.routes import problem_response, router
from app.ai.storage import AIStore, Problem
from app.cards.routes import router as card_router
from app.cards.storage import CardStore
from app.config import Settings
from app.models import (
    SQLITE_MAX_REVISION,
    Capture,
    CaptureCreate,
    CapturePatch,
    Tombstone,
    TombstoneCreate,
)
from app.storage import Store
from app.stt.routes import router as stt_router
from app.stt.storage import AudioStore

bearer = HTTPBearer(auto_error=False)


def create_app(settings: Settings | None = None) -> FastAPI:
    @asynccontextmanager
    async def lifespan(application: FastAPI):
        application.state.settings = settings or Settings.from_environment()
        application.state.store = Store(application.state.settings.database_path)
        application.state.ai = AIStore(application.state.store, application.state.settings.ai)
        application.state.cards = CardStore(
            application.state.store,
            application.state.settings.ai,
            application.state.settings.cards_enabled,
            register=True,
        )
        application.state.audio = AudioStore(
            application.state.store, application.state.settings.stt
        )
        application.state.audio_uploads = asyncio.Semaphore(2)
        yield

    application = FastAPI(title="MemoPousse", version="0.4.0", lifespan=lifespan)

    def authenticate(
        request: Request,
        credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(bearer)],
    ):
        expected = request.app.state.settings.api_token
        if credentials is None or not compare_digest(
            credentials.credentials.encode(), expected.encode()
        ):
            raise HTTPException(401, "Invalid credentials", headers={"WWW-Authenticate": "Bearer"})

    def store(request: Request) -> Store:
        return request.app.state.store

    database = Annotated[Store, Depends(store)]
    protected = [Depends(authenticate)]
    application.add_exception_handler(Problem, problem_response)
    application.include_router(router(authenticate))
    application.include_router(stt_router(authenticate))
    application.include_router(card_router(authenticate))

    @application.middleware("http")
    async def privacy_headers(request: Request, call_next):
        response = await call_next(request)
        response.headers["Cache-Control"] = "no-store"
        response.headers["X-Content-Type-Options"] = "nosniff"
        return response

    @application.get("/health")
    def health():
        return {"status": "ok"}

    @application.get("/ready", dependencies=protected)
    def ready(db: database):
        try:
            with db.connect() as connection:
                connection.execute("SELECT id FROM captures LIMIT 1").fetchone()
                connection.execute("SELECT id FROM sync_tombstones LIMIT 1").fetchone()
                connection.execute("SELECT id FROM ai_jobs LIMIT 1").fetchone()
                connection.execute("SELECT day FROM ai_daily_usage LIMIT 1").fetchone()
                if connection.execute("PRAGMA user_version").fetchone()[0] != Store.schema_version:
                    raise HTTPException(503, "Database unavailable")
        except sqlite3.Error:
            raise HTTPException(503, "Database unavailable") from None
        return {"status": "ready", "sync_protocol": 1, "ai_protocol": 1, "audio_protocol": 1}

    @application.post("/api/v1/ingestions", response_model=Capture, dependencies=protected)
    def create_capture(payload: CaptureCreate, response: Response, request: Request, db: database):
        now = datetime.now(UTC).isoformat()
        with db.connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            if connection.execute(
                "SELECT 1 FROM sync_tombstones WHERE id=?", (str(payload.id),)
            ).fetchone():
                raise HTTPException(410, "Capture permanently deleted")
            cursor = connection.execute(
                "INSERT OR IGNORE INTO captures VALUES (?, ?, ?, ?, ?, ?, 1)",
                (
                    str(payload.id),
                    payload.original_text,
                    payload.original_text,
                    payload.language,
                    now,
                    now,
                ),
            )
            created = cursor.rowcount == 1
            row = connection.execute(
                "SELECT * FROM captures WHERE id=?", (str(payload.id),)
            ).fetchone()
            if row["original_text"] != payload.original_text or row["language"] != payload.language:
                raise HTTPException(409, "Capture ID already used for different content")
            if created:
                request.app.state.ai.on_capture_created(connection, row, payload.captured_at)
        response.status_code = 201 if created else 200
        return dict(row)

    @application.get("/api/v1/ingestions", response_model=list[Capture], dependencies=protected)
    def list_captures(
        db: database,
        limit: Annotated[int, Query(ge=1, le=100)] = 50,
        offset: Annotated[int, Query(ge=0)] = 0,
    ):
        with db.connect() as connection:
            return [
                dict(row)
                for row in connection.execute(
                    "SELECT * FROM captures ORDER BY created_at DESC, id LIMIT ? OFFSET ?",
                    (limit, offset),
                )
            ]

    @application.get(
        "/api/v1/ingestions/{capture_id}", response_model=Capture, dependencies=protected
    )
    def get_capture(capture_id: UUID, db: database):
        with db.connect() as connection:
            row = connection.execute(
                "SELECT * FROM captures WHERE id=?", (str(capture_id),)
            ).fetchone()
        if row is None:
            raise HTTPException(404, "Capture not found")
        return dict(row)

    @application.patch(
        "/api/v1/ingestions/{capture_id}", response_model=Capture, dependencies=protected
    )
    def edit_capture(capture_id: UUID, payload: CapturePatch, db: database):
        with db.connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            result = connection.execute(
                "UPDATE captures SET text=?, updated_at=?, revision=revision+1 "
                "WHERE id=? AND revision=? AND revision<?",
                (
                    payload.text,
                    datetime.now(UTC).isoformat(),
                    str(capture_id),
                    payload.revision,
                    SQLITE_MAX_REVISION,
                ),
            )
            if result.rowcount != 1:
                exists = connection.execute(
                    "SELECT 1 FROM captures WHERE id=?", (str(capture_id),)
                ).fetchone()
                raise HTTPException(
                    409 if exists else 404, "Revision conflict or capture not found"
                )
            AIStore.invalidate(connection, str(capture_id))
            return dict(
                connection.execute(
                    "SELECT * FROM captures WHERE id=?", (str(capture_id),)
                ).fetchone()
            )

    @application.delete("/api/v1/ingestions/{capture_id}", status_code=204, dependencies=protected)
    def delete_capture(
        capture_id: UUID,
        db: database,
        revision: Annotated[int, Query(ge=1, le=SQLITE_MAX_REVISION)],
    ):
        with db.connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            result = connection.execute(
                "DELETE FROM captures WHERE id=? AND revision=?", (str(capture_id), revision)
            )
            if result.rowcount != 1:
                exists = connection.execute(
                    "SELECT 1 FROM captures WHERE id=?", (str(capture_id),)
                ).fetchone()
                raise HTTPException(
                    409 if exists else 404, "Revision conflict or capture not found"
                )
            connection.execute(
                "INSERT INTO sync_tombstones VALUES (?, ?, ?)",
                (str(capture_id), revision, datetime.now(UTC).isoformat()),
            )
        return Response(status_code=204)

    @application.post("/api/v1/sync/tombstones", response_model=Tombstone, dependencies=protected)
    def tombstone(payload: TombstoneCreate, response: Response, db: database):
        capture_id = str(payload.id)
        with db.connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            old = connection.execute(
                "SELECT * FROM sync_tombstones WHERE id=?", (capture_id,)
            ).fetchone()
            if old:
                # Already deleted: safe regardless of a stale client's revision.
                return {"id": capture_id, "revision": old["revision"]}
            row = connection.execute(
                "SELECT revision FROM captures WHERE id=?", (capture_id,)
            ).fetchone()
            if row and row["revision"] != payload.revision:
                raise HTTPException(409, "Revision conflict")
            connection.execute(
                "INSERT INTO sync_tombstones VALUES (?, ?, ?)",
                (capture_id, payload.revision, datetime.now(UTC).isoformat()),
            )
            connection.execute("DELETE FROM captures WHERE id=?", (capture_id,))
        response.status_code = 201
        return {"id": capture_id, "revision": payload.revision}

    @application.get("/api/v1/export", dependencies=protected)
    def export(db: database):
        with db.connect() as connection:
            rows = connection.execute("SELECT * FROM captures ORDER BY created_at, id").fetchall()
        return {"schema_version": 1, "captures": [dict(row) for row in rows]}

    return application


app = create_app()
