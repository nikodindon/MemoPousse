"""Scoring and budget guards need no Whisper dependency, weights or audio service."""

import importlib.util
from pathlib import Path

import pytest

path = Path(__file__).resolve().parents[2] / "scripts/whisper_benchmark.py"
spec = importlib.util.spec_from_file_location("whisper_bench", path)
bench = importlib.util.module_from_spec(spec)
spec.loader.exec_module(bench)


def test_normalization_preserves_negation_accents_and_numeric_difference():
    assert bench.normalize("CŒURS, quarante-sept !") == "coeurs quarante sept"
    assert (
        bench.scores(
            "Les chauves-souris ne sont pas aveugles.", "Les chauves souris sont aveugles."
        )["wer"]
        > 0
    )
    assert (
        bench.scores("Quarante-sept", "47")["wer"] > 0
    )  # Numeric equivalence reviewed separately.
    assert bench.scores("préfectures", "prefectures")["wer"] > 0


def test_japanese_characters_and_silence_additions():
    assert bench.scores("今日は学びました。", "今日は学びました")["cer"] == 0
    assert bench.scores("", "hallucination")["empty_reference_additions"] > 0
    assert bench.scores("", "")["cer"] == 0


def test_budget_never_replays_or_resets_failed_attempts(tmp_path):
    bench.reserve(tmp_path, "first", "FAST", "direct")
    with pytest.raises(RuntimeError, match="already reserved"):
        bench.reserve(tmp_path, "first", "FAST", "direct")
    for i in range(23):
        bench.reserve(tmp_path, str(i), "FAST", "direct")
    with pytest.raises(RuntimeError, match="exhausted"):
        bench.reserve(tmp_path, "extra", "MEDIUM", "direct")
    assert len((tmp_path / "attempts.jsonl").read_text().splitlines()) == 24
