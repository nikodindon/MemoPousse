"""SQLite 2 -> 3, called within the Store migration transaction."""


def migrate(connection):
    statements = [
        """CREATE TABLE IF NOT EXISTS ai_consent (
            id INTEGER PRIMARY KEY CHECK(id=1), provider_fingerprint TEXT NOT NULL,
            enabled INTEGER NOT NULL, remote_consent INTEGER NOT NULL,
            automatic_new INTEGER NOT NULL, updated_at REAL NOT NULL)""",
        """CREATE TABLE IF NOT EXISTS ai_jobs (
            id TEXT PRIMARY KEY, capture_id TEXT NOT NULL REFERENCES captures(id) ON DELETE CASCADE,
            source_revision INTEGER NOT NULL, provider_fingerprint TEXT NOT NULL,
            state TEXT NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
            cycle_attempts INTEGER NOT NULL DEFAULT 0, next_attempt_at REAL NOT NULL DEFAULT 0,
            lease_token TEXT, lease_until REAL NOT NULL DEFAULT 0,
            error_code TEXT NOT NULL DEFAULT '',
            created_at REAL NOT NULL, updated_at REAL NOT NULL,
            UNIQUE(capture_id, source_revision))""",
        "CREATE INDEX IF NOT EXISTS ai_jobs_due ON ai_jobs(state,next_attempt_at)",
        """CREATE TABLE IF NOT EXISTS ai_runs (
            id TEXT PRIMARY KEY, job_id TEXT NOT NULL REFERENCES ai_jobs(id) ON DELETE CASCADE,
            provider_fingerprint TEXT NOT NULL, adapter TEXT NOT NULL, model TEXT NOT NULL,
            prompt_version TEXT NOT NULL, schema_version INTEGER NOT NULL,
            state TEXT NOT NULL, error_code TEXT NOT NULL DEFAULT '',
            started_at REAL NOT NULL, finished_at REAL, duration_ms INTEGER,
            input_tokens INTEGER, output_tokens INTEGER)""",
        """CREATE TABLE IF NOT EXISTS ai_results (
            id TEXT PRIMARY KEY, job_id TEXT NOT NULL REFERENCES ai_jobs(id) ON DELETE CASCADE,
            run_id TEXT NOT NULL REFERENCES ai_runs(id) ON DELETE CASCADE,
            kind TEXT NOT NULL, content TEXT NOT NULL, ai_content TEXT NOT NULL,
            theme TEXT NOT NULL, context TEXT NOT NULL, evidence TEXT NOT NULL,
            source_start INTEGER NOT NULL, source_end INTEGER NOT NULL, confidence REAL NOT NULL,
            language TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'extracted',
            verification TEXT NOT NULL DEFAULT 'unverified', revision INTEGER NOT NULL DEFAULT 1,
            created_at REAL NOT NULL)""",
        """CREATE TABLE IF NOT EXISTS ai_reviews (
            id TEXT PRIMARY KEY, result_id TEXT NOT NULL
                 REFERENCES ai_results(id)
                 ON DELETE CASCADE,
            action TEXT NOT NULL, content TEXT, created_at REAL NOT NULL,
            result_revision INTEGER NOT NULL)""",
        """CREATE TABLE IF NOT EXISTS ai_daily_usage (
            day INTEGER PRIMARY KEY, attempts INTEGER NOT NULL DEFAULT 0,
            successes INTEGER NOT NULL DEFAULT 0, failures INTEGER NOT NULL DEFAULT 0,
            input_tokens INTEGER NOT NULL DEFAULT 0, output_tokens INTEGER NOT NULL DEFAULT 0,
            duration_ms INTEGER NOT NULL DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS ai_worker_slot (
            id INTEGER PRIMARY KEY CHECK(id=1), lease_token TEXT NOT NULL,
            lease_until REAL NOT NULL)""",
    ]
    for statement in statements:
        connection.execute(statement)
