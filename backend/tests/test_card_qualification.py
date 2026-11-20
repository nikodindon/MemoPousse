"""Qualification infrastructure only: deterministic, no model/proxy dependency."""

import json
from dataclasses import replace
from pathlib import Path

import pytest
import test_ai_provider

from app.ai.config import AISettings
from app.ai.provider import Completion, OpenAIAdapter, ProviderError, _request
from app.qualification.cards import BudgetJournal, automatic, protocol, stale_pipeline


@pytest.fixture
def wire_provider():
    yield from test_ai_provider.provider.__wrapped__()


def test_transport_single_attempt_is_explicit_and_reports_only_bounded_metadata(wire_provider):
    server, settings = wire_provider
    server.headers = {"x-litellm-response-cost": "0", "x-litellm-attempted-retries": "0"}
    server.body = json.dumps(
        {
            "model": "synthetic-upstream",
            "provider": "synthetic-provider",
            "id": "synthetic-id",
            "choices": [{"finish_reason": "stop", "message": {"content": "{}"}}],
            "usage": {"prompt_tokens": 12, "completion_tokens": 5, "total_tokens": 17},
        }
    ).encode()
    events = []
    result = OpenAIAdapter(
        replace(settings, api_key="synthetic-key"), single_attempt=True
    ).complete("data", "fr", on_request_sent=lambda: events.append("sent"))
    assert server.calls == 1 and events == ["sent"]
    assert server.retry_header == "0" and float(server.timeout_header) == settings.timeout
    assert result.diagnostics["model"] == "synthetic-upstream"
    assert (
        result.diagnostics["http_status"] == 200 and result.diagnostics["finish_reason"] == "stop"
    )
    assert result.diagnostics["total_tokens"] == 17
    assert "synthetic-key" not in json.dumps(result.diagnostics)
    assert "content" not in result.diagnostics
    _request(settings, "x", "fr", False)
    assert server.retry_header is None and server.timeout_header is None


@pytest.mark.parametrize(
    "status,reason", [(429, "RATE_LIMIT"), (401, "PROVIDER_AUTH"), (500, "UNAVAILABLE")]
)
def test_error_metadata_survives_supervisor_without_payload_or_retry(wire_provider, status, reason):
    server, settings = wire_provider
    server.code = status
    server.body = b"private synthetic response must not escape"
    with pytest.raises(ProviderError) as error:
        OpenAIAdapter(settings, single_attempt=True).complete("x", "fr")
    assert server.calls == 1 and error.value.code == reason
    assert error.value.diagnostics["http_status"] == status
    assert "private" not in str(error.value.diagnostics)
    assert str(error.value) == reason


def test_truncation_retains_known_finish_and_tokens_but_never_becomes_success(wire_provider):
    server, settings = wire_provider
    server.body = json.dumps(
        {
            "model": "synthetic",
            "choices": [
                {
                    "finish_reason": "length",
                    "message": {"content": None, "reasoning_content": "not an answer"},
                }
            ],
            "usage": {"prompt_tokens": 1, "completion_tokens": 4096},
        }
    ).encode()
    with pytest.raises(ProviderError, match="TRUNCATED") as error:
        OpenAIAdapter(settings, single_attempt=True).complete("x", "fr")
    assert error.value.diagnostics["finish_reason"] == "length"
    assert error.value.diagnostics["completion_tokens"] == 4096 and server.calls == 1


def test_durable_reservations_survive_interruption_refuse_replay_and_eleventh(tmp_path):
    cases = [chr(65 + i) for i in range(10)]
    p = tmp_path / "journal.jsonl"
    journal = BudgetJournal(p, cases)
    journal.reserve("A")
    journal.close()  # No RESULT: still consumed.
    journal = BudgetJournal(p, cases)
    assert journal.used == 1
    with pytest.raises(ValueError, match="REPLAY"):
        journal.reserve("A")
    for case in cases[1:]:
        journal.reserve(case)
    with pytest.raises(ValueError, match="BUDGET_10"):
        journal.reserve("K")
    journal.close()
    journal = BudgetJournal(p, cases)
    assert journal.used == 10
    journal.close()
    assert len(p.read_text().splitlines()) == 10


def test_journal_cannot_run_concurrently(tmp_path):
    p = tmp_path / "journal.jsonl"
    first = BudgetJournal(p, list("ABCDEFGHIJ"))
    try:
        with pytest.raises(BlockingIOError):
            BudgetJournal(p, list("ABCDEFGHIJ"))
    finally:
        first.close()


def test_frozen_protocol_and_j_stale_publication_use_real_store_without_network(tmp_path):
    manifest = protocol(Path(__file__).parent / "fixtures/card_qualification_v1.json")
    case = manifest["cases"][-1]

    class Fake:
        calls = 0

        def complete(self, source, language, *, prompt_messages, on_request_sent):
            self.calls += 1
            assert (
                source == ""
                and json.loads(prompt_messages[1]["content"])["source_evidence"] == case["source"]
            )
            on_request_sent()
            return Completion(
                json.dumps(
                    {
                        "schema_version": 1,
                        "cards": [
                            {
                                "question": "Combien de cœurs possède un poulpe ?",
                                "answer": "Trois.",
                                "evidence": case["source"],
                            }
                        ],
                    }
                ),
                3,
                4,
            )

    fake = Fake()
    result = stale_pipeline(
        tmp_path / "synthetic.db",
        AISettings(
            enabled=True,
            kind="self_hosted",
            url="http://127.0.0.1:1/v1",
            model="synthetic",
            max_attempts=1,
        ),
        case,
        fake,
    )
    assert (
        result["fence_pass"]
        and result["state"] == "STALE"
        and result["published"] == 0
        and fake.calls == 1
    )
    batch, checks = automatic(manifest["cases"][0], result["completion"].content)
    assert len(batch.cards) == 1 and checks["expected_count"]
