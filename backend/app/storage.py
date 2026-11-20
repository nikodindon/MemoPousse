"""Versioned SQLite per single-user deployment; migrations preserve capture sources."""

import sqlite3
from contextlib import contextmanager
from pathlib import Path

from app.ai.schema import migrate
from app.cards.schema import migrate as migrate_cards
from app.stt.schema import migrate as migrate_stt


class Store:
    schema_version = 6

    def __init__(self, path: Path):
        self.path = path
        path.parent.mkdir(parents=True, exist_ok=True)
        with self.connect() as connection:
            connection.execute("PRAGMA journal_mode=WAL")
            connection.execute("BEGIN IMMEDIATE")
            version = connection.execute("PRAGMA user_version").fetchone()[0]
            if version > self.schema_version:
                raise ValueError("Unsupported database version")
            connection.execute("""
                CREATE TABLE IF NOT EXISTS captures (
                    id TEXT PRIMARY KEY,
                    original_text TEXT NOT NULL,
                    text TEXT NOT NULL,
                    language TEXT NOT NULL,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL,
                    revision INTEGER NOT NULL DEFAULT 1
                )
            """)
            connection.execute(
                "CREATE INDEX IF NOT EXISTS captures_created ON captures(created_at DESC, id)"
            )
            # v0 is the original unversioned schema; v1 already has captures.
            connection.execute("""
                CREATE TABLE IF NOT EXISTS sync_tombstones (
                    id TEXT PRIMARY KEY,
                    revision INTEGER NOT NULL CHECK (revision >= 1),
                    deleted_at TEXT NOT NULL
                )
            """)
            migrate(connection)
            migrate_stt(connection)
            migrate_cards(connection)
            connection.execute("PRAGMA user_version=6")

    @contextmanager
    def connect(self):
        connection = sqlite3.connect(self.path, timeout=5)
        connection.execute("PRAGMA foreign_keys=ON")
        connection.row_factory = sqlite3.Row
        try:
            with connection:
                yield connection
        finally:
            connection.close()
