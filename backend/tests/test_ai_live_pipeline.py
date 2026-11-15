"""Opt-in real-provider pipeline; own temporary SQLite, token and worker only."""

import hashlib
import os
import secrets
import subprocess
import sys
import tempfile
import time
from dataclasses import replace
from datetime import UTC, datetime
from pathlib import Path
from uuid import uuid4

from fastapi.testclient import TestClient
from test_ai_live import CASES, authorized_live_settings, record_report

from app.ai.prompt import ADAPTER_VERSION, PROMPT_VERSION, SCHEMA_VERSION
from app.config import Settings
from app.main import create_app


def test_authorized_live_pipeline_preserves_source_and_human_review():
    with tempfile.TemporaryDirectory(prefix="memopousse-qwen-pipeline-") as directory:
        exercise_pipeline(Path(directory) / "qualification.sqlite3")


def exercise_pipeline(database):
    ai = replace(authorized_live_settings(), daily_attempt_limit=1, queue_limit=1)
    fixtures = dict((case, text) for text, case in CASES)
    source = "\n".join(fixtures[case] for case in ("fact", "topic", "uncertain"))
    token = secrets.token_urlsafe(48)
    settings = Settings(token, database, ai)
    env = {k: v for k, v in os.environ.items() if not k.startswith("MEMOPOUSSE_")}
    env.update(
        {
            "MEMOPOUSSE_API_TOKEN": token,
            "MEMOPOUSSE_DATABASE_PATH": str(database),
            "MEMOPOUSSE_AI_ENABLED": "true",
            "MEMOPOUSSE_AI_KIND": ai.kind,
            "MEMOPOUSSE_AI_URL": ai.url,
            "MEMOPOUSSE_AI_MODEL": ai.model,
            "MEMOPOUSSE_AI_KEY": ai.api_key,
            "MEMOPOUSSE_AI_TIMEOUT": str(ai.timeout),
            "MEMOPOUSSE_AI_MAX_TOKENS": str(ai.max_tokens),
            "MEMOPOUSSE_AI_MAX_ATTEMPTS": "1",
            "MEMOPOUSSE_AI_DAILY_ATTEMPTS": "1",
            "MEMOPOUSSE_AI_QUEUE_LIMIT": "1",
            "MEMOPOUSSE_AI_PRIVATE_GATEWAY": str(ai.private_gateway).lower(),
            "MEMOPOUSSE_AI_TAILSCALE_HTTP_ADDRESS": ai.tailscale_http_address,
        }
    )
    command = [sys.executable, "-m", "app.ai_worker", "--once"]
    backend = Path(__file__).resolve().parents[1]
    with TestClient(create_app(settings)) as client:
        client.headers["Authorization"] = "Bearer " + token
        capture_id = str(uuid4())
        assert (
            client.post(
                "/api/v1/ingestions",
                json={
                    "id": capture_id,
                    "original_text": source,
                    "language": "fr",
                },
            ).status_code
            == 201
        )
        assert not client.get("/api/v1/ai/config").json()["enabled"]
        assert (
            client.put(
                "/api/v1/ai/consent",
                json={
                    "provider_fingerprint": ai.fingerprint,
                    "enabled": True,
                    "remote_consent": False,
                    "automatic_new": False,
                },
            ).status_code
            == 200
        )
        path = f"/api/v1/ingestions/{capture_id}/analysis"
        payload = {"source_revision": 1, "provider_fingerprint": ai.fingerprint, "consent": True}
        admitted = client.post(path, json=payload)
        assert admitted.status_code == 202 and admitted.json()["state"] == "QUEUED"
        record_report(
            {
                "event": "start",
                "case": "pipeline",
                "date": datetime.now(UTC).isoformat(),
                "prompt": PROMPT_VERSION,
                "timeout": ai.timeout,
                "max_tokens": ai.max_tokens,
            }
        )
        started = time.monotonic()
        try:
            process = subprocess.run(
                command,
                cwd=backend,
                env=env,
                capture_output=True,
                timeout=ai.timeout + 15,
                check=False,
            )
            assert process.returncode == 0, "Isolated worker failed"
            status = client.get(path).json()
            assert status["state"] == "SUCCEEDED", "Worker did not publish a valid result"
            assert status["source_hash"] == hashlib.sha256(source.encode()).hexdigest()
            assert status["source_revision"] == 1 and 2 <= len(status["results"]) <= 3
            knowledge = [r for r in status["results"] if r["kind"] == "knowledge"]
            topics = [r for r in status["results"] if r["kind"] == "explore_topic"]
            reflections = [r for r in status["results"] if r["kind"] == "personal_reflection"]
            assert len(knowledge) == len(topics) == 1 and len(reflections) <= 1
            assert "meiji" in topics[0]["content"].lower()
            for reflection in reflections:
                assert any(
                    w in reflection["content"].lower()
                    for w in ("incert", "doute", "sais pas", "si ")
                )
            item = knowledge[0]
            assert item["kind"] == "knowledge" and "47" in item["content"]
            assert item["capture_id"] == capture_id and item["source_revision"] == 1
            assert item["verification"] == "unverified" and item["model"] == ai.model
            assert item["prompt_version"] == PROMPT_VERSION and item["adapter"] == ADAPTER_VERSION
            assert item["schema_version"] == SCHEMA_VERSION and item["processed_at"]
            assert item["provider_fingerprint"] == ai.fingerprint
            assert source[item["source_start"] : item["source_end"]] == item["evidence"]
            correction = "Le Japon compte 47 préfectures (correction humaine synthétique)."
            reviewed = client.patch(
                "/api/v1/ai/results/" + item["id"],
                json={
                    "revision": item["revision"],
                    "action": "correct",
                    "content": correction,
                },
            )
            assert reviewed.status_code == 200 and reviewed.json()["status"] == "corrected"
            assert client.post(path, json=payload).status_code == 202
            # This second worker has no eligible job: repeated request must not regenerate.
            process = subprocess.run(
                command, cwd=backend, env=env, capture_output=True, timeout=15, check=False
            )
            assert process.returncode == 0, "Repeated analysis unexpectedly started network work"
            listed = client.get("/api/v1/ai/results", params={"kind": "knowledge"}).json()["items"]
            assert len(listed) == 1 and listed[0]["content"] == correction
            assert listed[0]["id"] == item["id"] and listed[0]["revision"] == item["revision"] + 1
            assert client.get("/api/v1/ingestions/" + capture_id).json()["original_text"] == source
            queue = client.app.state.ai
            with queue.store.connect() as db:
                assert db.execute("SELECT count(*) FROM ai_runs").fetchone()[0] == 1
                assert db.execute("SELECT attempts FROM ai_jobs").fetchone()[0] == 1
                assert (
                    db.execute("SELECT ai_content FROM ai_results").fetchone()[0] == item["content"]
                )
                run = dict(db.execute("SELECT * FROM ai_runs").fetchone())
            record_report(
                {
                    "event": "result",
                    "case": "pipeline",
                    "status": "PASS",
                    "error": "",
                    "latency": time.monotonic() - started,
                    "input_tokens": run["input_tokens"],
                    "output_tokens": run["output_tokens"],
                    "duration_ms": run["duration_ms"],
                    "source_preserved": True,
                    "human_correction_preserved": True,
                    "runs": 1,
                    "items": status["results"],
                }
            )
        except BaseException:
            record_report(
                {
                    "event": "result",
                    "case": "pipeline",
                    "status": "FAIL",
                    "error": "PIPELINE_ASSERTION_OR_WORKER",
                    "latency": time.monotonic() - started,
                }
            )
            raise
