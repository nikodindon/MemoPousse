"""Durable extraction queue, fenced leases and human-owned result revisions."""

import hashlib
import time
from uuid import UUID, uuid4, uuid5

from app.ai.config import AISettings
from app.ai.models import AnalysisRequest, Consent, Extraction, ResultReview
from app.ai.prompt import ADAPTER_VERSION, PROMPT_VERSION, SCHEMA_VERSION
from app.ai.provider import TEMPORARY, Completion
from app.models import SQLITE_MAX_REVISION
from app.storage import Store


class Problem(Exception):
    def __init__(self, status: int, code: str):
        self.status, self.code = status, code
        super().__init__(code)


class AIStore:
    def __init__(self, store: Store, settings: AISettings, clock=time.time):
        self.store, self.settings, self.clock = store, settings, clock

    def active(self, connection) -> bool:
        row = connection.execute("SELECT * FROM ai_consent WHERE id=1").fetchone()
        return bool(
            self.settings.available
            and row
            and row["enabled"]
            and row["provider_fingerprint"] == self.settings.fingerprint
            and (self.settings.kind != "cloud" or row["remote_consent"])
        )

    def configuration(self):
        with self.store.connect() as db:
            row = db.execute("SELECT * FROM ai_consent WHERE id=1").fetchone()
            matched = bool(row and row["provider_fingerprint"] == self.settings.fingerprint)
            return {
                "protocol_version": 1,
                "available": self.settings.available,
                "enabled": self.active(db),
                "kind": self.settings.kind,
                "private_gateway": self.settings.private_gateway,
                "provider_url": self.settings.endpoint() if self.settings.available else "",
                "model": self.settings.model,
                "provider_fingerprint": self.settings.fingerprint,
                "remote_consent": bool(matched and row["remote_consent"]),
                "automatic_new": bool(matched and row["automatic_new"]),
                "max_output_tokens": self.settings.max_tokens,
                "daily_attempt_limit": self.settings.daily_attempt_limit,
            }

    def configure(self, consent: Consent):
        if consent.provider_fingerprint != self.settings.fingerprint:
            raise Problem(409, "PROVIDER_CHANGED")
        if consent.enabled and not self.settings.available:
            raise Problem(503, "AI_UNAVAILABLE")
        if consent.enabled and self.settings.kind == "cloud" and not consent.remote_consent:
            raise Problem(422, "REMOTE_CONSENT_REQUIRED")
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            db.execute(
                "INSERT OR REPLACE INTO ai_consent VALUES (1,?,?,?,?,?)",
                (
                    consent.provider_fingerprint,
                    consent.enabled,
                    consent.remote_consent,
                    consent.automatic_new,
                    self.clock(),
                ),
            )
        return self.configuration()

    def _capture(self, db, capture_id):
        row = db.execute("SELECT * FROM captures WHERE id=?", (capture_id,)).fetchone()
        if (
            row is None
            or db.execute("SELECT 1 FROM sync_tombstones WHERE id=?", (capture_id,)).fetchone()
        ):
            raise Problem(404, "CAPTURE_NOT_FOUND")
        return row

    def _budget(self, db):
        start = int(self.clock() // 86400) * 86400
        row = db.execute("SELECT attempts FROM ai_daily_usage WHERE day=?", (start,)).fetchone()
        return row[0] if row else 0

    def _insert(self, db, capture, automatic=False):
        if not self.active(db):
            if automatic:
                return None
            raise Problem(503, "AI_DISABLED")
        old = db.execute(
            "SELECT * FROM ai_jobs WHERE capture_id=? AND source_revision=?",
            (capture["id"], capture["revision"]),
        ).fetchone()
        if old:
            return old
        pending = db.execute(
            "SELECT count(*) FROM ai_jobs WHERE state IN ('QUEUED','RUNNING','RETRY_WAIT')"
        ).fetchone()[0]
        if (
            pending >= self.settings.queue_limit
            or self._budget(db) >= self.settings.daily_attempt_limit
        ):
            if automatic:
                return None  # Capture still commits. Manual enrollment remains available later.
            raise Problem(429, "AI_LIMIT")
        job_id = str(uuid4())
        db.execute(
            """INSERT INTO ai_jobs
            (id,capture_id,source_revision,provider_fingerprint,state,created_at,updated_at)
            VALUES (?,?,?,?,'QUEUED',?,?)""",
            (
                job_id,
                capture["id"],
                capture["revision"],
                self.settings.fingerprint,
                self.clock(),
                self.clock(),
            ),
        )
        return db.execute("SELECT * FROM ai_jobs WHERE id=?", (job_id,)).fetchone()

    def on_capture_created(self, db, capture, captured_at=None):
        consent = db.execute("SELECT * FROM ai_consent WHERE id=1").fetchone()
        if (
            consent
            and consent["automatic_new"]
            and captured_at is not None
            and consent["updated_at"] <= captured_at.timestamp() <= self.clock() + 300
        ):
            self._insert(db, capture, automatic=True)

    def enqueue(self, capture_id: str, request: AnalysisRequest, retry=False):
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            capture = self._capture(db, capture_id)
            if capture["revision"] != request.source_revision:
                raise Problem(409, "SOURCE_CHANGED")
            if request.provider_fingerprint != self.settings.fingerprint:
                raise Problem(409, "PROVIDER_CHANGED")
            row = self._insert(db, capture)
            changed = row["provider_fingerprint"] != self.settings.fingerprint
            if changed:
                if not request.confirm_provider_change or row["state"] == "SUCCEEDED":
                    raise Problem(409, "PROVIDER_CHANGED")
                retry = True
            if changed or (retry and row["state"] not in {"QUEUED", "RUNNING"}):
                if row["state"] == "SUCCEEDED":
                    raise Problem(409, "ALREADY_ANALYSED")
                if row["attempts"] >= 4 or self.clock() - row["updated_at"] < 60:
                    raise Problem(429, "AI_LIMIT")
                db.execute(
                    """UPDATE ai_jobs SET state='QUEUED', cycle_attempts=0,
                    provider_fingerprint=?,next_attempt_at=0,lease_token=NULL,lease_until=0,
                    error_code='',updated_at=? WHERE id=?""",
                    (self.settings.fingerprint, self.clock(), row["id"]),
                )
            return dict(db.execute("SELECT * FROM ai_jobs WHERE id=?", (row["id"],)).fetchone())

    @staticmethod
    def invalidate(db, capture_id):
        db.execute(
            """UPDATE ai_jobs SET state='STALE',error_code='SOURCE_CHANGED',lease_token=NULL
            WHERE capture_id=? AND state!='STALE'""",
            (capture_id,),
        )

    def claim(self):
        now = self.clock()
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            if not self.active(db):
                return None
            expired = db.execute(
                "SELECT * FROM ai_jobs WHERE state='RUNNING' AND lease_until<=?", (now,)
            ).fetchall()
            for old in expired:
                state = (
                    "ACTION_REQUIRED"
                    if old["cycle_attempts"] >= self.settings.max_attempts or old["attempts"] >= 4
                    else "RETRY_WAIT"
                )
                db.execute(
                    """UPDATE ai_jobs SET state=?,error_code='WORKER_INTERRUPTED',
                    lease_token=NULL,lease_until=0,next_attempt_at=?,updated_at=? WHERE id=?""",
                    (state, now, now, old["id"]),
                )
            db.execute(
                """UPDATE ai_runs SET state='ABANDONED',error_code='WORKER_INTERRUPTED',
                finished_at=?, duration_ms=CAST((?-started_at)*1000 AS INTEGER)
                WHERE state='RUNNING' AND id NOT IN
                (SELECT lease_token FROM ai_jobs
                 WHERE state='RUNNING' AND lease_token IS NOT NULL)""",
                (now, now),
            )
            slot = db.execute("SELECT * FROM ai_worker_slot WHERE id=1").fetchone()
            if (slot and slot["lease_until"] > now) or self._budget(
                db
            ) >= self.settings.daily_attempt_limit:
                return None
            rows = db.execute(
                """SELECT j.* FROM ai_jobs j JOIN captures c ON c.id=j.capture_id
                WHERE j.state IN ('QUEUED','RETRY_WAIT') AND j.next_attempt_at<=?
                AND j.source_revision=c.revision ORDER BY j.created_at,j.id""",
                (now,),
            ).fetchall()
            for row in rows:
                if row["provider_fingerprint"] != self.settings.fingerprint:
                    db.execute(
                        """UPDATE ai_jobs SET state='ACTION_REQUIRED'
                ,error_code='PROVIDER_CHANGED'
                 WHERE id=?""",
                        (row["id"],),
                    )
                    continue
                if row["cycle_attempts"] >= self.settings.max_attempts or row["attempts"] >= 4:
                    db.execute(
                        """UPDATE ai_jobs SET state='ACTION_REQUIRED'
                ,error_code='AI_LIMIT'
                 WHERE id=?""",
                        (row["id"],),
                    )
                    continue
                token = str(uuid4())
                until = (
                    now + self.settings.timeout + 15
                )  # Beyond the supervised transport deadline.
                db.execute(
                    """UPDATE ai_jobs SET state='RUNNING',lease_token=?,lease_until=?,
                    attempts=attempts+1,cycle_attempts=cycle_attempts+1,updated_at=? WHERE id=?""",
                    (token, until, now, row["id"]),
                )
                db.execute("INSERT OR REPLACE INTO ai_worker_slot VALUES (1,?,?)", (token, until))
                day = int(now // 86400) * 86400
                db.execute(
                    "INSERT INTO ai_daily_usage (day,attempts) VALUES (?,1) "
                    "ON CONFLICT(day) DO UPDATE SET attempts=attempts+1",
                    (day,),
                )
                db.execute(
                    """INSERT INTO ai_runs
                    (id,job_id,provider_fingerprint,adapter,model,prompt_version,schema_version,state,started_at)
                    VALUES (?,?,?,?,?,?,?,'RUNNING',?)""",
                    (
                        token,
                        row["id"],
                        self.settings.fingerprint,
                        ADAPTER_VERSION,
                        self.settings.model,
                        PROMPT_VERSION,
                        SCHEMA_VERSION,
                        now,
                    ),
                )
                capture = self._capture(db, row["capture_id"])
                return {
                    **dict(row),
                    "lease_token": token,
                    "lease_until": until,
                    "text": capture["text"],
                    "language": capture["language"],
                    "started_at": now,
                }
        return None

    def _current(self, db, claimed):
        row = db.execute("SELECT * FROM ai_jobs WHERE id=?", (claimed["id"],)).fetchone()
        capture = db.execute(
            "SELECT * FROM captures WHERE id=?", (claimed["capture_id"],)
        ).fetchone()
        return bool(
            row
            and capture
            and row["state"] == "RUNNING"
            and row["lease_token"] == claimed["lease_token"]
            and row["lease_until"] > self.clock()
            and capture["revision"] == claimed["source_revision"]
            and self.active(db)
            and row["provider_fingerprint"] == self.settings.fingerprint
            and not db.execute(
                "SELECT 1 FROM sync_tombstones WHERE id=?", (capture["id"],)
            ).fetchone()
        )

    def finish(self, claimed, completion: Completion, extraction: Extraction):
        items = extraction.grounded_items(claimed["text"])
        now = self.clock()
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            if not self._current(db, claimed):
                self._discard(db, claimed)
                return False
            for index, item in enumerate(items):
                item_id = str(uuid5(UUID(claimed["id"]), str(index)))
                db.execute(
                    """INSERT INTO ai_results
                    (id,job_id,run_id,kind,content,ai_content,theme,context,evidence,
                    source_start,source_end,confidence,language,created_at)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                    (
                        item_id,
                        claimed["id"],
                        claimed["lease_token"],
                        item["kind"],
                        item["content"],
                        item["content"],
                        item["theme"],
                        item["context"],
                        item["evidence"],
                        item["source_start"],
                        item["source_end"],
                        item["confidence"],
                        claimed["language"],
                        now,
                    ),
                )
            db.execute(
                """UPDATE ai_jobs SET state='SUCCEEDED',error_code='',lease_token=NULL,
                lease_until=0,updated_at=? WHERE id=?""",
                (now, claimed["id"]),
            )
            db.execute(
                """UPDATE ai_runs SET state='SUCCEEDED',finished_at=?,duration_ms=?,
                input_tokens=?,output_tokens=? WHERE id=?""",
                (
                    now,
                    max(
                        0, int((now - (claimed["lease_until"] - self.settings.timeout - 15)) * 1000)
                    ),
                    completion.input_tokens,
                    completion.output_tokens,
                    claimed["lease_token"],
                ),
            )
            self._usage(db, claimed, True, completion)
            self._release(db, claimed)
        return True

    def _release(self, db, claimed):
        return db.execute(
            "DELETE FROM ai_worker_slot WHERE id=1 AND lease_token=?", (claimed["lease_token"],)
        ).rowcount

    def _usage(self, db, claimed, success, completion=None):
        db.execute(
            """UPDATE ai_daily_usage SET successes=successes+?,failures=failures+?,
            input_tokens=input_tokens+?,output_tokens=output_tokens+?,duration_ms=duration_ms+?
            WHERE day=?""",
            (
                int(success),
                int(not success),
                completion.input_tokens or 0 if completion else 0,
                completion.output_tokens or 0 if completion else 0,
                max(0, int((self.clock() - claimed["started_at"]) * 1000)),
                int(claimed["started_at"] // 86400) * 86400,
            ),
        )

    def _discard(self, db, claimed):
        now = self.clock()
        db.execute(
            """UPDATE ai_runs SET state='DISCARDED',error_code='SOURCE_OR_CONSENT_CHANGED',
            finished_at=?,duration_ms=CAST((?-started_at)*1000 AS INTEGER) WHERE id=?""",
            (now, now, claimed["lease_token"]),
        )
        db.execute(
            """UPDATE ai_jobs SET state='ACTION_REQUIRED',error_code='SOURCE_OR_CONSENT_CHANGED',
            lease_token=NULL,lease_until=0,updated_at=? WHERE id=? AND lease_token=?""",
            (now, claimed["id"], claimed["lease_token"]),
        )
        if self._release(db, claimed):
            self._usage(db, claimed, False)

    def fail(self, claimed, code: str):
        now = self.clock()
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            if not self._current(db, claimed):
                self._discard(db, claimed)
                return
            row = db.execute("SELECT * FROM ai_jobs WHERE id=?", (claimed["id"],)).fetchone()
            retry = (
                code in TEMPORARY
                and row["cycle_attempts"] < self.settings.max_attempts
                and row["attempts"] < 4
            )
            db.execute(
                """UPDATE ai_jobs SET state=?,error_code=?,next_attempt_at=?,
                lease_token=NULL,lease_until=0,updated_at=? WHERE id=?""",
                (
                    "RETRY_WAIT" if retry else "ACTION_REQUIRED",
                    code,
                    now + min(3600, 30 * 2 ** (row["attempts"] - 1)),
                    now,
                    claimed["id"],
                ),
            )
            db.execute(
                """UPDATE ai_runs SET state='FAILED',error_code=?,finished_at=?,
                duration_ms=CAST((?-started_at)*1000 AS INTEGER) WHERE id=?""",
                (code, now, now, claimed["lease_token"]),
            )
            self._usage(db, claimed, False)
            self._release(db, claimed)

    @staticmethod
    def _results_query():
        return """SELECT r.id,r.kind,r.content,r.theme,r.context,r.evidence,
            r.source_start,r.source_end,
            r.confidence,r.language,r.status,r.verification,r.revision,r.created_at,
            j.capture_id,j.source_revision,n.adapter,n.model,n.prompt_version,n.schema_version,
            n.provider_fingerprint,n.finished_at AS processed_at
            FROM ai_results r JOIN ai_jobs j ON j.id=r.job_id
                JOIN captures c ON c.id=j.capture_id
            JOIN ai_runs n ON n.id=r.run_id WHERE j.source_revision=c.revision
            AND j.state='SUCCEEDED' AND r.status NOT IN ('rejected','deleted')"""

    def status(self, capture_id):
        with self.store.connect() as db:
            capture = self._capture(db, capture_id)
            job = db.execute(
                "SELECT * FROM ai_jobs WHERE capture_id=? AND source_revision=?",
                (capture_id, capture["revision"]),
            ).fetchone()
            older = db.execute(
                "SELECT count(*) FROM ai_jobs WHERE capture_id=? AND source_revision!=?",
                (capture_id, capture["revision"]),
            ).fetchone()[0]
            state = job["state"] if job else ("STALE" if older else "UNANALYSED")
            provider_changed = bool(
                job
                and job["provider_fingerprint"] != self.settings.fingerprint
                and job["state"] != "SUCCEEDED"
            )
            if provider_changed:
                state = "ACTION_REQUIRED"
            results = [
                dict(row)
                for row in db.execute(
                    self._results_query() + " AND j.capture_id=? ORDER BY r.created_at,r.id",
                    (capture_id,),
                )
            ]
            return {
                "capture_id": capture_id,
                "source_revision": capture["revision"],
                "source_hash": hashlib.sha256(capture["text"].encode()).hexdigest(),
                "state": state if self.active(db) else "DISABLED",
                "processing_state": state,
                "source_changed": bool(older),
                "job_id": job["id"] if job else None,
                "attempts": job["attempts"] if job else 0,
                "error_code": "PROVIDER_CHANGED"
                if provider_changed
                else (job["error_code"] if job else ""),
                "results": results,
            }

    def results(self, kind, limit, offset):
        with self.store.connect() as db:
            return [
                dict(row)
                for row in db.execute(
                    self._results_query()
                    + " AND r.kind=? ORDER BY r.created_at DESC,r.id LIMIT ? OFFSET ?",
                    (kind, limit, offset),
                )
            ]

    def review(self, result_id, review: ResultReview):
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            row = db.execute(
                """SELECT r.*,j.capture_id,j.source_revision,c.revision AS capture_revision
                FROM ai_results r JOIN ai_jobs j ON j.id=r.job_id
                JOIN captures c ON c.id=j.capture_id
                WHERE r.id=? AND r.status!='deleted'""",
                (result_id,),
            ).fetchone()
            if not row:
                raise Problem(404, "RESULT_NOT_FOUND")
            if (
                row["revision"] != review.revision
                or row["source_revision"] != row["capture_revision"]
                or row["revision"] >= SQLITE_MAX_REVISION
            ):
                raise Problem(409, "RESULT_OR_SOURCE_CHANGED")
            if review.action == "verify" and row["kind"] != "knowledge":
                raise Problem(422, "VERIFY_KNOWLEDGE_ONLY")
            if review.action == "verify" and row["status"] == "rejected":
                raise Problem(409, "RESULT_REJECTED")
            content = review.content if review.action == "correct" else row["content"]
            status = {"correct": "corrected", "reject": "rejected", "verify": row["status"]}[
                review.action
            ]
            verification = "user_verified" if review.action == "verify" else "unverified"
            db.execute(
                """UPDATE ai_results SET content=?,status=?
                ,verification=?,revision=revision+1
                 WHERE id=?""",
                (content, status, verification, result_id),
            )
            db.execute(
                "INSERT INTO ai_reviews VALUES (?,?,?,?,?,?)",
                (
                    str(uuid4()),
                    result_id,
                    review.action,
                    review.content,
                    self.clock(),
                    row["revision"] + 1,
                ),
            )
            db.execute(
                """UPDATE card_requests SET state='STALE',
                error_code='SOURCE_OR_PROVIDER_CHANGED',
                lease_token=NULL WHERE result_id=?""",
                (result_id,),
            )
            return {
                "id": result_id,
                "revision": row["revision"] + 1,
                "status": status,
                "verification": verification,
                "content": content,
            }

    def delete_result(self, result_id, revision):
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            row = db.execute("SELECT * FROM ai_results WHERE id=?", (result_id,)).fetchone()
            if not row:
                raise Problem(404, "RESULT_NOT_FOUND")
            if row["status"] == "deleted":
                return
            if row["revision"] != revision or row["revision"] >= SQLITE_MAX_REVISION:
                raise Problem(409, "RESULT_OR_SOURCE_CHANGED")
            db.execute(
                """UPDATE ai_results SET status='deleted',content='',ai_content='',context='',
                evidence='',theme='',revision=revision+1 WHERE id=?""",
                (result_id,),
            )
            db.execute("DELETE FROM ai_reviews WHERE result_id=?", (result_id,))
            db.execute(
                """DELETE FROM card_proposals WHERE request_id IN
                (SELECT id FROM card_requests WHERE result_id=?)""",
                (result_id,),
            )
            db.execute(
                """UPDATE card_requests SET state='STALE',
                error_code='SOURCE_OR_PROVIDER_CHANGED',
                lease_token=NULL WHERE result_id=?""",
                (result_id,),
            )

    def metrics(self):
        with self.store.connect() as db:
            counts = {
                r["state"]: r["n"]
                for r in db.execute("SELECT state,count(*) AS n FROM ai_runs GROUP BY state")
            }
            usage = db.execute(
                """SELECT coalesce(sum(input_tokens),0)
                ,coalesce(sum(output_tokens),0),coalesce(sum(duration_ms),0) FROM ai_daily_usage"""
            ).fetchone()
            return {
                "runs": counts,
                "reported_input_tokens": usage[0],
                "reported_output_tokens": usage[1],
                "duration_ms": usage[2],
                "attempts_today": self._budget(db),
            }
