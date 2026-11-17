#!/usr/bin/env python3
"""Prepared 03C campaign: no inference before separate explicit budget confirmation."""

import argparse
import fcntl
import hashlib
import json
import os
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
from whisper_benchmark import scores


def reserve(root, case):
    approval = root / "approval.json"
    if (
        os.environ.get("MEMOPOUSSE_TEST_WHISPER_03C_CONFIRMED") != "true"
        or not approval.exists()
    ):
        raise RuntimeError("New 20-call budget has not been explicitly confirmed")
    if json.loads(approval.read_text()) != {"campaign": "03C", "budget": 20}:
        raise RuntimeError("Invalid campaign authorization")
    with (root / "attempts.jsonl").open("a+", encoding="utf8") as f:
        fcntl.flock(f, fcntl.LOCK_EX)
        f.seek(0)
        rows = [json.loads(line) for line in f if line.strip()]
        if len(rows) >= 20 or any(row["case"] == case["id"] for row in rows):
            raise RuntimeError("Budget exhausted or case already attempted")
        if case["group"] == "reserve" and not case.get("approved_justification"):
            raise RuntimeError("Reserve requires separately documented justification")
        row = {
            "attempt": len(rows) + 1,
            "case": case["id"],
            "group": case["group"],
            "started_at": time.time(),
            "source_sha256": case["sha256"],
            "reference": case["reference"],
            "language": case["language"],
            "profile": case["profile"],
        }
        f.seek(0, 2)
        f.write(json.dumps(row, ensure_ascii=False) + "\n")
        f.flush()
        os.fsync(f.fileno())
    return row


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--case", required=True)
    args = parser.parse_args()
    plan = json.loads((args.root / "plan.json").read_text())
    case = next(c for c in plan["cases"] if c["id"] == args.case)
    if not case.get("human_listening_approved"):
        raise SystemExit("Auditory reference approval missing; no attempt consumed")
    source = Path(case["path"])
    if hashlib.sha256(source.read_bytes()).hexdigest() != case["sha256"]:
        raise SystemExit("Frozen source hash mismatch")
    models = json.loads(Path(plan["model_manifest"]).read_text())
    model = models[0 if case["profile"] == "FAST" else 1]
    spec = {
        "case": {"file": source.name, "sha256": case["sha256"]},
        "corpus": str(source.parent),
        "model": model,
        "profile": case["profile"],
        "language": case["language"],
        "warm": False,
    }
    # Hold a separate campaign lock throughout the single supervised invocation.
    with (args.root / "running.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        row = reserve(args.root, case)
        row.update(
            model=model["id"],
            model_revision=model["revision"],
            beam_size=1 if case["profile"] == "FAST" else 5,
            cpu_threads=2,
            compute_type="int8",
            vad=True,
            load_average_start=list(os.getloadavg()),
        )
        spec_file = args.root / "current-case.json"
        spec_file.write_text(json.dumps(spec))
        spec_file.chmod(0o600)
        started = time.monotonic()
        try:
            result = subprocess.run(
                [
                    sys.executable,
                    str(ROOT / "scripts/whisper_benchmark.py"),
                    "--child",
                    str(spec_file),
                ],
                capture_output=True,
                timeout=300,
                check=True,
                env={
                    **os.environ,
                    "HF_HUB_OFFLINE": "1",
                    "TRANSFORMERS_OFFLINE": "1",
                    "OMP_NUM_THREADS": "2",
                    "OPENBLAS_NUM_THREADS": "1",
                },
            )
            data = json.loads(result.stdout)
            row.update(data)
            row.update(scores(case["reference"], data["text"]))
            row.update(status="OUTPUT_RECEIVED", semantic_review="PENDING")
        except (
            OSError,
            subprocess.SubprocessError,
            ValueError,
            TypeError,
            KeyError,
        ) as error:
            # Never log payload/stderr; the reserved attempt remains spent.
            row.update(status="ERROR", error_type=type(error).__name__)
        finally:
            row["load_average_end"] = list(os.getloadavg())
            row["process_seconds"] = time.monotonic() - started
            with (args.root / "results.jsonl").open("a", encoding="utf8") as f:
                f.write(json.dumps(row, ensure_ascii=False) + "\n")
                f.flush()
                os.fsync(f.fileno())
        print(json.dumps({"attempt": row["attempt"], "status": row["status"]}))
        if row["status"] == "ERROR":
            raise SystemExit(1)


if __name__ == "__main__":
    main()
