from datetime import datetime
from typing import Annotated
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, StringConstraints, field_validator

SQLITE_MAX_REVISION = 2**63 - 1

NoteText = Annotated[str, StringConstraints(min_length=1, max_length=20000)]
Language = Annotated[str, StringConstraints(pattern=r"^[a-z]{2,3}(-[A-Z]{2})?$")]


class CaptureCreate(BaseModel):
    model_config = ConfigDict(extra="forbid")
    id: UUID
    original_text: NoteText
    language: Language = "fr"
    captured_at: datetime | None = None

    @field_validator("captured_at")
    @classmethod
    def capture_time(cls, value):
        if value is not None and value.tzinfo is None:
            raise ValueError("Capture time must include a timezone")
        return value

    @field_validator("original_text")
    @classmethod
    def meaningful_text(cls, value: str) -> str:
        if not value.strip():
            raise ValueError("Text must not be blank")
        return value  # Preserve the original, including whitespace.


class CapturePatch(BaseModel):
    model_config = ConfigDict(extra="forbid")
    text: NoteText
    revision: int = Field(ge=1, le=SQLITE_MAX_REVISION)

    @field_validator("text")
    @classmethod
    def meaningful_text(cls, value: str) -> str:
        return CaptureCreate.meaningful_text(value)


class Capture(BaseModel):
    id: UUID
    original_text: str
    text: str
    language: str
    created_at: datetime
    updated_at: datetime
    revision: int
    processing_status: str = "saved"


class TombstoneCreate(BaseModel):
    model_config = ConfigDict(extra="forbid")
    id: UUID
    revision: int = Field(ge=1, le=SQLITE_MAX_REVISION, strict=True)
    protocol_version: int = Field(default=1, ge=1, le=1, strict=True)


class Tombstone(BaseModel):
    id: UUID
    revision: int
    deleted: bool = True
    protocol_version: int = 1
