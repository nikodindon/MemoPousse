#!/usr/bin/env python3
"""Count one planned human case through Android/API/real worker. Never removes voice files."""

import argparse
import http.client
import importlib.util
import json
import os
import secrets
import socket
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = "com.nikodindon.memopousse.debug"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--parent", type=Path, required=True)
    parser.add_argument("--case", default="FR2-H2-FAST")
    parser.add_argument("--authorized", action="store_true")
    parser.add_argument(
        "--resume",
        action="store_true",
        help="Resume the same isolated upload before inference; never recreate audio/jobs",
    )
    args = parser.parse_args()
    if not args.authorized:
        raise SystemExit("Explicit approved human test required")
    spec = importlib.util.spec_from_file_location(
        "human03c", ROOT / "scripts/whisper-human03c.py"
    )
    human = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(human)
    case, model, _ = human.validate(args.root, args.parent, args.case)
    corpus = json.loads((args.root / "corpus.json").read_text())
    serial = corpus["serial"]
    clip = corpus["clips"][args.case.split("-")[1]]
    root = args.root / "backend-test"
    if args.resume:
        config = json.loads((root / "configuration.json").read_text())
        connection = json.loads((root / "connection.json").read_text())
        assert connection["serial"] == serial
        token = config["token"]
        port = connection["port"]
    else:
        root.mkdir(mode=0o700, exist_ok=False)
        token = secrets.token_urlsafe(48)
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            port = sock.getsockname()[1]
        config = {
            "token": token,
            "stt": {
                "enabled": True,
                "engine": "faster_whisper",
                "kind": "self_hosted",
                "model": model["id"],
                "model_path": model["path"],
                "model_revision": model["revision"],
                "profile": case["profile"],
                "device": "cpu",
                "compute_type": "int8",
                "cpu_threads": 2,
                "beam_size": 1 if case["profile"] == "FAST" else 5,
                "vad": True,
                "timeout": 300,
                "max_attempts": 1,
            },
        }
        (root / "configuration.json").write_text(json.dumps(config))
        (root / "configuration.json").chmod(0o600)
        (root / "connection.json").write_text(
            json.dumps({"serial": serial, "port": port})
        )
        (root / "connection.json").chmod(0o600)
    env = {
        **os.environ,
        "MEMOPOUSSE_TEST_WHISPER_03C_CONFIRMED": "true",
        "HF_HUB_OFFLINE": "1",
        "TRANSFORMERS_OFFLINE": "1",
        "OMP_NUM_THREADS": "2",
        "OPENBLAS_NUM_THREADS": "1",
    }

    def adb(*items, data=None):
        return subprocess.run(
            ["adb", "-s", serial, *items],
            input=data,
            capture_output=True,
            check=True,
            timeout=120,
        ).stdout

    def phase(value):
        raw = adb(
            "shell",
            "am",
            "instrument",
            "-w",
            "-r",
            "-e",
            "human_phase",
            value,
            "-e",
            "class",
            "com.nikodindon.memopousse.integration.HumanVoiceE2eTest",
            PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner",
        )
        (root / (value + "-" + str(time.time_ns()) + ".log")).write_bytes(raw)
        if b"OK (1 test)" not in raw or b"FAILURES!!!" in raw:
            raise RuntimeError("Human Android phase failed: " + value)

    def status(path=None):
        conn = http.client.HTTPConnection("127.0.0.1", port, timeout=10)
        try:
            conn.request(
                "GET",
                path or "/api/v1/audio/" + clip["uuid"],
                headers={"Authorization": "Bearer " + token},
            )
            reply = conn.getresponse()
            body = reply.read(262144)
            return reply.status, json.loads(body) if body else {}
        finally:
            conn.close()

    api = worker = None
    reversed_port = False
    log = (root / "process.log").open("ab")
    os.chmod(root / "process.log", 0o600)
    try:
        with socket.socket() as free_port:
            free_port.bind(("127.0.0.1", port))
        api = subprocess.Popen(
            [
                sys.executable,
                str(ROOT / "scripts/whisper_pipeline.py"),
                "--root",
                str(root),
                "--ledger-root",
                str(args.parent),
                "--api",
                "--port",
                str(port),
                "--authorized",
            ],
            env=env,
            stdout=log,
            stderr=log,
        )
        for _ in range(100):
            try:
                if api.poll() is not None:
                    raise RuntimeError("Isolated API exited before readiness")
                code, _ = status("/ready")
                if code == 200:
                    break
                raise RuntimeError("Authenticated API readiness failed")
            except OSError:
                time.sleep(0.1)
        else:
            raise RuntimeError("API not ready")
        adb("reverse", f"tcp:{port}", f"tcp:{port}")
        reversed_port = True
        adb(
            "install",
            "-r",
            str(
                ROOT
                / "android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
            ),
        )
        fixture = {
            "audio_id": clip["uuid"],
            "sha256": clip["sha256"],
            "url": f"http://127.0.0.1:{port}",
            "token": token,
            "model": model["id"],
        }
        adb(
            "shell",
            "-T",
            "run-as",
            PACKAGE,
            "tee",
            "files/human-fr2-fixture.json",
            data=json.dumps(fixture).encode(),
        )
        if not args.resume:
            phase("setup")
        adb(
            "shell",
            "am",
            "start",
            "-W",
            "-n",
            PACKAGE + "/com.nikodindon.memopousse.MainActivity",
        )
        deadline = time.monotonic() + 1800
        while status()[0] != 200:
            if time.monotonic() > deadline:
                raise RuntimeError("Android upload not received")
            time.sleep(1)
        print(
            "PASS: original human audio uploaded by Android to isolated API", flush=True
        )
        worker = subprocess.Popen(
            [
                sys.executable,
                str(ROOT / "scripts/whisper_pipeline.py"),
                "--root",
                str(root),
                "--ledger-root",
                str(args.parent),
                "--worker",
                "--once",
                "--campaign-03c-case",
                args.case,
                "--human-root",
                str(args.root),
                "--authorized",
            ],
            env=env,
            stdout=log,
            stderr=log,
        )
        worker.wait(timeout=330)
        assert worker.returncode == 0
        remote = status()[1]
        assert remote["state"] == "READY", remote.get("error_code")
        (root / "remote-result.json").write_text(json.dumps(remote, ensure_ascii=False))
        (root / "remote-result.json").chmod(0o600)
        print(
            "PASS: one real worker transcription READY; reservation counted", flush=True
        )
        (args.root / "e2e-ready.json").write_text(
            json.dumps(
                {
                    "case": args.case,
                    "audio_id": clip["uuid"],
                    "port": port,
                    "backend_root": str(root.resolve()),
                }
            )
        )
        (args.root / "e2e-ready.json").chmod(0o600)
        deadline = time.monotonic() + 3600
        while not (args.root / "stop-backend").exists() and time.monotonic() < deadline:
            time.sleep(1)
    finally:
        for process in [worker, api]:
            if process and process.poll() is None:
                process.terminate()
                process.wait(timeout=10)
        if reversed_port:
            adb("reverse", "--remove", f"tcp:{port}")
        log.close()
        # Voice sources, backend audio, SQLite and owner edits are intentionally kept.


if __name__ == "__main__":
    main()
