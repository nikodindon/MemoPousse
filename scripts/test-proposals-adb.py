#!/usr/bin/env python3
"""Physical opt-in E2E using isolated Room/API and fake extraction/card workers only."""

import json
import secrets
import socket
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SERIAL = "0N14A16I24104423"
PACKAGE = "com.nikodindon.memopousse.debug"


def main():
    if sys.argv[1:] != [SERIAL]:
        raise SystemExit("Pass the explicitly authorized phone serial")
    def adb(*args, data=None):
        result = subprocess.run(["adb", "-s", SERIAL, *args], input=data, capture_output=True, timeout=240)
        if result.returncode:
            raise RuntimeError("ADB fixture operation failed; no command or credentials logged")
        return result.stdout.decode()
    devices = subprocess.check_output(["adb", "devices", "-l"], text=True)
    if not any(line.split()[:2] == [SERIAL, "device"] for line in devices.splitlines()):
        raise SystemExit("Phone must be authorized and connected; no phone changes made")
    policy = adb("shell", "dumpsys", "window", "policy")
    if "showing=true" in policy or "mInputRestricted=true" in policy:
        raise SystemExit("Unlock phone; no lock bypass attempted")
    with tempfile.TemporaryDirectory(prefix="memopousse-proposal-e2e-") as directory:
        root = Path(directory); token = secrets.token_urlsafe(48)
        (root / "token").write_text(token); (root / "token").chmod(0o600)
        with socket.socket() as sock:
            sock.bind(("127.0.0.1",0)); port = sock.getsockname()[1]
        processes = []; reversed_port = False
        try:
            for mode in ["api", "worker"]:
                processes.append(subprocess.Popen([sys.executable, str(ROOT / "scripts/fake-card-pipeline.py"), mode, str(root), "--port", str(port)],
                    stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL))
            opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
            for _ in range(60):
                try:
                    req = urllib.request.Request(f"http://127.0.0.1:{port}/ready", headers={"Authorization":"Bearer "+token})
                    with opener.open(req,timeout=2) as response:
                        if json.load(response)["status"] == "ready":break
                except (OSError,ValueError):pass
                time.sleep(.2)
            else:raise RuntimeError("Isolated API not ready")
            if f"tcp:{port}" in adb("reverse", "--list"):raise RuntimeError("Refuse replacing an existing reverse")
            adb("reverse",f"tcp:{port}",f"tcp:{port}"); reversed_port=True
            adb("shell","run-as",PACKAGE,"sh","-c","'cat > files/proposal-e2e-token'",data=token.encode())
            output=adb("shell","am","instrument","-w","-e","class","com.nikodindon.memopousse.integration.ProposalPhoneTest",
                       "-e","proposal_e2e","true","-e","proposal_port",str(port),PACKAGE+".test/androidx.test.runner.AndroidJUnitRunner")
            if "OK (1 test)" not in output:
                # This suite contains synthetic data only; it never reads owner notes or credentials.
                print(output)
                raise RuntimeError("Physical proposal fixture failed")
            print("PASS: synthetic capture/sync/verification/proposals/edit/accept/reject/quiz/backup/restore/idempotence")
        finally:
            # A USB disconnect must not skip termination of our isolated host processes.
            try:
                if reversed_port:adb("reverse","--remove",f"tcp:{port}")
            except (RuntimeError, subprocess.TimeoutExpired):
                print("Temporary ADB reverse cleanup pending reconnection")
            try:adb("shell","run-as",PACKAGE,"rm","-f","files/proposal-e2e-token")
            except (RuntimeError, subprocess.TimeoutExpired):
                print("Synthetic E2E token file cleanup pending reconnection")
            for process in reversed(processes):
                process.terminate()
                try:process.wait(timeout=10)
                except subprocess.TimeoutExpired:process.kill();process.wait()


if __name__ == "__main__":main()
