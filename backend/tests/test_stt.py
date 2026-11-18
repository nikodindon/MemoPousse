"""Deterministic synthetic audio only: no personal proxy, model or cloud dependency."""

import hashlib
import io
import json
import math
import os
import threading
import time
import wave
from dataclasses import replace
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient

from app.config import Settings
from app.main import create_app
from app.storage import Store
from app.stt.config import STTSettings
from app.stt.engines import FasterWhisperEngine, LiteLLMTranscriptionEngine, Transcript
from app.stt.media import STTError, inspect_audio
from app.stt.storage import AudioStore
from app.stt.worker import STTWorker

TOKEN = "synthetic-stt-" + "x" * 32


def tone(silent=False):
    buffer = io.BytesIO()
    with wave.open(buffer, "wb") as f:
        f.setparams((1, 2, 16000, 0, "NONE", "not compressed"))
        f.writeframes(
            b"".join(
                int(0 if silent else 8000 * math.sin(i * 0.2)).to_bytes(2, "little", signed=True)
                for i in range(4000)
            )
        )
    return buffer.getvalue()


@pytest.fixture
def configured(tmp_path):
    stt = STTSettings(
        enabled=True, engine="litellm", url="http://127.0.0.1:9/v1", model="synthetic-stt"
    )
    settings = Settings(TOKEN, tmp_path / "test.db", stt=stt)
    with TestClient(create_app(settings)) as client:
        client.headers["Authorization"] = "Bearer " + TOKEN
        yield client, client.app.state.audio, settings


def upload(client, settings, data=None, id=None, **headers):
    data = tone() if data is None else data
    return client.post(
        "/api/v1/audio/" + (id or str(uuid4())),
        content=data,
        headers={
            "Content-Type": "audio/wav",
            "X-Audio-SHA256": hashlib.sha256(data).hexdigest(),
            "X-STT-Consent": "true",
            "X-STT-Provider": settings.stt.fingerprint,
            "X-Audio-Language": "fr",
            **headers,
        },
    )


class FakeTranscriptionEngine:
    def __init__(self, text="  Les poulpes ont trois cœurs. 🌱\n", failure=None):
        self.text, self.failure, self.calls = text, failure, 0

    def transcribe(self, *args):
        self.calls += 1
        if self.failure:
            raise STTError(self.failure)
        return Transcript(self.text, "fr")


def test_upload_worker_restart_and_idempotence(configured):
    client, audio, settings = configured
    id = str(uuid4())
    assert upload(client, settings, id=id).status_code == 201
    assert upload(client, settings, id=id).status_code == 200
    reopened = AudioStore(Store(settings.database_path), settings.stt)
    fake = FakeTranscriptionEngine()
    worker = STTWorker(reopened, fake)
    assert worker.run_once() and not worker.run_once()
    result = client.get(f"/api/v1/audio/{id}/transcription").json()
    assert result["state"] == "READY" and result["text"] == fake.text
    assert result["model"] == "synthetic-stt" and fake.calls == 1
    assert client.get("/api/v1/ingestions").json() == []  # Approval belongs to Android.
    assert upload(client, settings, id=id).status_code == 200
    assert not worker.run_once()
    assert TOKEN not in json.dumps(result) and "filename" not in result


@pytest.mark.parametrize(
    "headers,expected",
    [
        ({"Authorization": ""}, 401),
        ({"X-STT-Consent": "false"}, 422),
        ({"X-STT-Provider": "a" * 64}, 409),
        ({"X-Audio-SHA256": "b" * 64}, 422),
        ({"Content-Type": "audio/mp4"}, 422),
        ({"X-Audio-Language": "bad language"}, 422),
        ({"Content-Length": "9000000"}, 413),
    ],
)
def test_upload_rejections(configured, headers, expected):
    client, _, settings = configured
    assert upload(client, settings, **headers).status_code == expected


def test_corrupt_format_and_collision(configured):
    client, _, settings = configured
    assert upload(client, settings, data=b"not audio" * 5).status_code == 422
    id = str(uuid4())
    assert upload(client, settings, id=id).status_code == 201
    assert upload(client, settings, id=id, data=tone(silent=True)).status_code == 409


