import sqlite3
from concurrent.futures import ThreadPoolExecutor
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient

from app.config import Settings
from app.main import create_app
from app.storage import Store

TOKEN = "synthetic-sync-token-" + "x" * 32


@pytest.fixture
def settings(tmp_path):
    return Settings(TOKEN, tmp_path / "sync.db")


@pytest.fixture
def client(settings):
    with TestClient(create_app(settings)) as client:
        client.headers["Authorization"] = "Bearer " + TOKEN
        yield client


def payload():
    return {"id": str(uuid4()), "original_text": "  Source 🌱\n", "language": "fr"}


def delete(client, note, revision=1):
    return client.post("/api/v1/sync/tombstones", json={"id": note["id"], "revision": revision})


def test_delete_before_create_and_late_retries(client):
    note = payload()
    assert delete(client, note).status_code == 201
    for _ in range(3):
        assert client.post("/api/v1/ingestions", json=note).status_code == 410
        assert delete(client, note).status_code == 200
    assert client.get("/api/v1/export").json()["captures"] == []


def test_lost_create_response_and_delete_response(client):
    note = payload()
    assert client.post("/api/v1/ingestions", json=note).status_code == 201
    replay = client.post("/api/v1/ingestions", json=note)
    assert replay.status_code == 200 and replay.json()["id"] == note["id"]
    assert len(client.get("/api/v1/ingestions").json()) == 1
    assert delete(client, note).json()["deleted"] is True
    assert delete(client, note).status_code == 200
    assert client.post("/api/v1/ingestions", json=note).status_code == 410


def test_remote_revision_conflict_never_deletes(client):
    note = payload()
    client.post("/api/v1/ingestions", json=note)
    path = "/api/v1/ingestions/" + note["id"]
    assert client.patch(path, json={"text": "Remote change", "revision": 1}).status_code == 200
    assert delete(client, note).status_code == 409
    assert client.get(path).json()["text"] == "Remote change"
    assert delete(client, note, 2).status_code == 201
    # Lost confirmation of a separately resolved conflict: already deleted is safe.
    assert delete(client, note, 1).json()["deleted"] is True
    assert client.post("/api/v1/ingestions", json=note).status_code == 410


def test_concurrent_create_delete_and_restart(client, settings):
    for _ in range(12):
        note = payload()
        with ThreadPoolExecutor(max_workers=4) as pool:
            futures = [
                pool.submit(client.post, "/api/v1/ingestions", json=note),
                pool.submit(delete, client, note),
                pool.submit(delete, client, note),
            ]
            responses = [f.result() for f in futures]
        assert responses[0].status_code in (201, 410)
        assert all(r.status_code in (200, 201) for r in responses[1:])
        assert client.post("/api/v1/ingestions", json=note).status_code == 410
    with TestClient(create_app(settings)) as reopened:
        reopened.headers["Authorization"] = "Bearer " + TOKEN
        assert reopened.post("/api/v1/ingestions", json=note).status_code == 410
        assert reopened.get("/api/v1/export").json()["captures"] == []


def test_old_delete_also_prevents_resurrection(client):
    note = payload()
    client.post("/api/v1/ingestions", json=note)
    assert (
        client.delete("/api/v1/ingestions/" + note["id"], params={"revision": 1}).status_code == 204
    )
    assert client.post("/api/v1/ingestions", json=note).status_code == 410


@pytest.mark.parametrize(
    "changes",
    [
        {"id": "bad"},
        {"revision": 0},
        {"revision": True},
        {"revision": "1"},
        {"protocol_version": 2},
        {"unknown": 1},
    ],
)
def test_tombstone_validation(client, changes):
    assert (
        client.post(
            "/api/v1/sync/tombstones", json={"id": str(uuid4()), "revision": 1, **changes}
        ).status_code
        == 422
    )


def test_auth_and_protocol(client):
    assert client.get("/ready").json()["sync_protocol"] == 1
    for auth in ("", "Bearer wrong"):
        assert (
            client.post(
                "/api/v1/sync/tombstones",
                json={"id": str(uuid4()), "revision": 1},
                headers={"Authorization": auth},
            ).status_code
            == 401
        )


def test_migration_preserves_v1_and_is_reproducible(tmp_path):
    path = tmp_path / "old.db"
    note = payload()
    with sqlite3.connect(path) as db:
        db.execute(
            "CREATE TABLE captures (id TEXT PRIMARY KEY, original_text TEXT NOT NULL, "
            "text TEXT NOT NULL, language TEXT NOT NULL, created_at TEXT NOT NULL, "
            "updated_at TEXT NOT NULL, revision INTEGER NOT NULL DEFAULT 1)"
        )
        db.execute(
            "INSERT INTO captures VALUES (?, ?, ?, ?, ?, ?, ?)",
            (note["id"], note["original_text"], "edited", "fr", "2025-01-01", "2025-01-02", 2),
        )
        db.execute("PRAGMA user_version=1")
    for _ in range(2):
        with Store(path).connect() as db:
            row = db.execute("SELECT * FROM captures").fetchone()
            assert row["id"] == note["id"] and row["original_text"] == note["original_text"]
            assert row["text"] == "edited" and row["revision"] == 2
            assert db.execute("PRAGMA user_version").fetchone()[0] == Store.schema_version
            assert db.execute("SELECT COUNT(*) FROM sync_tombstones").fetchone()[0] == 0


def test_ready_requires_real_sync_schema(client, settings):
    with Store(settings.database_path).connect() as db:
        db.execute("DROP TABLE sync_tombstones")
    assert client.get("/ready").status_code == 503


@pytest.mark.parametrize("revision", [2**63, 10**100])
@pytest.mark.parametrize("operation", ["tombstone", "patch", "delete"])
def test_revisions_outside_sqlite_range_are_rejected(client, revision, operation):
    capture_id = str(uuid4())
    if operation == "tombstone":
        response = client.post(
            "/api/v1/sync/tombstones", json={"id": capture_id, "revision": revision}
        )
    elif operation == "patch":
        response = client.patch(
            "/api/v1/ingestions/" + capture_id, json={"text": "Synthetic", "revision": revision}
        )
    else:
        response = client.delete("/api/v1/ingestions/" + capture_id, params={"revision": revision})
    assert response.status_code == 422


def test_revision_exhaustion_never_overflows_or_changes_source(client, settings):
    note = payload()
    client.post("/api/v1/ingestions", json=note)
    with Store(settings.database_path).connect() as db:
        db.execute("UPDATE captures SET revision=? WHERE id=?", (2**63 - 1, note["id"]))
    path = "/api/v1/ingestions/" + note["id"]
    assert (
        client.patch(path, json={"text": "No overflow", "revision": 2**63 - 1}).status_code == 409
    )
    assert client.get(path).json()["original_text"] == note["original_text"]
    assert client.get(path).json()["revision"] == 2**63 - 1
    assert delete(client, note, 2**63 - 1).status_code == 201
    assert client.post("/api/v1/ingestions", json=note).status_code == 410
