"""Authenticated, asynchronous proposal endpoints. No client-selected provider URL."""

from uuid import UUID

from fastapi import APIRouter, Depends, Request, Response

from app.cards.models import ProposalRequest


def router(authenticate):
    routes = APIRouter(prefix="/api/v1", dependencies=[Depends(authenticate)])

    @routes.get("/ai/cards/config")
    def configuration(request: Request):
        return request.app.state.cards.configuration()

    @routes.post("/knowledge/{result_id}/card-proposals", status_code=202)
    def create(result_id: UUID, body: ProposalRequest, request: Request):
        return request.app.state.cards.enqueue(str(result_id), body)

    @routes.get("/knowledge/{result_id}/card-proposals")
    def listing(result_id: UUID, request: Request):
        return request.app.state.cards.requests(str(result_id))

    @routes.get("/ai/card-requests/{request_id}")
    def status(request_id: UUID, request: Request):
        return request.app.state.cards.status(str(request_id))

    @routes.post("/ai/card-requests/{request_id}/validate")
    def validate(request_id: UUID, request: Request, response: Response):
        # Freshness check before local acceptance; not a distributed transaction.
        return request.app.state.cards.status(str(request_id))

    return routes