def test_disabled_and_cloud_consent(configured):
    client, audio, settings = configured
    audio.settings = replace(settings.stt, enabled=False)
    assert upload(client, replace(settings, stt=audio.settings)).status_code == 503
    audio.settings = replace(settings.stt, kind="cloud", url="https://example.net/v1")
    cloud = replace(settings, stt=audio.settings)
    assert upload(client, cloud).status_code == 422
    assert upload(client, cloud, **{"X-STT-Cloud-Consent": "true"}).status_code == 201


def test_delete_before_creation_and_late_result(configured):
    client, audio, settings = configured
    id = str(uuid4())
    assert client.delete("/api/v1/audio/" + id).status_code == 204
    assert upload(client, settings, id=id).status_code == 410
    id = str(uuid4())
    assert upload(client, settings, id=id).status_code == 201
    job = audio.claim()
    assert job and audio.claim() is None
    assert client.delete("/api/v1/audio/" + id).status_code == 204
    audio.finish(job, Transcript("late synthetic result"))
    assert client.get("/api/v1/audio/" + id).status_code == 404
    assert upload(client, settings, id=id).status_code == 410
    assert client.delete("/api/v1/audio/" + id).status_code == 204
    assert not list(audio.root.glob("*.audio"))


@pytest.mark.parametrize(
    "failure", ["TIMEOUT", "RATE_LIMIT", "UNAVAILABLE", "AUTH", "INVALID_RESPONSE"]
)
def test_retry_is_bounded_and_errors_redacted(configured, failure):
    client, audio, settings = configured
    id = str(uuid4())
    upload(client, settings, id=id)
    now = [1000.0]
    audio.clock = lambda: now[0]
    fake = FakeTranscriptionEngine(failure=failure)
    worker = STTWorker(audio, fake)
    assert worker.run_once()
    temporary = failure in {"TIMEOUT", "RATE_LIMIT", "UNAVAILABLE"}
    assert audio.status(id)["state"] == ("RETRY_WAIT" if temporary else "ACTION_REQUIRED")
    assert not worker.run_once()
    now[0] += 1000
    if temporary:
        assert worker.run_once()
    now[0] += 1000
    assert not worker.run_once()
    assert audio.status(id)["state"] == "ACTION_REQUIRED"
    assert fake.calls == (2 if temporary else 1)


def test_interrupted_lease_recovery_and_old_response_fenced(configured):
    client, audio, settings = configured
    id = str(uuid4())
    upload(client, settings, id=id)
    now = [1000.0]
    audio.clock = lambda: now[0]
    old = audio.claim()
    assert old
    now[0] += settings.stt.timeout + 16
    newer = audio.claim()
    assert newer and newer["lease_token"] != old["lease_token"]
    audio.finish(old, Transcript("old"))
    assert audio.status(id)["state"] == "RUNNING"
    audio.finish(newer, Transcript("new"))
    assert audio.status(id)["text"] == "new"


def test_destination_change_stops_job_and_result(configured):
    client, audio, settings = configured
    id = str(uuid4())
    upload(client, settings, id=id)
    job = audio.claim()
    audio.settings = replace(settings.stt, model="another-model")
    audio.finish(job, Transcript("must not publish"))
    assert audio.status(id)["state"] == "ACTION_REQUIRED"
    assert audio.status(id)["text"] == ""


def test_daily_budget_survives_deletion(configured):
    client, audio, settings = configured
    audio.settings = replace(settings.stt, daily_limit=1)
    ids = [str(uuid4()), str(uuid4())]
    for id in ids:
        assert upload(client, replace(settings, stt=audio.settings), id=id).status_code == 201
    job = audio.claim()
    audio.delete(job["id"])
    audio.finish(job, Transcript("late"))
    assert audio.claim() is None


