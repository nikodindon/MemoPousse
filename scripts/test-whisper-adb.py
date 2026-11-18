#!/usr/bin/env python3
"""One real local transcription/profile: microphone, offline upload, correction, targeted cleanup."""

import argparse
import hashlib
import json
import os
import re
import secrets
import socket
import subprocess
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = "com.nikodindon.memopousse.debug"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--profile", choices=["FAST", "MEDIUM"], required=True)
    parser.add_argument("--serial", default="0N14A15I24100733")
    parser.add_argument("--authorized", action="store_true")
    parser.add_argument(
        "--import-fixture",
        action="store_true",
        help="Explicit fallback: real ASR of imported TTS, no microphone claim",
    )
    args = parser.parse_args()
    if not args.authorized:
        raise SystemExit("Explicit real microphone/Whisper qualification required")

    def command(items, data=None, allow=False):
        result = subprocess.run(
            items, input=data, capture_output=True, timeout=300, check=False
        )
        if result.returncode and not allow:
            raise RuntimeError("Isolated harness command failed: " + items[0])
        return result

    def adb(*items, **kw):
        return command(["adb", "-s", args.serial, *items], **kw)

    command(["adb", "devices", "-l"])
    assert adb("get-state").stdout.strip() == b"device"
    policy = adb("shell", "dumpsys", "window", "policy").stdout.decode()
    if "mIsShowing=true" in policy:
        raise SystemExit("Phone locked: unlock physically; no recording started")
    model = json.loads((args.root / "models/manifest.json").read_text())[
        0 if args.profile == "FAST" else 1
    ]
    manifest = json.loads((args.root / "corpus/manifest.json").read_text())
    case = next(c for c in manifest["cases"] if c["id"] == "A1")
    speech = (args.root / "corpus" / case["file"]).read_bytes()
    assert hashlib.sha256(speech).hexdigest() == case["sha256"]
    env = {
        **os.environ,
        "HF_HUB_OFFLINE": "1",
        "TRANSFORMERS_OFFLINE": "1",
        "OPENBLAS_NUM_THREADS": "1",
        "OMP_NUM_THREADS": "2",
    }
    api = worker = None
    provisioned = False
    reversed_port = False
    completed = False
    with tempfile.TemporaryDirectory(
        prefix="memopousse-whisper-phone-", dir=args.root
    ) as directory:
        root = Path(directory)
        token = secrets.token_urlsafe(48)
        settings = {
            "enabled": True,
            "engine": "faster_whisper",
            "kind": "self_hosted",
            "model": model["id"],
            "model_path": model["path"],
            "model_revision": model["revision"],
            "profile": args.profile,
            "beam_size": 1 if args.profile == "FAST" else 5,
            "cpu_threads": 2,
            "timeout": 300,
            "max_attempts": 1,
        }
        config_file = root / "configuration.json"
        config_file.write_text(json.dumps({"token": token, "stt": settings}))
        config_file.chmod(0o600)
        with socket.socket() as s:
            s.bind(("127.0.0.1", 0))
            port = s.getsockname()[1]
        fixture = {
            "url": f"http://127.0.0.1:{port}",
            "token": token,
            "marker": "MP03B-" + secrets.token_hex(12),
            "source_sha256": case["sha256"],
            "reference": case["reference"],
        }

        def start():
            nonlocal api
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
                    with socket.create_connection(("127.0.0.1", port), timeout=0.1):
                        return
                except OSError:
                    time.sleep(0.1)
            raise RuntimeError("Isolated API not ready")

        def stop():
            nonlocal api
            if api is not None:
                api.terminate()
                api.wait(timeout=10)
                api = None

        def phase(name):
            output = adb(
                "shell",
                "am",
                "instrument",
                "-w",
                "-r",
                "-e",
                "whisper_phase",
                name,
                "-e",
                "class",
                "com.nikodindon.memopousse.integration.PhoneWhisperTest",
                PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner",
            ).stdout.decode(errors="replace")
            (
                args.root
                / (
                    "phone-"
                    + args.profile
                    + "-"
                    + str(time.time_ns())
                    + "-"
                    + name
                    + ".log"
                )
            ).write_text(output)
            if not re.search(r"OK \(1 test\)", output) or "FAILURES!!!" in output:
                raise RuntimeError("Real Whisper phone phase failed: " + name)
            print("PASS:", args.profile, "phone", name, flush=True)

        try:
            start()
            existing = adb("reverse", "--list").stdout.decode()
            assert not any(
                line.split()[1:2] == [f"tcp:{port}"] for line in existing.splitlines()
            )
            adb("reverse", f"tcp:{port}", f"tcp:{port}")
            reversed_port = True
            if (
                adb(
                    "shell",
                    "run-as",
                    PACKAGE,
                    "test",
                    "-e",
                    "files/whisper-test-state.json",
                    allow=True,
                ).returncode
                == 0
            ):
                raise RuntimeError("Prior Whisper state exists; refusing overwrite")
            for name, data in [
                ("whisper-test-fixture.json", json.dumps(fixture).encode()),
                ("whisper-test-speech.wav", speech),
            ]:
                if (
                    adb(
                        "shell",
                        "run-as",
                        PACKAGE,
                        "test",
                        "-e",
                        "files/" + name,
                        allow=True,
                    ).returncode
                    == 0
                ):
                    raise RuntimeError(
                        "Prior Whisper fixture exists; refusing overwrite"
                    )
                adb("shell", "-T", "run-as", PACKAGE, "tee", "files/" + name, data=data)
            provisioned = True
            phase("setup")
            phase("import" if args.import_fixture else "record")
            stop()
            phase("offline")
            adb("shell", "am", "force-stop", PACKAGE)
            phase("restart")
            start()
            worker = subprocess.Popen(
                [
                    sys.executable,
                    str(ROOT / "scripts/whisper_pipeline.py"),
                    "--root",
                    str(root),
                    "--ledger-root",
                    str(args.root),
                    "--worker",
                    "--stage",
                    "phone-" + args.profile,
                    "--authorized",
                ],
                env=env,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )
            adb(
                "shell",
                "am",
                "start",
                "-W",
                "-n",
                PACKAGE + "/com.nikodindon.memopousse.MainActivity",
            )
            phase("finish")
            state = json.loads(
                adb(
                    "exec-out",
                    "run-as",
                    PACKAGE,
                    "cat",
                    "files/whisper-test-state.json",
                ).stdout
            )
            (args.root / ("phone-" + args.profile + "-result.json")).write_text(
                json.dumps(
                    {
                        k: state[k]
                        for k in [
                            "recognized",
                            "detected_language",
                            "duration_ms",
                            "audio_sha256",
                        ]
                    }
                )
            )
            phase("cleanup")
            completed = True
        finally:
            if provisioned and not completed:
                try:
                    if api is None:
                        start()
                    phase("cleanup")
                except (RuntimeError, OSError, subprocess.SubprocessError):
                    print(
                        "Targeted cleanup incomplete: keep fixture for recovery; never clear app data.",
                        file=sys.stderr,
                    )
            if reversed_port:
                adb("reverse", "--remove", f"tcp:{port}", allow=True)
            if worker is not None:
                worker.terminate()
                try:
                    worker.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    worker.kill()
                    worker.wait()
            stop()


if __name__ == "__main__":
    main()
