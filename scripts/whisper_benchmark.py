#!/usr/bin/env python3
"""Opt-in, offline, sequential qualification; ledger survives errors and interrupted attempts."""

import argparse
import fcntl
import hashlib
import json
import os
import resource
import signal
import subprocess
import sys
import time
import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def normalize(text):
    value = unicodedata.normalize("NFKC", text).lower().replace("œ", "oe")
    return " ".join(
        "".join(
            " " if unicodedata.category(c).startswith(("P", "Z")) else c for c in value
        ).split()
    )


def distance(a, b):
    row = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        new = [i]
        for j, y in enumerate(b, 1):
            new.append(min(new[-1] + 1, row[j] + 1, row[j - 1] + (x != y)))
        row = new
    return row[-1]


def scores(reference, hypothesis):
    a, b = normalize(reference), normalize(hypothesis)
    words, guessed = a.split(), b.split()
    chars, recognized = a.replace(" ", ""), b.replace(" ", "")
    return {
        "wer": distance(words, guessed) / len(words)
        if words
        else (0 if not guessed else None),
        "cer": distance(chars, recognized) / len(chars)
        if chars
        else (0 if not recognized else None),
        "empty_reference_additions": len(recognized) if not chars else 0,
    }


def reserve(root, key, profile, kind):
    root.mkdir(parents=True, exist_ok=True)
    with (root / "attempts.jsonl").open("a+", encoding="utf8") as f:
        os.chmod(f.name, 0o600)
        fcntl.flock(f, fcntl.LOCK_EX)
        f.seek(0)
        rows = [json.loads(line) for line in f if line.strip()]
        if len(rows) >= 24:
            raise RuntimeError("Qualification budget exhausted")
        if any(r["key"] == key for r in rows):
            raise RuntimeError("Attempt already reserved; no implicit retry")
        value = {
            "attempt": len(rows) + 1,
            "key": key,
            "profile": profile,
            "kind": kind,
            "started_at": time.time(),
        }
        f.seek(0, 2)
        f.write(json.dumps(value) + "\n")
        f.flush()
        os.fsync(f.fileno())
    return value


