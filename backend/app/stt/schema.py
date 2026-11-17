"""SQLite v3 -> v4: additive transcription queue, provenance and durable deletion."""


def migrate(db):
    db.execute("""CREATE TABLE IF NOT EXISTS audio_drafts (
        id TEXT PRIMARY KEY, sha256 TEXT NOT NULL, filename TEXT NOT NULL,
        size INTEGER NOT NULL, mime TEXT NOT NULL, duration REAL NOT NULL,
        language TEXT NOT NULL, provider_fingerprint TEXT NOT NULL,
        provider_kind TEXT NOT NULL, provider_url TEXT NOT NULL, model TEXT NOT NULL,
        engine TEXT NOT NULL,
        cloud_consent INTEGER NOT NULL, state TEXT NOT NULL,
        attempts INTEGER NOT NULL DEFAULT 0, cycle_attempts INTEGER NOT NULL DEFAULT 0,
        next_attempt_at REAL NOT NULL DEFAULT 0, lease_token TEXT,
        lease_until REAL NOT NULL DEFAULT 0,
        error_code TEXT NOT NULL DEFAULT '', text TEXT NOT NULL DEFAULT '',
        detected_language TEXT NOT NULL DEFAULT '', created_at REAL NOT NULL,
        updated_at REAL NOT NULL)""")
    db.execute("CREATE INDEX IF NOT EXISTS audio_due ON audio_drafts(state,next_attempt_at)")
    db.execute(
        "CREATE TABLE IF NOT EXISTS audio_tombstones (id TEXT PRIMARY KEY,deleted_at REAL NOT NULL)"
    )
    db.execute("""CREATE TABLE IF NOT EXISTS stt_runs (
        id TEXT PRIMARY KEY, audio_id TEXT NOT NULL REFERENCES audio_drafts(id) ON DELETE CASCADE,
        provider_fingerprint TEXT NOT NULL, model TEXT NOT NULL, engine TEXT NOT NULL,
        started_at REAL NOT NULL, finished_at REAL,
        state TEXT NOT NULL,error_code TEXT NOT NULL DEFAULT '')""")
    db.execute(
        "CREATE TABLE IF NOT EXISTS stt_worker_slot (id INTEGER PRIMARY KEY CHECK(id=1),"
        "token TEXT NOT NULL,until_at REAL NOT NULL)"
    )
    db.execute(
        "CREATE TABLE IF NOT EXISTS stt_daily_usage (day INTEGER PRIMARY KEY,"
        "attempts INTEGER NOT NULL DEFAULT 0)"
    )

    # v5: immutable public configuration snapshots, no credentials or private paths.
    db.execute(
        "CREATE TABLE IF NOT EXISTS stt_configurations "
        "(fingerprint TEXT PRIMARY KEY, parameters_json TEXT NOT NULL)"
    )
