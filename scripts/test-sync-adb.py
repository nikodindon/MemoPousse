#!/usr/bin/env python3
"""Isolated physical-device sync test. Requires the backend dev venv + Android SDK.

No private server, global phone setting, uninstall or data clear. The optional
instrumentation test is provisioned privately and run once per explicit phase.
"""

import json
import os
import re
import secrets
import socket
import sqlite3
import subprocess
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = "com.nikodindon.memopousse.debug"


def main(serial: str, ai: bool = False, hold: bool = False, audio: bool = False) -> None:
    def command(
        args: list[str], data: bytes | None = None, allow_failure: bool = False
    ) -> subprocess.CompletedProcess[bytes]:
        result = subprocess.run(
            args,
            input=data,
            capture_output=True,
            check=False,
            timeout=600 if args[0].endswith("gradlew") else 180,
        )
        if result.returncode and not allow_failure:
            # Never echo commands, fixture JSON, token or personal responses.
            if args[0].endswith("gradlew"):
                Path("/tmp/memopousse-sync-build.log").write_bytes(
                    result.stdout + result.stderr
                )
                raise RuntimeError("Gradle failed; see /tmp/memopousse-sync-build.log")
            raise RuntimeError("Test command failed: " + args[0])
        return result

    def adb(*args, **kwargs):
        return command(["adb", "-s", serial, *args], **kwargs)

    command(["adb", "devices", "-l"])
    assert adb("get-state").stdout.strip() == b"device"
    command(
        [
            str(ROOT / "android/gradlew"),
            "-p",
            str(ROOT / "android"),
            "--max-workers=1",
            ":app:testDebugUnitTest",
            ":app:lintDebug",
            ":app:assembleDebug",
            ":app:assembleDebugAndroidTest",
        ]
    )
    adb(
        "install", "-r", str(ROOT / "android/app/build/outputs/apk/debug/app-debug.apk")
    )
    adb(
        "install",
        "-r",
        str(
            ROOT
            / "android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
        ),
    )
    with tempfile.TemporaryDirectory(prefix="memopousse-e2e-") as directory:
        root = Path(directory)
        (root / "token").write_text(secrets.token_urlsafe(48))
        (root / "token").chmod(0o600)
        with socket.socket() as probe:
            probe.bind(("127.0.0.1", 0))
            port = probe.getsockname()[1]
        fixture = {
            "url": f"http://127.0.0.1:{port}",
            "token": (root / "token").read_text(),
            "marker": "MP01B-" + secrets.token_hex(12),
        }
        process = None
        provisioned = False
        reversed_port = False
        completed = False
        ai_processes = []

        def start() -> None:
            nonlocal process
            process = subprocess.Popen(
                [
                    sys.executable,
                    str(Path(__file__).resolve()),
                    "--server",
                    str(root),
                    str(port),
                ],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )
            for _ in range(100):
                if process.poll() is not None:
                    raise RuntimeError("Isolated backend exited before readiness")
                try:
                    with socket.create_connection(("127.0.0.1", port), timeout=0.2):
                        return
                except OSError:
                    time.sleep(0.1)
            raise RuntimeError("Isolated backend did not start")

        def stop() -> None:
            nonlocal process
            if process is not None:
                process.terminate()
                try:
                    process.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()
                process = None

        def phase(name: str) -> None:
            result = adb(
                "shell",
                "am",
                "instrument",
                "-w",
                "-r",
                "-e",
                "sync_phase",
                name,
                "-e",
                "class",
                "com.nikodindon.memopousse.integration.PhoneSyncTest",
                PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner",
            )
            output = result.stdout.decode(errors="replace")
            if (
                not re.search(r"OK \(1 test\)", output)
                or "FAILURES!!!" in output
                or "INSTRUMENTATION_FAILED" in output
                or "INSTRUMENTATION_STATUS_CODE: -3" in output
                or "INSTRUMENTATION_STATUS_CODE: -4" in output
            ):
                Path("/tmp/memopousse-sync-phase.log").write_text(output)
                raise RuntimeError(
                    "Device sync phase failed: "
                    + name
                    + "; see /tmp/memopousse-sync-phase.log"
                )
            if name != "cleanup":
                state = json.loads(
                    adb(
                        "exec-out",
                        "run-as",
                        PACKAGE,
                        "cat",
                        "files/sync-test-state.json",
                    ).stdout
                )
                pid = int(state["last_pid"])
                if pid <= 0:
                    raise RuntimeError("Invalid test process ID")
                # Inspect only the known MemoPousse PID; never print or persist these logs.
                logs = adb("logcat", "--pid=" + str(pid), "-d").stdout
                if fixture["token"].encode() in logs:
                    raise RuntimeError("A token appeared in the app process logs")
            print("PASS: device sync " + name, flush=True)

        try:
            if ai:
                with socket.socket() as probe:
                    probe.bind(("127.0.0.1", 0))
                    provider_port = probe.getsockname()[1]
                ai_config = {
                    "enabled": True,
                    "kind": "self_hosted",
                    "url": f"http://127.0.0.1:{provider_port}/v1",
                    "model": "synthetic-fixture",
                    "timeout": 10.0,
                    "temperature": 0.0,
                    "max_tokens": 2048,
                    "max_attempts": 2,
                    "daily_attempt_limit": 100,
                    "queue_limit": 100,
                    "json_mode": False,
                }
                (root / "ai-settings.json").write_text(json.dumps(ai_config))
                provider = subprocess.Popen(
                    [
                        sys.executable,
                        str(ROOT / "backend/tests/fake_llm.py"),
                        "--port",
                        str(provider_port),
                        "--count-file",
                        str(root / "provider-calls"),
                    ],
                    stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL,
                )
                ai_processes.append(provider)
                for _ in range(100):
                    if provider.poll() is not None:
                        raise RuntimeError("Synthetic provider exited before readiness")
                    try:
                        with socket.create_connection(
                            ("127.0.0.1", provider_port), timeout=0.2
                        ):
                            break
                    except OSError:
                        time.sleep(0.1)
                else:
                    raise RuntimeError("Synthetic provider did not start")
                fixture["ai"] = True
            if audio:
                with socket.socket() as probe:
                    probe.bind(("127.0.0.1", 0))
                    stt_port = probe.getsockname()[1]
                stt_config = {"enabled": True, "engine": "litellm", "kind": "self_hosted",
                    "url": f"http://127.0.0.1:{stt_port}/v1", "model": "synthetic-stt", "timeout": 15}
                (root / "stt-settings.json").write_text(json.dumps(stt_config))
                ai_processes.append(subprocess.Popen([sys.executable,
                    str(ROOT / "backend/tests/fake_stt.py"), "--port", str(stt_port)],
                    stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL))
                fixture["audio"] = True
            start()
            if ai:
                worker_env = {
                    **os.environ,
                    "MEMOPOUSSE_API_TOKEN_FILE": str(root / "token"),
                    "MEMOPOUSSE_API_TOKEN": "",
                    "MEMOPOUSSE_DATABASE_PATH": str(root / "backend.sqlite3"),
                    "MEMOPOUSSE_AI_ENABLED": "true",
                    "MEMOPOUSSE_AI_KIND": "self_hosted",
                    "MEMOPOUSSE_AI_URL": ai_config["url"],
                    "MEMOPOUSSE_AI_MODEL": ai_config["model"],
                    "MEMOPOUSSE_AI_TIMEOUT": "10",
                    "MEMOPOUSSE_AI_TEMPERATURE": "0",
                    "MEMOPOUSSE_AI_MAX_TOKENS": "2048",
                    "MEMOPOUSSE_AI_MAX_ATTEMPTS": "2",
                    "MEMOPOUSSE_AI_DAILY_ATTEMPTS": "100",
                    "MEMOPOUSSE_AI_QUEUE_LIMIT": "100",
                    "MEMOPOUSSE_AI_JSON_MODE": "false",
                    "MEMOPOUSSE_AI_PRIVATE_GATEWAY": "false",
                    "MEMOPOUSSE_AI_KEY": "",
                    "MEMOPOUSSE_AI_KEY_FILE": "",
                }
                ai_processes.append(
                    subprocess.Popen(
                        [sys.executable, "-m", "app.ai_worker"],
                        cwd=ROOT / "backend",
                        env=worker_env,
                        stdout=subprocess.DEVNULL,
                        stderr=subprocess.DEVNULL,
                    )
                )
            if audio:
                worker_env = {**os.environ, "MEMOPOUSSE_API_TOKEN_FILE": str(root / "token"),
                    "MEMOPOUSSE_DATABASE_PATH": str(root / "backend.sqlite3"),
                    "MEMOPOUSSE_AI_ENABLED": "false", "MEMOPOUSSE_STT_ENABLED": "true",
                    "MEMOPOUSSE_STT_ENGINE": "litellm", "MEMOPOUSSE_STT_KIND": "self_hosted",
                    "MEMOPOUSSE_STT_URL": stt_config["url"], "MEMOPOUSSE_STT_MODEL": "synthetic-stt",
                    "MEMOPOUSSE_STT_KEY": "", "MEMOPOUSSE_STT_KEY_FILE": "",
                    "MEMOPOUSSE_STT_TIMEOUT": "15"}
                ai_processes.append(subprocess.Popen([sys.executable, "-m", "app.stt_worker"],
                    cwd=ROOT / "backend", env=worker_env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL))
            existing = adb("reverse", "--list").stdout.decode()
            assert not any(
                line.split()[1:2] == [f"tcp:{port}"] for line in existing.splitlines()
            )
            adb("reverse", f"tcp:{port}", f"tcp:{port}")
            reversed_port = True
            for filename in ("sync-test-fixture.json", "sync-test-state.json"):
                if (
                    adb(
                        "shell",
                        "run-as",
                        PACKAGE,
                        "test",
                        "-e",
                        "files/" + filename,
                        allow_failure=True,
                    ).returncode
                    == 0
                ):
                    raise RuntimeError(
                        "An earlier sync test fixture exists; do not overwrite it"
                    )
            adb("shell", "run-as", PACKAGE, "mkdir", "-p", "files")
            # tee stdout is captured and discarded, never printed; secret is only stdin.
            adb(
                "shell",
                "-T",
                "run-as",
                PACKAGE,
                "tee",
                "files/sync-test-fixture.json",
                data=json.dumps(fixture).encode(),
            )
            adb(
                "shell",
                "run-as",
                PACKAGE,
                "chmod",
                "600",
                "files/sync-test-fixture.json",
            )
            provisioned = True
            phase("online")
            if audio:
                phase("audio_online")
            if ai:
                phase("ai")
                stop()
                phase("ai_offline")
                start()
                phase("ai_resume")
                assert (root / "provider-calls").read_text() == "1"
                if hold:
                    print(
                        "READY: isolated synthetic AI scenario at "
                        + str(root)
                        + "; press Enter after visual checks to clean up.",
                        flush=True,
                    )
                    input()
            else:
                stop()
                phase("offline")
                if audio:
                    phase("audio_offline")
                adb("shell", "am", "force-stop", PACKAGE)
                assert (
                    adb("shell", "pidof", PACKAGE, allow_failure=True).returncode != 0
                )
                adb(
                    "shell",
                    "am",
                    "start",
                    "-W",
                    "-n",
                    PACKAGE + "/com.nikodindon.memopousse.MainActivity",
                )
                assert adb("shell", "pidof", PACKAGE).stdout.strip()
                phase("restart")
                if audio:
                    phase("audio_restart")
                start()
                # Foreground recovery is automatic: no manual-sync command is sent here.
                adb(
                    "shell",
                    "am",
                    "start",
                    "-W",
                    "-n",
                    PACKAGE + "/com.nikodindon.memopousse.MainActivity",
                )
                state = json.loads(
                    adb(
                        "exec-out",
                        "run-as",
                        PACKAGE,
                        "cat",
                        "files/sync-test-state.json",
                    ).stdout
                )
                deadline = time.monotonic() + 180
                while True:
                    with sqlite3.connect(root / "backend.sqlite3") as db:
                        exists = db.execute(
                            "SELECT 1 FROM captures WHERE id=?", (state["offline"],)
                        ).fetchone()
                    if exists:
                        break
                    if time.monotonic() > deadline:
                        raise RuntimeError("Automatic WorkManager recovery timed out")
                    time.sleep(2)
                phase("resume")
                if audio:
                    phase("audio_resume")
                    if hold:
                        print(
                            "READY: isolated synthetic audio transcript; press Enter after visual checks to clean up.",
                            flush=True,
                        )
                        input()
            phase("cleanup")
            completed = True
            print(
                "PASS: isolated AI extraction/consultation/offline recovery"
                if ai
                else "PASS: real backend, process restart, automatic recovery, idempotence and tombstones",
                flush=True,
            )
        finally:
            if provisioned and not completed:
                try:
                    if process is None:
                        start()
                    phase("cleanup")
                except (
                    RuntimeError,
                    OSError,
                    AssertionError,
                    ValueError,
                    subprocess.SubprocessError,
                ):
                    print(
                        "Cleanup incomplete: only this harness's synthetic notes may remain; no personal data cleared.",
                        file=sys.stderr,
                    )
            if reversed_port:
                adb("reverse", "--remove", f"tcp:{port}", allow_failure=True)
            stop()
            for child in reversed(ai_processes):
                child.terminate()
                try:
                    child.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    child.kill()
                    child.wait()


