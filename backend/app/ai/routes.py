"""Authenticated /api/v1 extraction controls; provider destinations remain admin-owned."""

from typing import Annotated, Literal
from uuid import UUID

from fastapi import APIRouter, Depends, Query, Request, Response

from app.ai.models import AnalysisRequest, Consent, ResultReview
from app.ai.storage import AIStore, Problem
from app.models import SQLITE_MAX_REVISION


def router(authenticate):
    routes = APIRouter(prefix="/api/v1", dependencies=[Depends(authenticate)])

    def queue(request: Request):
        return request.app.state.ai

    database = Annotated[AIStore, Depends(queue)]

    @routes.get("/ai/config")
    def configuration(db: database):
        return db.configuration()

    @routes.put("/ai/consent")
    def consent(payload: Consent, db: database):
        return db.configure(payload)

    @routes.get("/ingestions/{capture_id}/analysis")
    def status(capture_id: UUID, db: database):
        return db.status(str(capture_id))

    @routes.post("/ingestions/{capture_id}/analysis", status_code=202)
    def analyse(capture_id: UUID, payload: AnalysisRequest, db: database):
        db.enqueue(str(capture_id), payload)
        return db.status(str(capture_id))

    @routes.post("/ingestions/{capture_id}/analysis/retry", status_code=202)
    def retry(capture_id: UUID, payload: AnalysisRequest, db: database):
        db.enqueue(str(capture_id), payload, retry=True)
        return db.status(str(capture_id))

    @routes.get("/ai/results")
    def results(
        db: database,
        kind: Literal["knowledge", "explore_topic", "personal_reflection"],
        limit: Annotated[int, Query(ge=1, le=25)] = 25,
        offset: Annotated[int, Query(ge=0)] = 0,
    ):
        return {"items": db.results(kind, limit, offset), "limit": limit, "offset": offset}

    @routes.post("/ai/results/{result_id}/review")
    @routes.patch("/ai/results/{result_id}")
    def review(result_id: UUID, payload: ResultReview, db: database):
        return db.review(str(result_id), payload)

    @routes.delete("/ai/results/{result_id}", status_code=204)
    def delete(
        result_id: UUID,
        db: database,
        revision: Annotated[int, Query(ge=1, le=SQLITE_MAX_REVISION)],
    ):
        db.delete_result(str(result_id), revision)
        return Response(status_code=204)

    @routes.get("/ai/metrics")
    def metrics(db: database):
        return db.metrics()

    return routes


def problem_response(request, error: Problem):
    # Fixed codes only. No provider body or user data is exposed through errors.
    from fastapi.responses import JSONResponse

    return JSONResponse(
        status_code=error.status,
        content={"detail": error.code},
        headers={"Retry-After": "60"} if error.status == 429 else {},
    )