def test_migration_v3_preserves_sources_and_tombstones(configured):
    client, audio, settings = configured
    id = str(uuid4())
    assert (
        client.post(
            "/api/v1/ingestions",
            json={"id": id, "original_text": "  Une source 🌱 日本\n", "language": "fr"},
        ).status_code
        == 201
    )
    with audio.store.connect() as db:
        db.execute("PRAGMA user_version=3")
        for table in [
            "stt_runs",
            "audio_drafts",
            "audio_tombstones",
            "stt_worker_slot",
            "stt_daily_usage",
        ]:
            db.execute("DROP TABLE " + table)
    for _ in range(2):
        migrated = Store(settings.database_path)
        with migrated.connect() as db:
            assert db.execute("PRAGMA user_version").fetchone()[0] == Store.schema_version
            assert (
                db.execute("SELECT original_text FROM captures WHERE id=?", (id,)).fetchone()[0]
                == "  Une source 🌱 日本\n"
            )
            assert db.execute("SELECT count(*) FROM sync_tombstones").fetchone()[0] == 0


def test_silence_and_missing_whisper_never_download(configured, tmp_path):
    _, _, settings = configured
    file = tmp_path / "synthetic.wav"
    file.write_bytes(tone(True))
    assert inspect_audio(file, "audio/wav", decode=True)[1]
    engine = FasterWhisperEngine(replace(settings.stt, model_path=str(tmp_path / "absent")))
    with pytest.raises(STTError, match="MODEL_UNAVAILABLE"):
        engine.transcribe(file, "fr", "audio/wav")


@pytest.fixture
def wire(tmp_path):
    class Handler(BaseHTTPRequestHandler):
        def do_POST(self):
            server.calls += 1
            server.payload = self.rfile.read(int(self.headers["Content-Length"]))
            server.path = self.path
            server.auth = self.headers.get("Authorization")
            if server.delay:
                time.sleep(server.delay)
            self.send_response(server.code)
            self.send_header("Location", "http://example.net/forbidden")
            self.send_header("Content-Length", str(len(server.body)))
            self.end_headers()
            try:
                self.wfile.write(server.body)
            except (BrokenPipeError, ConnectionResetError):
                pass

        def log_message(self, *_):
            pass

    server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    server.code, server.body, server.calls = 200, '{"text":"Source synthétique 🌱"}'.encode(), 0
    server.delay = 0
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    settings = STTSettings(
        enabled=True,
        engine="litellm",
        url=f"http://127.0.0.1:{server.server_port}/v1",
        model="exact-stt-id",
        key="synthetic-test-only",
    )
    file = tmp_path / "tone.wav"
    file.write_bytes(tone())
    yield server, LiteLLMTranscriptionEngine(settings), file
    server.shutdown()
    server.server_close()
    thread.join(2)


def test_streaming_multipart_exact_model_and_key_backend_only(wire):
    server, engine, file = wire
    assert engine.transcribe(file, "fr", "audio/wav").text == "Source synthétique 🌱"
    assert server.path == "/v1/audio/transcriptions" and server.calls == 1
    assert server.auth == "Bearer synthetic-test-only"
    assert b"exact-stt-id" in server.payload and file.read_bytes() in server.payload
    assert b'name="language"\r\n\r\nfr' in server.payload
    assert str(file).encode() not in server.payload


@pytest.mark.parametrize(
    "status,code",
    [
        (401, "AUTH"),
        (403, "AUTH"),
        (404, "MODEL_OR_ROUTE"),
        (413, "SIZE"),
        (429, "RATE_LIMIT"),
        (500, "UNAVAILABLE"),
        (302, "REDIRECT"),
    ],
)
def test_http_status_no_retry_no_secret_response(wire, status, code):
    server, engine, file = wire
    server.code, server.body = status, b"private upstream error"
    with pytest.raises(STTError) as failure:
        engine.transcribe(file, "", "audio/wav")
    assert str(failure.value) == code and server.calls == 1


@pytest.mark.parametrize(
    "body",
    [
        b"bad",
        b"[]",
        b"{}",
        b'{"text":42}',
        b'{"text":"a","text":"b"}',
        b'{"text":"\\u0000"}',
        b'{"text":"' + b"a" * 262145,
    ],
)
def test_invalid_response_not_published(wire, body):
    server, engine, file = wire
    server.body = body
    with pytest.raises(STTError, match="INVALID_RESPONSE"):
        engine.transcribe(file, "", "audio/wav")


def test_http_timeout_has_no_hidden_retry(wire):
    server, engine, file = wire
    server.delay = 1.2
    engine.settings = replace(engine.settings, timeout=1)
    with pytest.raises(STTError, match="TIMEOUT"):
        engine.transcribe(file, "fr", "audio/wav")
    assert server.calls == 1


