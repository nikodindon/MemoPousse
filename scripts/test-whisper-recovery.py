#!/usr/bin/env python3
"""Two budgeted real-model attempts: kill during decoding, actual lease expiry, resume."""

import argparse
import hashlib
import http.client
import io
import json
import os
import secrets
import socket
import sqlite3
import subprocess
import sys
import tempfile
import time
import uuid
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--authorized", action="store_true")
    args = parser.parse_args()
    if not args.authorized:
        raise SystemExit("Explicit local real-model qualification required")
    model = json.loads((args.root / "models/manifest.json").read_text())[0]
    reference = json.loads((args.root / "corpus/manifest.json").read_text())["cases"][0]
    with wave.open(str(args.root / "corpus/A1.wav")) as original:
        frames = original.readframes(original.getnframes())
        params = original.getparams()
    data = io.BytesIO()
    with wave.open(data, "wb") as out:
        out.setparams(params)
        out.writeframes(frames * 12)
    payload = data.getvalue()
    digest = hashlib.sha256(payload).hexdigest()
    output = {
        "reference": (" " + reference["reference"]) * 12,
        "audio_sha256": digest,
        "duration_seconds": reference["duration_seconds"] * 12,
        "requested_language": "fr",
    }
    env = {
        **os.environ,
        "HF_HUB_OFFLINE": "1",
        "TRANSFORMERS_OFFLINE": "1",
        "OPENBLAS_NUM_THREADS": "1",
        "OMP_NUM_THREADS": "2",
    }
    api = worker = None
    with tempfile.TemporaryDirectory(
        prefix="memopousse-whisper-recovery-", dir=args.root
    ) as directory:
        root = Path(directory)
        token = secrets.token_urlsafe(48)
        config = {
            "token": token,
            "stt": {
                "enabled": True,
                "engine": "faster_whisper",
                "kind": "self_hosted",
                "profile": "FAST",
                "model": model["id"],
                "model_path": model["path"],
                "model_revision": model["revision"],
                "device": "cpu",
                "compute_type": "int8",
                "cpu_threads": 2,
                "beam_size": 1,
                "timeout": 180,
                "max_attempts": 2,
            },
        }
        (root / "configuration.json").write_text(json.dumps(config))
        (root / "configuration.json").chmod(0o600)
        with socket.socket() as s:
            s.bind(("127.0.0.1", 0))
            port = s.getsockname()[1]

        def call(path, method="GET", body=None, headers=None):
            conn = http.client.HTTPConnection("127.0.0.1", port, timeout=15)
            try:
                conn.request(
                    method,
                    path,
                    body,
                    {"Authorization": "Bearer " + token, **(headers or {})},
                )
                response = conn.getresponse()
                raw = response.read(262144)
                return response.status, json.loads(raw) if raw else None
            finally:
                conn.close()

        def launch(stage, marker=False):
            run_env = {**env}
            if marker:
                run_env["MEMOPOUSSE_03B_INFERENCE_MARKER"] = str(
                    root / "inference-marker"
                )
            return subprocess.Popen(
                [
                    sys.executable,
                    str(ROOT / "scripts/whisper_pipeline.py"),
                    "--root",
                    str(root),
                    "--ledger-root",
                    str(args.root),
                    "--worker",
                    "--once",
                    "--stage",
                    stage,
                    "--authorized",
                ],
                env=run_env,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )

        try:
            api = subprocess.Popen(
                [
                    sys.executable,
                    str(ROOT / "scripts/whisper_pipeline.py"),
                    "--root",
                    str(root),
                    "--ledger-root",
                    str(args.root),
                    "--api",
                    "--port",
                    str(port),
                    "--authorized",
                ],
                env=env,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )
            for _ in range(100):
                if api.poll() is not None:
                    raise RuntimeError("Isolated API exited")
                try:
                    if call("/ready")[0] == 200:
                        break
                except OSError:
                    time.sleep(0.1)
            else:
                raise RuntimeError("API readiness failed")
            config_reply = call("/api/v1/stt/config")[1]
            id = str(uuid.uuid4())
            path = "/api/v1/audio/" + id
            headers = {
                "Content-Type": "audio/wav",
                "X-Audio-SHA256": digest,
                "X-STT-Provider": config_reply["provider_fingerprint"],
                "X-STT-Consent": "true",
                "X-Audio-Language": "fr",
            }
            assert call(path, "POST", payload, headers)[0] == 201
            assert call(path, "POST", payload, headers)[0] == 200
            worker = launch("interrupted", True)
            deadline = time.monotonic() + 90
            while not (root / "inference-marker").exists():
                if worker.poll() is not None:
                    raise RuntimeError("Worker exited before inference marker")
                if time.monotonic() > deadline:
                    raise RuntimeError("No inference marker")
                time.sleep(0.05)
            child_pid = int((root / "inference-marker").read_text())
            with sqlite3.connect(root / "backend.sqlite3") as db:
                db.row_factory = sqlite3.Row
                old = dict(
                    db.execute(
                        "SELECT * FROM audio_drafts WHERE id=?", (id,)
                    ).fetchone()
                )
                assert old["state"] == "RUNNING"
            time.sleep(0.15)
            assert worker.poll() is None
            worker.kill()
            worker.wait(timeout=5)
            worker = None
            for _ in range(100):
                stat = Path("/proc") / str(child_pid) / "stat"
                if not stat.exists() or stat.read_text().split()[2] == "Z":
                    break
                time.sleep(0.05)
            else:
                raise RuntimeError("Supervised child survived parent")
            assert call(path)[1]["state"] == "RUNNING"
            print(
                "PASS: worker killed during generation; source and lease persist; supervised child stopped.",
                flush=True,
            )
            # Real wall-clock lease expiry; never modify an owner/system clock.
            while time.time() <= old["lease_until"] + 0.2:
                time.sleep(min(1, max(0.01, old["lease_until"] + 0.2 - time.time())))
            worker = launch("resumed")
            worker.wait(timeout=210)
            assert worker.returncode == 0
            worker = None
            result = call(path)[1]
            assert result["state"] == "READY" and result["attempts"] == 2
            assert (
                result["model"] == model["id"]
                and result["parameters"]["model_revision"] == model["revision"]
            )
            assert result["language"] == "fr" and result["sha256"] == digest
            output.update(
                text=result["text"],
                detected_language=result["detected_language"],
                parameters=result["parameters"],
            )
            with sqlite3.connect(root / "backend.sqlite3") as db:
                assert (
                    db.execute("SELECT count(*) FROM audio_drafts").fetchone()[0] == 1
                )
                assert (
                    db.execute(
                        "SELECT count(*) FROM stt_runs WHERE state='INTERRUPTED'"
                    ).fetchone()[0]
                    == 1
                )
                assert (
                    db.execute(
                        "SELECT count(*) FROM stt_runs WHERE state='READY'"
                    ).fetchone()[0]
                    == 1
                )
            assert call(path, "POST", payload, headers)[0] == 200
            assert call(path, "DELETE")[0] == 204 and call(path)[0] == 404
            assert call(path, "POST", payload, headers)[0] == 410
            assert not list((root / "audio").glob("*.audio"))
            # An explicitly injected old response checks the fence; it is not another model call.
            sys.path.insert(0, str(ROOT / "backend"))
            from app.storage import Store
            from app.stt.config import STTSettings
            from app.stt.engines import Transcript
            from app.stt.storage import AudioStore

            AudioStore(
                Store(root / "backend.sqlite3"), STTSettings(**config["stt"])
            ).finish(old, Transcript("synthetic late response"))
            assert call(path)[0] == 404
            output["status"] = "PASS"
            print(
                "PASS: real lease recovery, validated persisted result, idempotence, tombstone and late-response fence.",
                flush=True,
            )
        finally:
            if worker is not None:
                worker.kill()
                worker.wait(timeout=5)
            if api is not None:
                api.terminate()
                api.wait(timeout=10)
            (args.root / "recovery-result.json").write_text(
                json.dumps(output, ensure_ascii=False, indent=2)
            )


if __name__ == "__main__":
    main()
