#!/usr/bin/env python3
"""Opt-in isolated real-model API/worker harness; never imports models in HTTP mode."""

import argparse
import contextlib
import fcntl
import json
import os
import signal
import sys
import threading
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "backend"))
from app.config import Settings
from app.stt.config import STTSettings


def configuration(root):
    data = json.loads((root / "configuration.json").read_text())
    return Settings(
        data["token"], root / "backend.sqlite3", stt=STTSettings(**data["stt"])
    )


# The optional marker records no content and runs inside spawned test children too.
if os.environ.get("MEMOPOUSSE_03B_INFERENCE_MARKER"):
    from faster_whisper import WhisperModel

    original_transcribe = WhisperModel.generate_segments

    def traced_transcribe(self, *args, **kwargs):
        Path(os.environ["MEMOPOUSSE_03B_INFERENCE_MARKER"]).write_text(str(os.getpid()))
        yield from original_transcribe(self, *args, **kwargs)

    WhisperModel.generate_segments = traced_transcribe


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--api", action="store_true")
    parser.add_argument("--port", type=int, default=8098)
    parser.add_argument("--worker", action="store_true")
    parser.add_argument("--once", action="store_true")
    parser.add_argument("--stage", default="phone")
    parser.add_argument("--ledger-root", type=Path, required=True)
    parser.add_argument("--authorized", action="store_true")
    parser.add_argument(
        "--campaign-03c-case",
        help="Explicit frozen 03C case; requires its separate budget approval",
    )
    parser.add_argument(
        "--human-root",
        type=Path,
        help="Hash-bound French corpus using the same 03C ledger",
    )
    args = parser.parse_args()
    if not args.authorized:
        raise SystemExit("Explicit local qualification authorization required")
    settings = configuration(args.root)
    if args.api:
        import uvicorn
        from app.main import create_app

        uvicorn.run(
            create_app(settings),
            host="127.0.0.1",
            port=args.port,
            access_log=False,
            log_level="error",
        )
        return
    if not args.worker:
        raise SystemExit("Choose --api or --worker")
    from app.storage import Store
    from app.stt.engines import SupervisedEngine
    from app.stt.media import STTError
    from app.stt.storage import AudioStore
    from app.stt.worker import STTWorker
    from whisper_benchmark import reserve

    class CountedEngine:
        def transcribe(self, path, language, mime, digest):
            with contextlib.ExitStack() as stack:
                if args.campaign_03c_case:
                    lock = stack.enter_context(
                        (args.ledger_root / "running.lock").open("a")
                    )
                    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
                return self._transcribe(path, language, mime, digest)

        def _transcribe(self, path, language, mime, digest):
            try:
                if args.human_root:
                    import importlib.util

                    spec = importlib.util.spec_from_file_location(
                        "human03c", ROOT / "scripts/whisper-human03c.py"
                    )
                    human = importlib.util.module_from_spec(spec)
                    spec.loader.exec_module(human)
                    case, expected_model, approval = human.validate(
                        args.human_root, args.ledger_root, args.campaign_03c_case
                    )
                    if not (
                        args.once
                        and digest == case["sha256"]
                        and language == "fr"
                        and settings.stt.profile == case["profile"]
                        and settings.stt.model == expected_model["id"]
                        and settings.stt.model_revision == expected_model["revision"]
                        and settings.stt.model_path == expected_model["path"]
                        and settings.stt.device == "cpu"
                        and settings.stt.compute_type == "int8"
                        and settings.stt.cpu_threads == 2
                        and settings.stt.vad
                        and settings.stt.beam_size
                        == (1 if case["profile"] == "FAST" else 5)
                    ):
                        raise RuntimeError("Human case does not match worker")
                    if (
                        human.available_ram()
                        < (4 if case["profile"] == "MEDIUM" else 1.5) * 1024**3
                    ):
                        raise RuntimeError("Insufficient RAM before model call")
                    entry = human.parent03c.reserve(args.ledger_root, case)
                    entry.update(
                        protocol_sha256=approval["protocol_sha256"],
                        corpus_sha256=approval["corpus_sha256"],
                        duration_seconds=case["duration_seconds"],
                        parameters=settings.stt.parameters(),
                        model=settings.stt.model,
                        model_revision=settings.stt.model_revision,
                        available_ram_bytes=human.available_ram(),
                        load_average_start=list(os.getloadavg()),
                    )
                elif args.campaign_03c_case:
                    import importlib.util

                    spec = importlib.util.spec_from_file_location(
                        "campaign03c", ROOT / "scripts/whisper-03c.py"
                    )
                    campaign = importlib.util.module_from_spec(spec)
                    spec.loader.exec_module(campaign)
                    plan = json.loads((args.ledger_root / "plan.json").read_text())
                    case = next(
                        c for c in plan["cases"] if c["id"] == args.campaign_03c_case
                    )
                    expected_model = json.loads(
                        Path(plan["model_manifest"]).read_text()
                    )[0 if case["profile"] == "FAST" else 1]
                    if not (
                        case.get("human_listening_approved")
                        and case["sha256"] == digest
                        and case["language"] == language
                        and case["profile"] == settings.stt.profile
                        and expected_model["id"] == settings.stt.model
                        and expected_model["revision"] == settings.stt.model_revision
                        and settings.stt.beam_size
                        == (1 if case["profile"] == "FAST" else 5)
                        and settings.stt.cpu_threads == 2
                        and settings.stt.vad
                        and settings.stt.device == "cpu"
                        and settings.stt.compute_type == "int8"
                    ):
                        raise RuntimeError(
                            "Frozen 03C case does not match worker input/settings"
                        )
                    entry = campaign.reserve(args.ledger_root, case)
                    entry["parameters"] = settings.stt.parameters()
                else:
                    entry = reserve(
                        args.ledger_root,
                        args.stage + "-" + path.name,
                        settings.stt.profile,
                        "pipeline",
                    )
            except RuntimeError:
                raise STTError("QUALIFICATION_BUDGET") from None
            started = time.monotonic()
            try:
                result = SupervisedEngine(settings.stt).transcribe(
                    path, language, mime, digest
                )
                row = {
                    **entry,
                    "status": "OK",
                    "elapsed_seconds": time.monotonic() - started,
                    "detected_language": result.language,
                    "metrics": result.metrics,
                }
                if args.human_root:
                    import resource

                    from whisper_benchmark import scores

                    row.update(
                        status="OUTPUT_RECEIVED",
                        kind="real_api_worker",
                        text=result.text,
                        timings=result.metrics,
                        call_seconds=result.metrics.get(
                            "total_seconds", row["elapsed_seconds"]
                        ),
                        process_seconds=row["elapsed_seconds"],
                        max_rss_kib=resource.getrusage(
                            resource.RUSAGE_CHILDREN
                        ).ru_maxrss,
                        rtf=result.metrics.get("total_seconds", row["elapsed_seconds"])
                        / case["duration_seconds"],
                        semantic_review="PENDING",
                        load_average_end=list(os.getloadavg()),
                    )
                    row.update(scores(case["reference"], result.text))
                return result
            except STTError as e:
                row = {
                    **entry,
                    "status": "ERROR",
                    "error": e.code,
                    "elapsed_seconds": time.monotonic() - started,
                }
                raise
            finally:
                if "row" in locals():
                    with (args.ledger_root / "pipeline-results.jsonl").open("a") as f:
                        f.write(json.dumps(row) + "\n")
                        f.flush()
                        os.fsync(f.fileno())
                    if args.human_root:
                        target = args.human_root / "results.jsonl"
                        with target.open("a") as f:
                            f.write(json.dumps(row, ensure_ascii=False) + "\n")
                            f.flush()
                            os.fsync(f.fileno())
                        target.chmod(0o600)
                        backup = (
                            ROOT / "artifacts/qualification/whisper-03c/attempts.jsonl"
                        )
                        backup.write_bytes(
                            (args.ledger_root / "attempts.jsonl").read_bytes()
                        )
                        backup.chmod(0o600)

    stopped = threading.Event()
    for sig in [signal.SIGTERM, signal.SIGINT]:
        signal.signal(sig, lambda *_: stopped.set())
    worker = STTWorker(
        AudioStore(Store(settings.database_path), settings.stt), CountedEngine()
    )
    while not stopped.is_set():
        worked = worker.run_once()
        if args.once:
            break
        if not worked:
            stopped.wait(1)


if __name__ == "__main__":
    main()