def test_dns_rebinding_destination_policy(wire, monkeypatch):
    _, engine, file = wire
    import socket

    # DNS-rebound metadata is refused before credentials or audio leave the process.
    monkeypatch.setattr(
        socket,
        "getaddrinfo",
        lambda *a, **k: [(socket.AF_INET, socket.SOCK_STREAM, 6, "", ("100.100.100.200", 80))],
    )
    with pytest.raises(STTError, match="DESTINATION"):
        engine.transcribe(file, "", "audio/wav")


def test_orphan_cleanup_does_not_remove_referenced_or_recent_files(configured):
    client, audio, settings = configured
    upload(client, settings)
    old = audio.root / ".upload-old"
    old.write_bytes(b"synthetic")
    recent = audio.root / ".upload-recent"
    recent.write_bytes(b"synthetic")
    os.utime(old, (time.time() - 90000, time.time() - 90000))
    audio.cleanup_orphans()
    assert not old.exists() and recent.exists()
    assert len(list(audio.root.glob("*.audio"))) == 1


def test_corrupt_declared_wav_and_true_streaming_limit(configured):
    client, _, settings = configured
    assert (
        upload(
            client, settings, data=b"RIFF" + (50).to_bytes(4, "little") + b"WAVE" + b"invalid" * 20
        ).status_code
        == 422
    )
    data = tone()
    headers = {
        "Content-Type": "audio/wav",
        "X-Audio-SHA256": hashlib.sha256(data).hexdigest(),
        "X-STT-Provider": settings.stt.fingerprint,
        "X-STT-Consent": "true",
    }

    def chunks():
        for _ in range(129):
            yield b"x" * 65536

    result = client.post("/api/v1/audio/" + str(uuid4()), content=chunks(), headers=headers)
    assert result.status_code == 413


def test_slow_upload_expires_without_file_or_job(configured, monkeypatch):
    import asyncio

    import httpx

    client, audio, settings = configured
    monkeypatch.setattr("app.stt.routes.UPLOAD_TIMEOUT", 0.02)

    async def run():
        async def slow():
            yield b"RIFF"
            await asyncio.sleep(0.2)
            yield b"never accepted"

        async with httpx.AsyncClient(
            transport=httpx.ASGITransport(app=client.app), base_url="http://test"
        ) as transport:
            return await transport.post(
                "/api/v1/audio/" + str(uuid4()),
                content=slow(),
                headers={
                    "Authorization": "Bearer " + TOKEN,
                    "Content-Type": "audio/wav",
                    "X-Audio-SHA256": "a" * 64,
                    "X-STT-Consent": "true",
                    "X-STT-Provider": settings.stt.fingerprint,
                },
            )

    response = asyncio.run(run())
    assert response.status_code == 408
    assert not list(audio.root.iterdir())
    with audio.store.connect() as db:
        assert db.execute("SELECT count(*) FROM audio_drafts").fetchone()[0] == 0


@pytest.mark.parametrize(
    "change",
    [
        {"beam_size": 5},
        {"cpu_threads": 4},
        {"vad": False},
        {"profile": "FAST"},
        {"model_revision": "fixed-revision"},
    ],
)
def test_profile_parameters_change_consent_fingerprint(configured, change):
    _, _, settings = configured
    assert replace(settings.stt, **change).fingerprint != settings.stt.fingerprint


@pytest.mark.parametrize(
    "change",
    [
        {"beam_size": 0},
        {"beam_size": 6},
        {"cpu_threads": 0},
        {"cpu_threads": 9},
        {"vad": "yes"},
        {"profile": "silent-switch"},
    ],
)
def test_profile_parameter_bounds(change):
    with pytest.raises(ValueError):
        STTSettings(**change)


