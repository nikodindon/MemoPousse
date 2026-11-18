#!/usr/bin/env python3
"""Opt-in local review E2E. Never uninstalls, clears data, or invokes a model.

Use --migration-from-v4 once before the first 04A target APK installation to verify
legacy row/audio fingerprints on the device. The test APK is installed first.
On failure retain the fixture registry for inspection; --cleanup removes only it.
"""

import argparse
import os
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = "com.nikodindon.memopousse.debug"


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial")
    parser.add_argument("--migration-from-v4", action="store_true")
    parser.add_argument("--cleanup", action="store_true")
    args = parser.parse_args()
    logs = Path(tempfile.mkdtemp(prefix="memopousse-review-04a-"))
    os.chmod(logs, 0o700)

    def command(argv: list[str], name: str) -> str:
        result = subprocess.run(argv, capture_output=True, timeout=600, check=False)
        path = logs / f"{name}.log"
        path.write_bytes(result.stdout + result.stderr)
        path.chmod(0o600)
        if result.returncode:
            raise RuntimeError(f"{name} failed; inspect private log {path}")
        return result.stdout.decode(errors="replace")

    def adb(*argv: str, name: str) -> str:
        return command(["adb", "-s", args.serial, *argv], name)

    def phase(name: str, baseline: bool = False) -> None:
        test = "ReviewMigrationBaselineTest" if baseline else "ReviewPhoneTest"
        key = "review_baseline" if baseline else "review_phase"
        output = adb(
            "shell",
            "am",
            "instrument",
            "-w",
            "-r",
            "-e",
            "class",
            f"com.nikodindon.memopousse.integration.{test}",
            "-e",
            key,
            name,
            PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner",
            name=f"{test}-{name}",
        )
        if "OK (1 test)" not in output or any(
            marker in output
            for marker in [
                "FAILURES!!!",
                "INSTRUMENTATION_FAILED",
                "INSTRUMENTATION_ABORTED",
                "INSTRUMENTATION_STATUS_CODE: -3",
                "INSTRUMENTATION_STATUS_CODE: -4",
            ]
        ):
            raise RuntimeError(
                f"{test}/{name} failed or skipped; private logs in {logs}"
            )
        print(f"{test}/{name}: PASS")

    command(["adb", "devices", "-l"], "devices")
    if adb("get-state", name="state").strip() != "device":
        raise RuntimeError("Device must be connected and authorized")
    policy = adb("shell", "dumpsys", "window", "policy", name="lock-state")
    if "showing=true" in policy or "mInputRestricted=true" in policy:
        raise RuntimeError("Owner must unlock the device; no lock bypass")
    command(
        [
            str(ROOT / "android/gradlew"),
            "-p",
            str(ROOT / "android"),
            "--max-workers=1",
            ":app:assembleDebug",
            ":app:assembleDebugAndroidTest",
        ],
        "build",
    )
    adb(
        "install",
        "-r",
        str(
            ROOT
            / "android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
        ),
        name="test-apk",
    )
    if args.migration_from_v4:
        phase("before", baseline=True)
    adb(
        "install",
        "-r",
        str(ROOT / "android/app/build/outputs/apk/debug/app-debug.apk"),
        name="target-apk",
    )
    adb(
        "shell",
        "am",
        "start",
        "-W",
        "-n",
        PACKAGE + "/com.nikodindon.memopousse.MainActivity",
        name="launch",
    )
    if args.migration_from_v4:
        phase("after", baseline=True)
    if args.cleanup:
        phase("cleanup")
    else:
        phase("prepare")
        phase("exercise")
        adb("shell", "am", "force-stop", PACKAGE, name="real-process-stop")
        phase("resume")
    print(f"Private logs: {logs}. No model or cloud call; no app data cleared.")


if __name__ == "__main__":
    main()