def child(spec):
    sys.path.insert(0, str(ROOT / "backend"))
    import importlib.metadata

    from app.stt.config import STTSettings
    from app.stt.engines import FasterWhisperEngine

    case = spec["case"]
    model = spec["model"]
    profile = spec["profile"]
    path = Path(spec["corpus"]) / case["file"]
    assert hashlib.sha256(path.read_bytes()).hexdigest() == case["sha256"]
    config = STTSettings(
        enabled=True,
        engine="faster_whisper",
        model=model["id"],
        model_path=model["path"],
        model_revision=model["revision"],
        profile=profile,
        beam_size=1 if profile == "FAST" else 5,
        cpu_threads=2,
        timeout=300,
    )
    engine = FasterWhisperEngine(config)
    preload = 0
    if spec.get("warm"):
        from faster_whisper import WhisperModel

        started = time.monotonic()
        engine._model = WhisperModel(
            model["path"],
            device="cpu",
            compute_type="int8",
            cpu_threads=2,
            num_workers=1,
            local_files_only=True,
        )
        preload = time.monotonic() - started
    started = time.monotonic()
    result = engine.transcribe(path, spec.get("language", ""), "audio/wav")
    output = {
        "text": result.text,
        "detected_language": result.language,
        "parameters": config.parameters(),
        "timings": engine.last_metrics,
        "call_seconds": time.monotonic() - started,
        "preload_seconds": preload,
        "max_rss_kib": resource.getrusage(resource.RUSAGE_SELF).ru_maxrss,
        "versions": {
            n: importlib.metadata.version(n)
            for n in ["faster-whisper", "ctranslate2", "av", "onnxruntime"]
        },
    }
    print(json.dumps(output, ensure_ascii=False))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--profile", choices=["FAST", "MEDIUM"], required=True)
    parser.add_argument("--cases", default="A1,A2,A3,A4,A5,A6,A7,A8")
    parser.add_argument("--language", default="")
    parser.add_argument("--warm", action="store_true")
    parser.add_argument("--prefix", default="initial")
    parser.add_argument("--authorized", action="store_true")
    args = parser.parse_args()
    if not args.authorized:
        raise SystemExit("Explicit local qualification authorization required")
    corpus = args.root / "corpus"
    manifest = json.loads((corpus / "manifest.json").read_text())
    assert (
        manifest["reference_sha256"]
        == hashlib.sha256(
            (ROOT / "backend/tests/fixtures/whisper_03b.json").read_bytes()
        ).hexdigest()
    )
    models = json.loads((args.root / "models/manifest.json").read_text())
    model = models[0 if args.profile == "FAST" else 1]
    results = args.root / "results.jsonl"
    for id in args.cases.split(","):
        case = next(c for c in manifest["cases"] if c["id"] == id)
        entry = reserve(
            args.root,
            args.prefix + "-" + args.profile + "-" + id,
            args.profile,
            "direct",
        )
        spec = {
            "case": case,
            "model": model,
            "profile": args.profile,
            "corpus": str(corpus),
            "language": args.language,
            "warm": args.warm,
        }
        spec_file = args.root / "current-case.json"
        spec_file.write_text(json.dumps(spec))
        env = {
            **os.environ,
            "HF_HUB_OFFLINE": "1",
            "TRANSFORMERS_OFFLINE": "1",
            "OPENBLAS_NUM_THREADS": "1",
            "OMP_NUM_THREADS": "2",
            "OMP_WAIT_POLICY": "PASSIVE",
        }
        started = time.monotonic()
        process = subprocess.Popen(
            [sys.executable, __file__, "--child", str(spec_file)],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            env=env,
            start_new_session=True,
        )
        error = ""
        while process.poll() is None:
            if time.monotonic() - started > 300:
                error = "TIMEOUT"
                break
            try:
                status = (Path("/proc") / str(process.pid) / "status").read_text()
                rss = int(
                    next(
                        line
                        for line in status.splitlines()
                        if line.startswith("VmRSS:")
                    ).split()[1]
                )
                if rss > 3600 * 1024:
                    error = "RAM_LIMIT"
                    break
            except (OSError, StopIteration):
                pass
            time.sleep(0.2)
        if error:
            os.killpg(process.pid, signal.SIGKILL)
        out, err = process.communicate(timeout=10)
        row = {
            **entry,
            "case": id,
            "audio_sha256": case["sha256"],
            "reference": case["reference"],
            "duration_seconds": case["duration_seconds"],
            "process_seconds": time.monotonic() - started,
        }
        try:
            if process.returncode:
                raise ValueError("child failed")
            row.update(json.loads(out))
            row.update(scores(case["reference"], row["text"]))
            row["rtf"] = row["call_seconds"] / case["duration_seconds"]
            row["status"] = "OK"
        except (ValueError, KeyError):
            row.update(status="ERROR", error=error or "ENGINE_OR_LOAD_ERROR")
            # Test-only diagnostics: no private recordings, headers or payloads.
            (args.root / f"attempt-{entry['attempt']}-stderr.txt").write_bytes(
                err[-4000:]
            )
        with results.open("a", encoding="utf8") as f:
            f.write(json.dumps(row, ensure_ascii=False) + "\n")
            f.flush()
            os.fsync(f.fileno())
        print(json.dumps(row, ensure_ascii=False), flush=True)
        if row["status"] == "ERROR":
            raise SystemExit(
                "Campaign stopped after error; no further attempt reserved"
            )


if __name__ == "__main__":
    if len(sys.argv) == 3 and sys.argv[1] == "--child":
        child(json.loads(Path(sys.argv[2]).read_text()))
    else:
        main()