def test_configuration_snapshot_survives_admin_change_and_migration_v4(configured):
    client, audio, settings = configured
    id = str(uuid4())
    assert upload(client, settings, id=id).status_code == 201
    original = audio.status(id)["parameters"]
    audio.settings = replace(settings.stt, beam_size=5, profile="MEDIUM")
    result = audio.status(id)
    assert result["parameters"] == original
    assert result["state"] == "ACTION_REQUIRED" and result["error_code"] == "PROVIDER_CHANGED"
    assert "model_path" not in original and "key" not in original
    with audio.store.connect() as db:
        db.execute("DROP TABLE stt_configurations")
        db.execute("PRAGMA user_version=4")
    for _ in range(2):
        reopened = AudioStore(Store(settings.database_path), settings.stt)
        assert reopened.status(id)["sha256"] == result["sha256"]
        assert (
            reopened.status(id)["parameters"] == {}
        )  # Unknown legacy provenance is never invented.


def test_quiet_nonzero_pcm_is_not_misclassified_as_digital_silence(tmp_path):
    data = io.BytesIO()
    with wave.open(data, "wb") as f:
        f.setparams((1, 2, 16000, 0, "NONE", "not compressed"))
        f.writeframes(
            b"".join(
                int(50 * math.sin(i * 0.2)).to_bytes(2, "little", signed=True) for i in range(4000)
            )
        )
    path = tmp_path / "quiet.wav"
    path.write_bytes(data.getvalue())
    assert inspect_audio(path, "audio/wav", decode=True)[1] is False


def test_whisper_parameters_and_offline_loading_without_real_dependency(tmp_path, monkeypatch):
    import sys
    import types

    calls = []

    class FakeModel:
        def __init__(self, path, **kwargs):
            calls.append((path, kwargs))

        def transcribe(self, audio, **kwargs):
            calls.append(kwargs)
            return iter(
                [types.SimpleNamespace(text=" 日本 ", start=0.1, end=0.2)]
            ), types.SimpleNamespace(language="ja", duration_after_vad=0.15)

    module = types.ModuleType("faster_whisper")
    module.WhisperModel = FakeModel
    decoder = types.ModuleType("faster_whisper.audio")
    decoder.decode_audio = lambda *a, **k: [0.1] * 16000
    monkeypatch.setitem(sys.modules, "faster_whisper", module)
    monkeypatch.setitem(sys.modules, "faster_whisper.audio", decoder)
    for name in ("model.bin", "config.json", "tokenizer.json"):
        (tmp_path / name).touch()
    settings = STTSettings(
        enabled=True,
        engine="faster_whisper",
        model="test",
        model_path=str(tmp_path),
        beam_size=5,
        cpu_threads=4,
        vad=False,
    )
    engine = FasterWhisperEngine(settings)
    assert engine.transcribe(tmp_path / "test.wav", "ja", "audio/wav").text == "日本"
    assert engine.transcribe(tmp_path / "test.wav", "", "audio/wav").language == "ja"
    assert calls[0][1] == dict(
        device="cpu", compute_type="int8", local_files_only=True, cpu_threads=4, num_workers=1
    )
    assert calls[1] == dict(
        language="ja",
        task="transcribe",
        vad_filter=False,
        condition_on_previous_text=False,
        beam_size=5,
    )
    assert calls[2]["language"] is None
    assert (
        len(calls) == 3
    )  # Cache only within this explicit instance; supervised jobs use new processes.
    assert engine.last_metrics["segment_count"] == 1
    assert engine.last_metrics["segments"][0]["start"] == 0.1
    assert engine.last_metrics["segments"][0]["end"] == 0.2
    assert engine.last_metrics["segments"][0]["temperature"] is None
    assert engine.last_metrics["audio_seconds"] == 1.0
    assert set(engine.last_metrics) == {
        "segment_count",
        "segments",
        "audio_seconds",
        "vad_audio_seconds",
        "load_seconds",
        "decode_seconds",
        "inference_seconds",
        "total_seconds",
    }


@pytest.mark.parametrize("missing", ["model.bin", "config.json", "tokenizer.json"])
def test_incomplete_whisper_assets_cannot_trigger_tokenizer_download(tmp_path, missing):
    for name in ("model.bin", "config.json", "tokenizer.json"):
        if name != missing:
            (tmp_path / name).touch()
    engine = FasterWhisperEngine(STTSettings(model_path=str(tmp_path)))
    with pytest.raises(STTError) as error:
        engine.transcribe(tmp_path / "unused.wav", "", "audio/wav")
    assert error.value.code == "MODEL_UNAVAILABLE"
