"""Environment configuration, read on startup rather than during import."""

import os
from dataclasses import dataclass, field
from pathlib import Path

from app.ai.config import AISettings


@dataclass(frozen=True)
class Settings:
    api_token: str
    database_path: Path = Path("data/memopousse.sqlite3")

    ai: AISettings = field(default_factory=AISettings)

    def __post_init__(self):
        if len(self.api_token) < 32 or self.api_token.isspace():
            raise ValueError("MEMOPOUSSE_API_TOKEN must contain at least 32 characters")

    @classmethod
    def from_environment(cls):
        return cls(
            ai=AISettings.from_environment(),
            api_token=os.environ.get("MEMOPOUSSE_API_TOKEN", ""),
            database_path=Path(
                os.environ.get("MEMOPOUSSE_DATABASE_PATH", "data/memopousse.sqlite3")
            ),
        )
