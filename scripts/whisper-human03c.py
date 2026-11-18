#!/usr/bin/env python3
"""Eight hash-bound French human comparisons, sharing the existing 03C ledger."""

import argparse
import fcntl
import hashlib
import importlib.util
import json
import os
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
from whisper_benchmark import scores

spec = importlib.util.spec_from_file_location(
    "parent03c", ROOT / "scripts/whisper-03c.py"
)
parent03c = importlib.util.module_from_spec(spec)
spec.loader.exec_module(parent03c)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def validate(root, parent, case_id):
    protocol_path = ROOT / "backend/tests/fixtures/whisper_03c_french_v2.json"
    protocol = json.loads(protocol_path.read_text())
    approval = json.loads((root / "corpus-approval.json").read_text())
    corpus_path = root / "corpus.json"
    corpus = json.loads(corpus_path.read_text())
    if not (
        approval["campaign"] == protocol["version"] == "03C-FR-v2"
        and approval["maximum_attempts"] == protocol["maximum_main_attempts"] == 8
        and approval["parent_maximum"] == protocol["parent_maximum"] == 20
        and approval["protocol_sha256"]
        == corpus["protocol_sha256"]
        == digest(protocol_path)
        and approval["corpus_sha256"] == digest(corpus_path)
        and approval["case_ids"] == protocol["order"]
        and case_id in protocol["order"]
    ):
        raise RuntimeError("Protocol/corpus authorization mismatch")
    for clip_id in ("H1", "H2", "H3", "H4"):
        clip = corpus["clips"][clip_id]
        if not (
            clip["owner_auditory_approval"]
            and clip["reference_confirmed"]
            and clip["consent_evidence"]
            and digest(Path(clip["local_file"])) == clip["sha256"]
        ):
            raise RuntimeError("Corpus not fully approved or source changed")
    ledger = parent / "attempts.jsonl"
    rows = [
        json.loads(line) for line in ledger.read_text().splitlines() if line.strip()
    ]
    previous = [r["case"] for r in rows if r["case"].startswith("FR2-")]
    if (
        len(previous) >= 8
        or previous != protocol["order"][: len(previous)]
        or case_id != protocol["order"][len(previous)]
    ):
        raise RuntimeError("French campaign spent, replayed or out of order")
    _, clip_id, profile = case_id.split("-")
    clip = corpus["clips"][clip_id]
    models = json.loads(
        Path(
            json.loads((parent / "plan.json").read_text())["model_manifest"]
        ).read_text()
    )
    model = models[0 if profile == "FAST" else 1]
    fixed = protocol["fixed"]
    if fixed != {
        "engine": "faster_whisper",
        "device": "cpu",
        "compute_type": "int8",
        "cpu_threads": 2,
        "vad": True,
        "language": "fr",
        "condition_on_previous_text": False,
        "task": "transcribe",
        "temperature_fallback": [0.0, 0.2, 0.4, 0.6, 0.8, 1.0],
        "retries": 0,
        "concurrency": 1,
    }:
        raise RuntimeError("Unexpected frozen settings")
    return (
        {
            "id": case_id,
            "group": "human",
            "profile": profile,
            "language": "fr",
            "reference": clip["reference"],
            "sha256": clip["sha256"],
            "path": clip["local_file"],
            "duration_seconds": clip["duration_seconds"],
        },
        model,
        approval,
    )


def available_ram():
    values = dict(
        line.split(":", 1) for line in Path("/proc/meminfo").read_text().splitlines()
    )
    return int(values["MemAvailable"].split()[0]) * 1024


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--parent", type=Path, required=True)
    parser.add_argument("--case", required=True)
    args = parser.parse_args()
    with (args.parent / "running.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        case, model, approval = validate(args.root, args.parent, args.case)
        ram = available_ram()
        minimum = (4 if case["profile"] == "MEDIUM" else 1.5) * 1024**3
        if ram < minimum:
            raise SystemExit("Insufficient available RAM; no attempt reserved")
        row = parent03c.reserve(args.parent, case)
        row.update(
            protocol_sha256=approval["protocol_sha256"],
            corpus_sha256=approval["corpus_sha256"],
            model=model["id"],
            model_revision=model["revision"],
            available_ram_bytes=ram,
            load_average_start=list(os.getloadavg()),
            duration_seconds=case["duration_seconds"],
        )
        source = Path(case["path"])
        spec_file = args.root / "current-case.json"
        spec_file.write_text(
            json.dumps(
                {
                    "case": {"file": source.name, "sha256": case["sha256"]},
                    "corpus": str(source.parent),
                    "model": model,
                    "profile": case["profile"],
                    "language": "fr",
                    "warm": False,
                }
            )
        )
        spec_file.chmod(0o600)
        started = time.monotonic()
        try:
            output = subprocess.run(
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
            data = json.loads(output.stdout)
            row.update(data)
            row.update(scores(case["reference"], data["text"]))
            row.update(
                status="OUTPUT_RECEIVED",
                semantic_review="PENDING",
                rtf=data["call_seconds"] / case["duration_seconds"],
            )
        except (
            OSError,
            subprocess.SubprocessError,
            ValueError,
            TypeError,
            KeyError,
        ) as error:
            row.update(status="ERROR", error_type=type(error).__name__)
        finally:
            row.update(
                process_seconds=time.monotonic() - started,
                load_average_end=list(os.getloadavg()),
            )
            path = args.root / "results.jsonl"
            with path.open("a") as f:
                f.write(json.dumps(row, ensure_ascii=False) + "\n")
                f.flush()
                os.fsync(f.fileno())
            path.chmod(0o600)
            # Keep the one shared budget journal durable outside /tmp after every attempt.
            backup = ROOT / "artifacts/qualification/whisper-03c/attempts.jsonl"
            backup.write_bytes((args.parent / "attempts.jsonl").read_bytes())
            backup.chmod(0o600)
        print(
            json.dumps(
                {
                    "attempt": row["attempt"],
                    "case": row["case"],
                    "status": row["status"],
                }
            )
        )
        if row["status"] == "ERROR":
            raise SystemExit(1)


if __name__ == "__main__":
    main()
