"""Synthetic-only, opt-in qualification primitives. No live calls at import time."""

import fcntl
import hashlib
import json
import os
import time
from datetime import UTC, datetime
from pathlib import Path
from uuid import uuid4

from app.ai.models import AnalysisRequest, Consent, Extraction, ResultReview, strict_json
from app.ai.provider import Completion, ProviderError
from app.ai.storage import AIStore
from app.cards.models import ProposalRequest, parse_batch
from app.cards.prompt import SYSTEM_PROMPT
from app.cards.storage import CardStore
from app.cards.worker import CardWorker
from app.storage import Store

HASHES = {
    "manifest": "1d6a12d3d7a077760d025212f7c13dc375436f07dc248e1ff2703ab2f39afc58",
    "system_prompt": "9c9420cdd1617e5c2b5a87730035166897f11819a73ea2127d083457698c9311",
    "schema": "637b772cb4837128f7bafedcb1186e159d4f389f40b668183106cc9c50fdab5f",
}


def utc():
    return datetime.now(UTC).isoformat()


def protocol(path):
    from app.cards.models import CardBatch

    values = {
        "manifest": path.read_bytes(),
        "system_prompt": SYSTEM_PROMPT.encode(),
        "schema": json.dumps(
            CardBatch.model_json_schema(), ensure_ascii=False, sort_keys=True, separators=(",", ":")
        ).encode(),
    }
    if {k: hashlib.sha256(v).hexdigest() for k, v in values.items()} != HASHES:
        raise ValueError("Frozen protocol mismatch")
    return strict_json(values["manifest"])


class BudgetJournal:
    """One locked append-only ledger: reservations, never successes, consume budget."""

    def __init__(self, path: Path, cases):
        self.cases = cases
        self.file = path.open("a+", encoding="utf-8")
        os.chmod(path, 0o600)
        fcntl.flock(self.file, fcntl.LOCK_EX | fcntl.LOCK_NB)
        self.file.seek(0)
        self.events = [strict_json(line) for line in self.file if line.strip()]
        reservations = [x for x in self.events if x["event"] == "RESERVED"]
        if (
            len(reservations) > 10
            or [x["case"] for x in reservations] != cases[: len(reservations)]
        ):
            raise ValueError("Inconsistent budget journal; no recovery by replay")
        self.used = len(reservations)

    def append(self, event):
        self.file.write(json.dumps({"at": utc(), **event}, ensure_ascii=False) + "\n")
        self.file.flush()
        os.fsync(self.file.fileno())
        self.events.append(event)

    def reserve(self, case):
        if self.used >= 10:
            raise ValueError("BUDGET_10_EXHAUSTED")
        if case != self.cases[self.used]:
            raise ValueError("SCENARIO_REPLAY_OR_WRONG_ORDER")
        self.used += 1
        record = {"event": "RESERVED", "case": case, "attempt": self.used, "id": str(uuid4())}
        self.append(record)  # Durable before any possible network emission.
        return record

    def close(self):
        self.file.close()


def stale_pipeline(path, settings, case, adapter):
    """Real CardWorker, synthetic extraction, mutation after HTTP send/before delivery."""
    store = Store(path)
    capture_id = str(uuid4())
    with store.connect() as db:
        db.execute(
            "INSERT INTO captures VALUES(?,?,?,?,?,?,1)",
            (capture_id, case["source"], case["source"], case["language"], utc(), utc()),
        )
    ai = AIStore(store, settings)
    ai.configure(
        Consent(provider_fingerprint=settings.fingerprint, enabled=True, remote_consent=True)
    )
    ai.enqueue(
        capture_id,
        AnalysisRequest(source_revision=1, provider_fingerprint=settings.fingerprint, consent=True),
    )
    claimed = ai.claim()
    ai.finish(
        claimed,
        Completion("", 0, 0),
        Extraction.model_validate(
            {
                "knowledge": [
                    {
                        "statement": case["source"],
                        "evidence": case["source"],
                        "theme": "synthetic",
                        "confidence": 1.0,
                    }
                ],
                "explore_topics": [],
                "personal_reflections": [],
            }
        ),
    )
    result = ai.status(capture_id)["results"][0]
    ai.review(result["id"], ResultReview(revision=1, action="verify"))
    cards = CardStore(store, settings, True, register=True)
    request_id = str(uuid4())
    cards.enqueue(
        result["id"],
        ProposalRequest(
            request_id=request_id,
            result_revision=2,
            source_revision=1,
            provider_fingerprint=settings.fingerprint,
            consent=True,
            remote_consent=True,
        ),
    )
    observed = {}

    def mutate():
        ai.review(
            result["id"],
            ResultReview(
                revision=2,
                action="correct",
                content="Correction synthétique pendant la génération.",
            ),
        )
        observed["invalidated_at"] = time.monotonic()

    class During:
        def complete(self, source, language, *, prompt_messages):
            try:
                completion = adapter.complete(
                    source, language, prompt_messages=prompt_messages, on_request_sent=mutate
                )
            except ProviderError as error:
                observed["error"] = error.code
                observed["diagnostics"] = error.diagnostics
                raise
            observed["completion"] = completion
            return completion

    assert CardWorker(cards, During()).run_once()
    status = cards.status(request_id)
    with store.connect() as db:
        observed["published"] = db.execute("SELECT count(*) FROM card_proposals").fetchone()[0]
        observed["attempts"] = db.execute("SELECT attempts FROM card_requests").fetchone()[0]
    observed["state"] = status["state"]
    observed["fence_pass"] = (
        status["state"] == "STALE" and observed["published"] == 0 and observed["attempts"] == 1
    )
    return observed


def automatic(case, content):
    batch = parse_batch(content, case["source"], 0)
    expected = case["expected"]
    return batch, {
        "json_schema_citation": True,
        "count": len(batch.cards),
        "expected_count": expected.get("min_cards", 0)
        <= len(batch.cards)
        <= expected.get("max_cards", 5),
        "grounded": batch.grounded(case["source"], 0),
    }
