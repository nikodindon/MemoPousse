from concurrent.futures import ThreadPoolExecutor
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient

from app.config import Settings
from app.main import create_app

TOKEN = "test-token-" + "x" * 32


@pytest.fixture
def settings(tmp_path):
    return Settings(TOKEN, tmp_path / "notes.sqlite3")


@pytest.fixture
def client(settings):
    with TestClient(create_app(settings)) as client:
        client.headers["Authorization"] = f"Bearer {TOKEN}"
        yield client


def note(**changes):
    return {
        "id": str(uuid4()),
        "original_text": "  Le Japon possède 47 préfectures. 🌱\n",
        "language": "fr",
        **changes,
    }


def test_health_and_authentication(client):
    assert client.get("/health").json() == {"status": "ok"}
    assert client.get("/ready").status_code == 200
    for auth in ["", "Bearer wrong", "Basic invalid", "Bearer échec"]:
        # HTTP headers are Latin-1 bytes on the wire.
        headers = {"Authorization": auth.encode("latin-1")}
        for path in ["/api/v1/ingestions", "/api/v1/export", "/ready"]:
            assert client.get(path, headers=headers).status_code == 401
        assert client.post("/api/v1/ingestions", json=note(), headers=headers).status_code == 401


def test_capture_persistence_and_lossless_source(client, settings):
    payload = note()
    result = client.post("/api/v1/ingestions", json=payload)
    assert result.status_code == 201
    assert result.json()["original_text"] == payload["original_text"]
    assert result.headers["cache-control"] == "no-store"
    with TestClient(create_app(settings)) as reopened:
        reopened.headers["Authorization"] = f"Bearer {TOKEN}"
        assert reopened.get(f"/api/v1/ingestions/{payload['id']}").json() == result.json()
        assert len(reopened.get("/api/v1/ingestions").json()) == 1


def test_idempotence_conflict_and_concurrent_retry(client):
    payload = note()
    with ThreadPoolExecutor(max_workers=4) as pool:
        statuses = list(
            pool.map(
                lambda _: client.post("/api/v1/ingestions", json=payload).status_code, range(8)
            )
        )
    assert statuses.count(201) == 1
    assert statuses.count(200) == 7
    assert len(client.get("/api/v1/ingestions").json()) == 1
    assert (
        client.post("/api/v1/ingestions", json={**payload, "original_text": "other"}).status_code
        == 409
    )


@pytest.mark.parametrize(
    "changes",
    [
        {"original_text": ""},
        {"original_text": " \n\t"},
        {"original_text": "a" * 20001},
        {"id": "bad"},
        {"language": "french"},
        {"owner": "other-user"},
    ],
)
def test_payload_validation(client, changes):
    assert client.post("/api/v1/ingestions", json=note(**changes)).status_code == 422


def test_edit_conflict_delete_and_export(client):
    payload = note()
    client.post("/api/v1/ingestions", json=payload)
    path = f"/api/v1/ingestions/{payload['id']}"
    edited = client.patch(path, json={"text": "Une correction", "revision": 1})
    assert edited.status_code == 200
    assert edited.json()["revision"] == 2
    assert edited.json()["original_text"] == payload["original_text"]
    assert client.patch(path, json={"text": "écrasement ancien", "revision": 1}).status_code == 409
    assert client.post("/api/v1/ingestions", json=payload).json()["text"] == "Une correction"
    exported = client.get("/api/v1/export").json()
    assert exported["schema_version"] == 1
    assert exported["captures"][0]["text"] == "Une correction"
    assert client.delete(path, params={"revision": 1}).status_code == 409
    assert client.delete(path, params={"revision": 2}).status_code == 204
    assert client.get(path).status_code == 404
    assert client.get("/api/v1/export").json()["captures"] == []


def test_pagination_and_missing(client):
    for _ in range(3):
        client.post("/api/v1/ingestions", json=note())
    assert len(client.get("/api/v1/ingestions?limit=2").json()) == 2
    assert len(client.get("/api/v1/ingestions?limit=2&offset=2").json()) == 1
    for query in ["limit=101", "limit=0", "offset=-1"]:
        assert client.get(f"/api/v1/ingestions?{query}").status_code == 422
    path = f"/api/v1/ingestions/{uuid4()}"
    assert client.get(path).status_code == 404
    assert client.patch(path, json={"text": "hello", "revision": 1}).status_code == 404
    assert client.delete(path, params={"revision": 1}).status_code == 404


def test_separate_deployments_do_not_share_data(client, tmp_path):
    client.post("/api/v1/ingestions", json=note())
    with TestClient(create_app(Settings("y" * 32, tmp_path / "other.sqlite3"))) as other:
        assert (
            other.get(
                "/api/v1/ingestions", headers={"Authorization": f"Bearer {TOKEN}"}
            ).status_code
            == 401
        )
        assert (
            other.get("/api/v1/ingestions", headers={"Authorization": "Bearer " + "y" * 32}).json()
            == []
        )


def test_configuration_requires_explicit_secret(monkeypatch):
    monkeypatch.delenv("MEMOPOUSSE_API_TOKEN", raising=False)
    with pytest.raises(ValueError, match="MEMOPOUSSE_API_TOKEN"):
        with TestClient(create_app()):
            pass
