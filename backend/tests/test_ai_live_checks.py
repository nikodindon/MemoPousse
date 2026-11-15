"""Deterministic checks of the stricter synthetic qualification assertions."""

from types import SimpleNamespace

import pytest
from test_ai_live import quality_errors, record_report


def result(k=(), t=(), p=()):
    return SimpleNamespace(knowledge=k, explore_topics=t, personal_reflections=p)


def test_live_checks_reject_duplicates_and_invented_categories():
    fact = SimpleNamespace(statement="Le Japon compte 47 préfectures.")
    assert not quality_errors(result(k=[fact]), "fact")
    assert quality_errors(result(k=[fact, fact]), "multilingual")
    assert quality_errors(result(k=[fact], p=[SimpleNamespace(reflection="Fascinant")]), "fact")
    assert quality_errors(result(k=[fact]), "uncertain")
    assert quality_errors(result(k=[fact]), "injection")
    assert not quality_errors(result(), "injection")


def test_live_checks_preserve_intent_uncertainty_and_source_language():
    assert not quality_errors(
        result(t=[SimpleNamespace(topic="La restauration de Meiji")]), "topic"
    )
    assert not quality_errors(
        result(p=[SimpleNamespace(reflection="Je préfère étudier le matin.")]), "personal"
    )
    assert quality_errors(
        result(p=[SimpleNamespace(reflection="The author prefers mornings.")]), "personal"
    )
    assert not quality_errors(
        result(p=[SimpleNamespace(reflection="Je ne sais pas si cette affirmation est vraie.")]),
        "uncertain",
    )
    assert quality_errors(
        result(p=[SimpleNamespace(reflection="Cette affirmation est vraie.")]), "uncertain"
    )


def test_live_report_budget_is_shared_across_invocations_and_private(tmp_path, monkeypatch):
    path = tmp_path / "report.jsonl"
    monkeypatch.setenv("MEMOPOUSSE_TEST_LLM_REPORT", str(path))
    for _ in range(18):
        record_report({"event": "start", "case": "synthetic"})
    with pytest.raises(pytest.fail.Exception, match="18"):
        record_report({"event": "start", "case": "synthetic"})
    assert path.stat().st_mode & 0o777 == 0o600
    assert len(path.read_text().splitlines()) == 18
