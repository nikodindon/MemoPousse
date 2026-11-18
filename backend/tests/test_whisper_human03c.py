"""The eight-call French scope is checked without a model or real audio."""

import importlib.util
import json
from pathlib import Path

import pytest

spec = importlib.util.spec_from_file_location(
    "human03c", Path(__file__).resolve().parents[2] / "scripts/whisper-human03c.py"
)
runner = importlib.util.module_from_spec(spec)
spec.loader.exec_module(runner)


@pytest.fixture
def campaign(tmp_path):
    protocol_path = runner.ROOT / "backend/tests/fixtures/whisper_03c_french_v2.json"
    protocol = json.loads(protocol_path.read_text())
    root = tmp_path / "human"
    parent = tmp_path / "parent"
    root.mkdir()
    parent.mkdir()
    clips = {}
    for id in ("H1", "H2", "H3", "H4"):
        source = root / (id + ".m4a")
        source.write_bytes(b"synthetic bytes")
        clips[id] = dict(
            owner_auditory_approval=True,
            reference_confirmed=True,
            consent_evidence="synthetic test consent",
            local_file=str(source),
            sha256=runner.digest(source),
            reference="synthetic reference",
            duration_seconds=5,
        )
    corpus = dict(protocol_sha256=runner.digest(protocol_path), clips=clips)
    (root / "corpus.json").write_text(json.dumps(corpus))
    approval = dict(
        campaign="03C-FR-v2",
        maximum_attempts=8,
        parent_maximum=20,
        protocol_sha256=runner.digest(protocol_path),
        corpus_sha256=runner.digest(root / "corpus.json"),
        case_ids=protocol["order"],
    )
    (root / "corpus-approval.json").write_text(json.dumps(approval))
    (parent / "attempts.jsonl").write_text("")
    (parent / "models.json").write_text(
        json.dumps([dict(id="small", revision="test"), dict(id="medium", revision="test")])
    )
    (parent / "plan.json").write_text(json.dumps(dict(model_manifest=str(parent / "models.json"))))
    return root, parent, protocol


def test_valid_scope_but_no_replay_or_out_of_order(campaign):
    root, parent, protocol = campaign
    case, _, _ = runner.validate(root, parent, "FR2-H1-FAST")
    assert case["language"] == "fr" and case["group"] == "human"
    with pytest.raises(RuntimeError, match="order"):
        runner.validate(root, parent, "FR2-H2-FAST")
    (parent / "attempts.jsonl").write_text(
        "\n".join(json.dumps(dict(case=id)) for id in protocol["order"])
    )
    with pytest.raises(RuntimeError, match="spent"):
        runner.validate(root, parent, "FR2-H1-FAST")


def test_changed_source_or_scope_cannot_spend_budget(campaign):
    root, parent, _ = campaign
    source = root / "H3.m4a"
    source.write_bytes(b"changed")
    with pytest.raises(RuntimeError, match="source changed"):
        runner.validate(root, parent, "FR2-H1-FAST")
    assert (parent / "attempts.jsonl").read_text() == ""
    approval = json.loads((root / "corpus-approval.json").read_text())
    approval["corpus_sha256"] = "wrong"
    (root / "corpus-approval.json").write_text(json.dumps(approval))
    with pytest.raises(RuntimeError, match="authorization mismatch"):
        runner.validate(root, parent, "FR2-H1-FAST")
