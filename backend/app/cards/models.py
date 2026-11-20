"""Versioned, strictly grounded model boundary for card proposals."""

import hashlib
import json
import re
import unicodedata
from typing import Annotated, Literal
from uuid import UUID

from pydantic import Field, StringConstraints, field_validator

from app.ai.models import Strict, strict_json
from app.models import SQLITE_MAX_REVISION


def digest(text: str) -> str:
    return hashlib.sha256(text.encode()).hexdigest()


def valid_text(value: str, limit: int) -> str:
    if not value.strip() or len(value.encode("utf-16-le")) // 2 > limit:
        raise ValueError("Invalid text")
    return value


class CardDraft(Strict):
    question: Annotated[str, StringConstraints(min_length=1, max_length=2000)]
    answer: Annotated[str, StringConstraints(min_length=1, max_length=2000)]
    evidence: Annotated[str, StringConstraints(min_length=1, max_length=2000)]

    @field_validator("question", "answer", "evidence")
    @classmethod
    def text(cls, value):
        return valid_text(value, 2000)


class CardBatch(Strict):
    schema_version: Literal[1]
    cards: list[CardDraft] = Field(max_length=5)

    @field_validator("schema_version", mode="before")
    @classmethod
    def version(cls, value):
        if type(value) is not int or value != 1:
            raise ValueError("Unsupported schema")
        return value

    def grounded(self, evidence: str, start: int):
        seen = set()
        result = []
        for card in self.cards:
            offset = evidence.find(card.evidence)
            normalized = re.sub(
                r"[\W_]+", " ", unicodedata.normalize("NFKC", card.question).casefold()
            ).strip()
            if offset < 0 or normalized in seen:
                raise ValueError("Ungrounded or duplicate proposal")
            seen.add(normalized)
            result.append(
                {
                    **card.model_dump(),
                    "source_start": start + offset,
                    "source_end": start + offset + len(card.evidence),
                }
            )
        return result


def parse_batch(content: str, evidence: str, start: int):
    value = CardBatch.model_validate(strict_json(content))
    value.grounded(evidence, start)
    return value


class ProposalRequest(Strict):
    request_id: str = Field(pattern=r"^[a-f0-9-]{36}$")
    result_revision: int = Field(ge=1, le=SQLITE_MAX_REVISION)
    source_revision: int = Field(ge=1, le=SQLITE_MAX_REVISION)
    provider_fingerprint: str = Field(pattern=r"^[a-f0-9]{64}$")
    consent: Literal[True]
    remote_consent: bool = False
    new_generation: bool = False

    @field_validator("request_id")
    @classmethod
    def identifier(cls, value):
        if str(UUID(value)) != value:
            raise ValueError("Invalid UUID")
        return value

    @field_validator("consent", mode="before")
    @classmethod
    def explicit(cls, value):
        if value is not True:
            raise ValueError("Explicit consent required")
        return value


def knowledge_hash(row):
    return digest(
        json.dumps(
            [
                row["id"],
                row["revision"],
                row["content"],
                row["evidence"],
                row["source_start"],
                row["source_end"],
            ],
            ensure_ascii=False,
            separators=(",", ":"),
        )
    )
