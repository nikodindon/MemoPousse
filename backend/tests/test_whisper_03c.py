"""03C authorization and attempt accounting: no installed Whisper or inference."""

import importlib.util
import json
from pathlib import Path

import pytest

spec = importlib.util.spec_from_file_location(
    "qualification_03c", Path(__file__).resolve().parents[2] / "scripts/whisper-03c.py"
)
campaign = importlib.util.module_from_spec(spec)
spec.loader.exec_module(campaign)


def case(id="H1-FAST", group="human"):
    return dict(
        id=id,
        group=group,
        sha256="a" * 64,
        reference="Synthetic reference",
        language="fr",
        profile="FAST",
    )


def test_no_call_before_new_explicit_budget(tmp_path, monkeypatch):
    monkeypatch.delenv("MEMOPOUSSE_TEST_WHISPER_03C_CONFIRMED", raising=False)
    with pytest.raises(RuntimeError, match="not been explicitly confirmed"):
        campaign.reserve(tmp_path, case())
    assert not (tmp_path / "attempts.jsonl").exists()


def test_twenty_attempts_failed_included_never_replayed(tmp_path, monkeypatch):
    monkeypatch.setenv("MEMOPOUSSE_TEST_WHISPER_03C_CONFIRMED", "true")
    (tmp_path / "approval.json").write_text(json.dumps({"campaign": "03C", "budget": 20}))
    campaign.reserve(tmp_path, case())
    with pytest.raises(RuntimeError, match="already attempted"):
        campaign.reserve(tmp_path, case())
    with pytest.raises(RuntimeError, match="justification"):
        campaign.reserve(tmp_path, case("R1", "reserve"))
    for i in range(19):
        campaign.reserve(tmp_path, case(str(i)))
    with pytest.raises(RuntimeError, match="Budget exhausted"):
        campaign.reserve(tmp_path, case("extra"))
    assert len((tmp_path / "attempts.jsonl").read_text().splitlines()) == 20
