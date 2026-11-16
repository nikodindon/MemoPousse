"""Campaign safety tested without calling Qwen, including explicit approval and crash accounting."""

import json

import pytest
import test_qwen_final_live as live
from qwen_final_campaign import HISTORICAL, NOVEL, SCENARIOS, Journal, check_prompt
from test_ai_live import CASES

from app.ai.provider import Completion, ProviderError


def test_frozen_corpus_is_twelve_independent_fixed_cases():
    assert len(SCENARIOS) == len({r["id"] for r in SCENARIOS}) == 12
    assert [(r["source"], r["historical"]) for r in HISTORICAL] == CASES
    assert len(NOVEL) == 6 and len({r["source"] for r in SCENARIOS}) == 12
    assert all(r["rubric"] and len(r["counts"]) == 3 for r in NOVEL)
    check_prompt()


def test_old_live_authorization_does_not_approve_new_budget(monkeypatch):
    monkeypatch.delenv("MEMOPOUSSE_TEST_QWEN_02C_CONFIRMED", raising=False)
    monkeypatch.setenv("MEMOPOUSSE_TEST_LLM_AUTHORIZED", "true")
    with pytest.raises(pytest.skip.Exception, match="separate explicit"):
        live.approved_settings()


def test_prompt_change_blocks_campaign(monkeypatch):
    monkeypatch.setattr("qwen_final_campaign.SYSTEM_PROMPT", "changed")
    with pytest.raises(ValueError, match="FROZEN_PROMPT"):
        check_prompt()


def test_failure_consumes_budget_replay_and_concurrent_call_are_blocked(tmp_path):
    path = tmp_path / "02c.jsonl"
    a, b = Journal(path), Journal(path)
    a.reserve(SCENARIOS[0]["id"])
    with pytest.raises(ValueError, match="ACTIVE_OR_INTERRUPTED"):
        b.reserve(SCENARIOS[1]["id"])
    a.finish(SCENARIOS[0]["id"], automatic_status="FAIL")
    with pytest.raises(ValueError, match="REPLAY_OR_OUT_OF_ORDER"):
        b.reserve(SCENARIOS[0]["id"])
    for case in SCENARIOS[1:]:
        b.reserve(case["id"])
        b.finish(case["id"], automatic_status="FAIL")
    with pytest.raises(ValueError, match="BUDGET_12_EXHAUSTED"):
        a.reserve(SCENARIOS[0]["id"])
    records = [json.loads(line) for line in path.read_text().splitlines()]
    assert sum(r["event"] == "start" for r in records) == 12
    assert path.stat().st_mode & 0o777 == 0o600


def test_old_journal_or_changed_manifest_cannot_reset_budget(tmp_path):
    path = tmp_path / "old.jsonl"
    old = '{"event":"start","case":"02b"}\n'
    path.write_text(old)
    with pytest.raises(ValueError, match="OTHER_CAMPAIGN"):
        Journal(path).reserve(SCENARIOS[0]["id"])
    assert path.read_text() == old


@pytest.mark.parametrize(
    "error,expected_stage",
    [
        ("TIMEOUT", "transport"),
        ("TRUNCATED", "generation_or_format"),
        ("MODEL_OR_REQUEST", "api"),
        ("BAD_JSON", "json"),
        ("SCHEMA", "schema"),
        ("EVIDENCE", "schema_or_evidence"),
        ("NONE", "classification_screening"),
    ],
)
def test_runner_records_one_attempt_and_review_stays_pending(
    tmp_path, monkeypatch, error, expected_stage
):
    path = tmp_path / "02c.jsonl"
    monkeypatch.setenv("MEMOPOUSSE_TEST_QWEN_02C_CONFIRMED", "true")
    monkeypatch.setenv("MEMOPOUSSE_TEST_QWEN_02C_JOURNAL", str(path))
    source = SCENARIOS[0]["source"]
    body = {
        "knowledge": [
            {"statement": source, "theme": "géographie", "evidence": source, "confidence": 0.8}
        ],
        "explore_topics": [],
        "personal_reflections": [],
    }
    if error == "EVIDENCE":
        body["knowledge"][0]["evidence"] = "Citation inventée"
    if error == "SCHEMA":
        body["unexpected"] = True
    content = "not JSON" if error == "BAD_JSON" else json.dumps(body, ensure_ascii=False)
    calls = []

    class Stub:
        def __init__(self, settings):
            assert settings.kind == "self_hosted" and settings.temperature == 0
            assert not settings.api_key and settings.max_attempts == 1

        def complete(self, *args, **kwargs):
            calls.append((args, kwargs))
            if error in {"TIMEOUT", "TRUNCATED", "MODEL_OR_REQUEST"}:
                raise ProviderError(error)
            return Completion(content, 100, 50)

    monkeypatch.setattr(live, "OpenAIAdapter", Stub)
    if error == "NONE":
        live.test_qwen_final_campaign(SCENARIOS[0])
    else:
        with pytest.raises(pytest.fail.Exception):
            live.test_qwen_final_campaign(SCENARIOS[0])
    records = [json.loads(line) for line in path.read_text().splitlines()]
    assert len(calls) == 1 and records[-1]["stage"] == expected_stage
    assert records[-1]["manual_review"] == "PENDING"
    assert sum(r["event"] == "start" for r in records) == 1
