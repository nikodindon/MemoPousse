"""Strict model boundary. Provider-generated IDs, revisions or verification are forbidden."""

import json
from typing import Annotated, Literal

from pydantic import (
    BaseModel,
    ConfigDict,
    Field,
    StringConstraints,
    field_validator,
    model_validator,
)

from app.models import SQLITE_MAX_REVISION

Text = Annotated[str, StringConstraints(min_length=1, max_length=3000, strip_whitespace=False)]
Quote = Annotated[str, StringConstraints(min_length=1, max_length=2000)]


class Strict(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, allow_inf_nan=False)


class Draft(Strict):
    evidence: Quote
    confidence: float = Field(ge=0, le=1)


class KnowledgeDraft(Draft):
    statement: Text
    theme: Annotated[str, StringConstraints(min_length=1, max_length=100)]


class TopicDraft(Draft):
    topic: Text
    context: Annotated[str, StringConstraints(max_length=1000)]


class ReflectionDraft(Draft):
    reflection: Text


class Extraction(Strict):
    knowledge: list[KnowledgeDraft] = Field(max_length=20)
    explore_topics: list[TopicDraft] = Field(max_length=20)
    personal_reflections: list[ReflectionDraft] = Field(max_length=20)

    @model_validator(mode="after")
    def bounded(self):
        if sum(len(items) for _, items in self) > 30:
            raise ValueError("Too many extracted objects")
        for _, items in self:
            for item in items:
                for value in item.model_dump().values():
                    if isinstance(value, str) and value and not value.strip():
                        raise ValueError("Blank extracted field")
        return self

    def grounded_items(self, source: str):
        items = []
        for kind, entries, key in (
            ("knowledge", self.knowledge, "statement"),
            ("explore_topic", self.explore_topics, "topic"),
            ("personal_reflection", self.personal_reflections, "reflection"),
        ):
            for entry in entries:
                start = source.find(entry.evidence)
                if start < 0:
                    raise ValueError("Evidence must be an exact source substring")
                items.append(
                    {
                        "kind": kind,
                        "content": getattr(entry, key),
                        "theme": getattr(entry, "theme", ""),
                        "context": getattr(entry, "context", ""),
                        "evidence": entry.evidence,
                        "source_start": start,
                        "source_end": start + len(entry.evidence),
                        "confidence": entry.confidence,
                    }
                )
        return items


class Consent(Strict):
    provider_fingerprint: str = Field(pattern=r"^[a-f0-9]{64}$")
    enabled: bool
    remote_consent: bool = False
    automatic_new: bool = False


class AnalysisRequest(Strict):
    source_revision: int = Field(ge=1, le=SQLITE_MAX_REVISION)
    provider_fingerprint: str = Field(pattern=r"^[a-f0-9]{64}$")
    consent: Literal[True]
    confirm_provider_change: bool = False

    @field_validator("consent", mode="before")
    @classmethod
    def explicit_consent(cls, value):
        if value is not True:
            raise ValueError("Explicit consent must be true")
        return value


class ResultReview(Strict):
    revision: int = Field(ge=1, le=SQLITE_MAX_REVISION)
    action: Literal["correct", "reject", "verify"]
    content: Text | None = None

    @model_validator(mode="after")
    def correction(self):
        if (self.action == "correct") != (self.content is not None):
            raise ValueError("Content is required only for a correction")
        if self.content is not None and not self.content.strip():
            raise ValueError("Blank correction")
        return self


def strict_json(content):
    def unique(pairs):
        value = {}
        for key, item in pairs:
            if key in value:
                raise ValueError("Duplicate JSON key")
            value[key] = item
        return value

    def constant(_):
        raise ValueError("Invalid JSON constant")

    return json.loads(content, object_pairs_hook=unique, parse_constant=constant)


def parse_extraction(content: str, source: str) -> Extraction:
    result = Extraction.model_validate(strict_json(content))
    result.grounded_items(source)
    return result
