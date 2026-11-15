"""Worker container health: process and database only; never calls a provider."""

import os
import sqlite3
from contextlib import closing
from pathlib import Path
from urllib.parse import quote


def main():
    try:
        os.kill(1, 0)
        path = os.environ.get("MEMOPOUSSE_DATABASE_PATH", "/data/memopousse.sqlite3")
        with closing(
            sqlite3.connect(
                "file:" + quote(str(Path(path).resolve())) + "?mode=ro", uri=True, timeout=2
            )
        ) as connection:
            connection.execute("SELECT id FROM ai_jobs LIMIT 1").fetchone()
    except (OSError, sqlite3.Error):
        raise SystemExit(1) from None


if __name__ == "__main__":
    main()
