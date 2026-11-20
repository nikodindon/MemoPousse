"""SQLite 5 -> 6, additive and repeatable."""


def migrate(db):
    statements = [
        """CREATE TABLE IF NOT EXISTS card_provider (
        id INTEGER PRIMARY KEY CHECK(id=1), fingerprint TEXT NOT NULL, enabled INTEGER NOT NULL)""",
        """CREATE TABLE IF NOT EXISTS card_requests (
        id TEXT PRIMARY KEY, result_id TEXT NOT NULL REFERENCES ai_results(id) ON DELETE CASCADE,
        capture_id TEXT NOT NULL REFERENCES captures(id) ON DELETE CASCADE,
        result_revision INTEGER NOT NULL, source_revision INTEGER NOT NULL,
        source_hash TEXT NOT NULL, knowledge_hash TEXT NOT NULL,
        extraction_job_id TEXT NOT NULL, extraction_run_id TEXT NOT NULL,
        extraction_fingerprint TEXT NOT NULL, provider_fingerprint TEXT NOT NULL,
        provider_kind TEXT NOT NULL, model TEXT NOT NULL,
        prompt_version TEXT NOT NULL, schema_version INTEGER NOT NULL,
        remote_consent INTEGER NOT NULL, new_generation INTEGER NOT NULL,
        state TEXT NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
        next_attempt_at REAL NOT NULL DEFAULT 0, lease_token TEXT, lease_until REAL NOT NULL
DEFAULT 0,
        error_code TEXT NOT NULL DEFAULT '', created_at REAL NOT NULL, updated_at REAL NOT NULL)""",
        "CREATE INDEX IF NOT EXISTS card_requests_due ON card_requests(state,next_attempt_at)",
        """CREATE INDEX IF NOT EXISTS card_requests_result
        ON card_requests(result_id,result_revision)""",
        """CREATE TABLE IF NOT EXISTS card_runs (
        id TEXT PRIMARY KEY, request_id TEXT NOT NULL REFERENCES card_requests(id) ON DELETE
CASCADE,
        state TEXT NOT NULL, error_code TEXT NOT NULL DEFAULT '', started_at REAL NOT NULL,
        finished_at REAL, input_tokens INTEGER, output_tokens INTEGER)""",
        """CREATE TABLE IF NOT EXISTS card_proposals (
        id TEXT PRIMARY KEY, request_id TEXT NOT NULL REFERENCES card_requests(id) ON DELETE
CASCADE,
        question TEXT NOT NULL, answer TEXT NOT NULL, evidence TEXT NOT NULL,
        source_start INTEGER NOT NULL, source_end INTEGER NOT NULL)""",
        """CREATE TABLE IF NOT EXISTS card_daily_usage (
        day INTEGER PRIMARY KEY, attempts INTEGER NOT NULL DEFAULT 0)""",
    ]
    for statement in statements:
        db.execute(statement)