if __name__ == "__main__":
    if len(sys.argv) == 4 and sys.argv[1] == "--server":
        sys.path.insert(0, str(ROOT / "backend"))
        import uvicorn
        from app.ai.config import AISettings
        from app.config import Settings
        from app.stt.config import STTSettings
        from app.main import create_app

        root = Path(sys.argv[2])
        ai_file = root / "ai-settings.json"
        ai_settings = (
            AISettings(**json.loads(ai_file.read_text()))
            if ai_file.exists()
            else AISettings()
        )
        uvicorn.run(
            create_app(
                Settings(
                    (root / "token").read_text(), root / "backend.sqlite3", ai_settings,
                    STTSettings(**json.loads((root / "stt-settings.json").read_text()))
                    if (root / "stt-settings.json").exists() else STTSettings()
                )
            ),
            host="127.0.0.1",
            port=int(sys.argv[3]),
            access_log=False,
            log_level="critical",
        )
    elif len(sys.argv) >= 3 and sys.argv[1] == "--ai":
        main(sys.argv[-1], ai=True, hold="--hold" in sys.argv[2:-1])
    elif len(sys.argv) >= 3 and sys.argv[1] == "--audio":
        main(sys.argv[-1], audio=True, hold="--hold" in sys.argv[2:-1])
    elif len(sys.argv) == 2:
        main(sys.argv[1])
    else:
        raise SystemExit(
            "Usage: python scripts/test-sync-adb.py AUTHORIZED_DEVICE_SERIAL"
        )
