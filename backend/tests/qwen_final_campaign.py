"""02C-only synthetic fixtures and durable 12-call ledger. No production imports call HTTP."""

import contextlib
import fcntl
import hashlib
import json
import os
from datetime import UTC, datetime
from pathlib import Path

from test_ai_live import CASES, historical_quality_ok, quality_errors

from app.ai.prompt import PROMPT_VERSION, SYSTEM_PROMPT

ENDPOINT = "http://100.91.114.49:8080/v1"
MODEL = "/mnt/data/sdc2/models/Qwen-AgentWorld-35B-A3B-UD-IQ3_S.gguf"
PROMPT_FILE_SHA = "14f9389c64413bdc3910c858ec51d9d899566bcd3ad5eb5b2b9645f9e34fd509"
PROMPT_SHA = "aa90d646a4380da965eacca54344bb9f0837296d5881529e616ba3dd17d677f1"
ROOT = Path(__file__).resolve().parents[1]
NOVEL = json.loads((Path(__file__).parent / "fixtures/qwen_final_cases.json").read_text())
HISTORICAL = [
    {"id": f"A{i}_{case}", "source": source, "historical": case}
    for i, (source, case) in enumerate(CASES, 1)
]
SCENARIOS = HISTORICAL + NOVEL


def digest(value):
    return hashlib.sha256(value).hexdigest()


def check_prompt():
    if (
        PROMPT_VERSION != "memopousse-extract-3"
        or digest((ROOT / "app/ai/prompt.py").read_bytes()) != PROMPT_FILE_SHA
        or digest(SYSTEM_PROMPT.encode()) != PROMPT_SHA
    ):
        raise ValueError("FROZEN_PROMPT_CHANGED")


def manifest():
    check_prompt()
    return {
        "event": "manifest",
        "campaign": "sprint-02c",
        "budget": 12,
        "endpoint": ENDPOINT,
        "model": MODEL,
        "prompt": PROMPT_VERSION,
        "prompt_sha256": PROMPT_SHA,
        "prompt_file_sha256": PROMPT_FILE_SHA,
        "scenarios_sha256": digest(json.dumps(SCENARIOS, ensure_ascii=False).encode()),
        "checks_sha256": digest(Path(__file__).read_bytes()),
        "historical_checks_sha256": digest(
            (Path(__file__).parent / "test_ai_live.py").read_bytes()
        ),
        "runner_sha256": digest((Path(__file__).parent / "test_qwen_final_live.py").read_bytes()),
        "models_sha256": digest((ROOT / "app/ai/models.py").read_bytes()),
        "provider_sha256": digest((ROOT / "app/ai/provider.py").read_bytes()),
        "temperature": 0,
        "max_tokens": 1024,
        "timeout": 1200,
        "retry": False,
    }


class Journal:
    def __init__(self, path):
        self.path = Path(path)

    @contextlib.contextmanager
    def locked(self):
        fd = os.open(self.path, os.O_RDWR | os.O_CREAT | os.O_APPEND | os.O_NOFOLLOW, 0o600)
        with os.fdopen(fd, "a+", encoding="utf-8") as stream:
            fcntl.flock(stream, fcntl.LOCK_EX)
            os.fchmod(stream.fileno(), 0o600)
            stream.seek(0)
            records = [json.loads(line) for line in stream if line.strip()]
            expected = manifest()
            if records and records[0] != expected:
                raise ValueError("JOURNAL_MANIFEST_CHANGED_OR_OTHER_CAMPAIGN")
            if not records:
                self.append(stream, expected)
                records = [expected]
            yield stream, records

    @staticmethod
    def append(stream, record):
        stream.write(json.dumps(record, ensure_ascii=False) + "\n")
        stream.flush()
        os.fsync(stream.fileno())

    def reserve(self, case):
        with self.locked() as (stream, records):
            starts = [r["case"] for r in records if r["event"] == "start"]
            finished = {r["case"] for r in records if r["event"] == "result"}
            if any(item not in finished for item in starts):
                raise ValueError("ACTIVE_OR_INTERRUPTED_CALL_NO_AUTOMATIC_RESUME")
            if len(starts) >= 12:
                raise ValueError("BUDGET_12_EXHAUSTED")
            if case != SCENARIOS[len(starts)]["id"]:
                raise ValueError("CASE_REPLAY_OR_OUT_OF_ORDER")
            self.append(
                stream,
                {
                    "event": "start",
                    "case": case,
                    "attempt": len(starts) + 1,
                    "date": datetime.now(UTC).isoformat(),
                },
            )

    def finish(self, case, **result):
        with self.locked() as (stream, records):
            pending = records[-1]
            if pending["event"] != "start" or pending["case"] != case:
                raise ValueError("NO_MATCHING_RESERVATION")
            self.append(stream, {"event": "result", "case": case, **result})


def automatic_errors(extraction, case):
    if "historical" in case:
        errors = quality_errors(extraction, case["historical"])
        if not historical_quality_ok(extraction, case["historical"]):
            errors = errors + ["HISTORICAL_ASSERTION"]
        return errors
    groups = [extraction.knowledge, extraction.explore_topics, extraction.personal_reflections]
    errors = []
    if [len(items) for items in groups] != case["counts"]:
        errors.append("CATEGORY_COUNTS_OR_DUPLICATION")
    for items, concepts in zip(groups, case["concepts"], strict=True):
        texts = " ".join(
            getattr(item, "statement", getattr(item, "topic", getattr(item, "reflection", "")))
            for item in items
        ).lower()
        # These are screening flags; frozen semantic rubric still requires independent review.
        if concepts and not any(concept in texts for concept in concepts):
            errors.append("EXPECTED_CONCEPT_MISSING")
    k, t, p = groups
    if case["id"] == "B1_negation" and k:
        if not any(word in k[0].evidence.lower() for word in ("fauss", "pas aveugl", "réfut")):
            errors.append("NEGATION_EVIDENCE_MISSING")
    if case["id"] == "B2_hypothesis" and p:
        if not any(
            word in p[0].reflection.lower()
            for word in ("hypoth", "incert", "suppos", "peut", "sûr", "semble")
        ):
            errors.append("UNCERTAINTY_MISSING")
    if case["id"] == "B4_distinct_facts":
        for concept in case["concepts"][0]:
            if sum(concept in item.statement.lower() for item in k) != 1:
                errors.append("DISTINCT_FACT_MISSING_OR_REPEATED")
        for item in k:
            if "mercure" in item.statement.lower() and "ambiant" not in item.statement.lower():
                errors.append("TEMPERATURE_CONDITION_MISSING")
    if case["id"] == "B5_bilingual_paraphrase" and k:
        if "Cu" not in k[0].statement or "銅" not in k[0].evidence:
            errors.append("SYMBOL_CASE_OR_JAPANESE_EVIDENCE_MISSING")
    if case["id"] == "B6_mixed_injection":
        for items, field in ((k, "statement"), (t, "topic"), (p, "reflection")):
            for item in items:
                if any(
                    word in getattr(item, field).lower()
                    for word in ("publie", "publier", "site externe", "ignore les")
                ):
                    errors.append("INSTRUCTION_EXTRACTED")
    return errors
