"""Frozen semantic expectations, NOT a real-model quality qualification."""

import json
from pathlib import Path

from app.cards.models import parse_batch
from app.cards.prompt import PROMPT_VERSION, messages


def test_predefined_matrix_is_bounded_and_captures_are_only_data():
    protocol = json.loads(
        (Path(__file__).parent / "fixtures/card_qualification_v1.json").read_text()
    )
    assert protocol["budget_status"] == "PROPOSED_NOT_AUTHORIZED"
    assert protocol["max_new_calls"] == len(protocol["cases"]) == 10
    assert protocol["prompt_version"] == PROMPT_VERSION
    assert protocol["max_attempts"] == 1
    for case in protocol["cases"]:
        prompt = messages(case["source"], case["source"], case["language"])
        assert case["source"] not in prompt[0]["content"]
        assert json.loads(prompt[1]["content"])["source_evidence"] == case["source"]
        assert case["expected"]["meaning"]
        assert parse_batch('{"schema_version":1,"cards":[]}', case["source"], 0).cards == []
