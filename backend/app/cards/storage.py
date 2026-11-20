"""Durable proposals; existing AI transport/worker slot, separate per-request consent and quota."""

import time
from uuid import UUID, uuid4, uuid5

from app.ai.provider import TEMPORARY
from app.ai.storage import Problem
from app.cards.models import digest, knowledge_hash
from app.cards.prompt import PROMPT_VERSION, SCHEMA_VERSION


class CardStore:
    def __init__(self, store, settings, enabled=False, clock=time.time, *, register=False):
        self.store, self.settings, self.enabled, self.clock = store, settings, enabled, clock
        if (
            register
        ):  # Only API startup registers the administrative configuration; workers cannot rebind it.
            with store.connect() as db:
                db.execute("BEGIN IMMEDIATE")
                db.execute(
                    """INSERT INTO card_provider VALUES(1,?,?) ON CONFLICT(id) DO UPDATE SET
fingerprint=excluded.fingerprint,enabled=excluded.enabled""",
                    (settings.fingerprint, enabled),
                )

    def _active(self, db):
        row = db.execute("SELECT * FROM card_provider WHERE id=1").fetchone()
        return bool(
            self.enabled
            and self.settings.available
            and row
            and row["enabled"]
            and row["fingerprint"] == self.settings.fingerprint
        )

    def configuration(self):
        with self.store.connect() as db:
            return {
                "protocol_version": 1,
                "available": self._active(db),
                "kind": self.settings.kind,
                "provider_url": self.settings.endpoint() if self.settings.available else "",
                "model": self.settings.model,
                "provider_fingerprint": self.settings.fingerprint,
                "prompt_version": PROMPT_VERSION,
                "schema_version": SCHEMA_VERSION,
                "daily_attempt_limit": self.settings.daily_attempt_limit,
                "max_proposals": 5,
                "private_gateway": self.settings.private_gateway,
            }

    @staticmethod
    def eligible(db, result_id):
        row = db.execute(
            """SELECT r.*,j.capture_id,j.source_revision,
          j.provider_fingerprint AS extraction_fingerprint,
          j.state AS job_state,n.state AS run_state,n.job_id AS run_job_id,
          n.provider_fingerprint AS run_fingerprint,c.text AS source_text,
          c.revision AS current_source_revision
          FROM ai_results r JOIN ai_jobs j ON j.id=r.job_id JOIN ai_runs n ON n.id=r.run_id
          JOIN captures c ON c.id=j.capture_id WHERE r.id=?""",
            (result_id,),
        ).fetchone()
        if row is None:
            raise Problem(404, "KNOWLEDGE_NOT_FOUND")
        if (
            row["kind"] != "knowledge"
            or row["status"] not in {"extracted", "corrected"}
            or row["verification"] != "user_verified"
            or row["job_state"] != "SUCCEEDED"
            or row["run_state"] != "SUCCEEDED"
            or row["run_job_id"] != row["job_id"]
            or row["run_fingerprint"] != row["extraction_fingerprint"]
            or row["source_revision"] != row["current_source_revision"]
            or db.execute(
                "SELECT 1 FROM sync_tombstones WHERE id=?", (row["capture_id"],)
            ).fetchone()
            or row["source_start"] < 0
            or row["source_end"] <= row["source_start"]
            or row["source_text"][row["source_start"] : row["source_end"]] != row["evidence"]
        ):
            raise Problem(409, "KNOWLEDGE_NOT_ELIGIBLE")
        return row

    def _valid(self, db, request):
        if not self._active(db) or request["provider_fingerprint"] != self.settings.fingerprint:
            return False
        try:
            source = self.eligible(db, request["result_id"])
        except Problem:
            return False
        return (
            source["revision"] == request["result_revision"]
            and source["source_revision"] == request["source_revision"]
            and digest(source["source_text"]) == request["source_hash"]
            and knowledge_hash(source) == request["knowledge_hash"]
            and source["job_id"] == request["extraction_job_id"]
            and source["run_id"] == request["extraction_run_id"]
            and source["extraction_fingerprint"] == request["extraction_fingerprint"]
            and (self.settings.kind != "cloud" or request["remote_consent"])
        )

    def _attempts(self, db):
        row = db.execute(
            "SELECT attempts FROM card_daily_usage WHERE day=?", (int(self.clock() // 86400),)
        ).fetchone()
        return row[0] if row else 0

    def enqueue(self, result_id, request):
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            old = db.execute(
                "SELECT * FROM card_requests WHERE id=?", (str(request.request_id),)
            ).fetchone()
            if old:
                if (
                    old["result_id"] != result_id
                    or old["result_revision"] != request.result_revision
                    or old["source_revision"] != request.source_revision
                    or old["provider_fingerprint"] != request.provider_fingerprint
                    or bool(old["remote_consent"]) != request.remote_consent
                    or bool(old["new_generation"]) != request.new_generation
                ):
                    raise Problem(409, "REQUEST_COLLISION")
                return self._status(db, old)
            if not self._active(db):
                raise Problem(503, "CARDS_DISABLED")
            if request.provider_fingerprint != self.settings.fingerprint:
                raise Problem(409, "PROVIDER_CHANGED")
            if self.settings.kind == "cloud" and not request.remote_consent:
                raise Problem(422, "REMOTE_CONSENT_REQUIRED")
            row = self.eligible(db, result_id)
            if (
                row["revision"] != request.result_revision
                or row["source_revision"] != request.source_revision
            ):
                raise Problem(409, "SOURCE_CHANGED")
            prior = db.execute(
                """SELECT * FROM card_requests WHERE result_id=? AND result_revision=? ORDER BY
created_at DESC,id DESC""",
                (result_id, row["revision"]),
            ).fetchall()
            if prior and not request.new_generation:
                raise Problem(409, "REQUEST_ALREADY_EXISTS")
            if prior and (
                len(prior) >= 3
                or self.clock() - prior[0]["created_at"] < 60
                or prior[0]["state"] in {"QUEUED", "RUNNING", "RETRY_WAIT"}
            ):
                raise Problem(429, "CARDS_LIMIT")
            pending = db.execute(
                """SELECT count(*) FROM card_requests WHERE state IN
('QUEUED','RUNNING','RETRY_WAIT')"""
            ).fetchone()[0]
            if (
                pending >= min(20, self.settings.queue_limit)
                or self._attempts(db) >= self.settings.daily_attempt_limit
            ):
                raise Problem(429, "CARDS_LIMIT")
            db.execute(
                """INSERT INTO card_requests
              (id,result_id,capture_id,result_revision,source_revision,source_hash,knowledge_hash,
              extraction_job_id,extraction_run_id,extraction_fingerprint,provider_fingerprint,provider_kind,model,
              prompt_version,schema_version,remote_consent,new_generation,state,created_at,updated_at)
              VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,'QUEUED',?,?)""",
                (
                    str(request.request_id),
                    result_id,
                    row["capture_id"],
                    row["revision"],
                    row["source_revision"],
                    digest(row["source_text"]),
                    knowledge_hash(row),
                    row["job_id"],
                    row["run_id"],
                    row["extraction_fingerprint"],
                    self.settings.fingerprint,
                    self.settings.kind,
                    self.settings.model,
                    PROMPT_VERSION,
                    SCHEMA_VERSION,
                    request.remote_consent,
                    request.new_generation,
                    self.clock(),
                    self.clock(),
                ),
            )
            return self._status(
                db,
                db.execute(
                    "SELECT * FROM card_requests WHERE id=?", (str(request.request_id),)
                ).fetchone(),
            )

    def _status(self, db, row):
        stale = not self._valid(db, row)
        if stale and row["state"] != "STALE":
            db.execute(
                """UPDATE card_requests SET
state='STALE',error_code='SOURCE_OR_PROVIDER_CHANGED',lease_token=NULL WHERE
id=?""",
                (row["id"],),
            )
        provenance = {
            key: row[key]
            for key in (
                "id",
                "result_id",
                "capture_id",
                "result_revision",
                "source_revision",
                "source_hash",
                "knowledge_hash",
                "extraction_job_id",
                "extraction_run_id",
                "extraction_fingerprint",
                "provider_fingerprint",
                "provider_kind",
                "model",
                "prompt_version",
                "schema_version",
                "created_at",
                "updated_at",
                "attempts",
            )
        }
        proposals = (
            []
            if stale or row["state"] != "SUCCEEDED"
            else [
                dict(p)
                for p in db.execute(
                    "SELECT * FROM card_proposals WHERE request_id=? ORDER BY id", (row["id"],)
                )
            ]
        )
        return {
            **provenance,
            "state": "STALE" if stale else row["state"],
            "error_code": "SOURCE_OR_PROVIDER_CHANGED" if stale else row["error_code"],
            "proposals": proposals,
        }

    def status(self, request_id):
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            row = db.execute("SELECT * FROM card_requests WHERE id=?", (request_id,)).fetchone()
            if row is None:
                raise Problem(404, "REQUEST_NOT_FOUND")
            return self._status(db, row)

    def requests(self, result_id):
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            return {
                "requests": [
                    self._status(db, row)
                    for row in db.execute(
                        """SELECT * FROM card_requests WHERE result_id=?
ORDER BY created_at DESC,id DESC
LIMIT 10""",
                        (result_id,),
                    ).fetchall()
                ]
            }

    def claim(self):
        now = self.clock()
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            if not self._active(db):
                return None
            for expired in db.execute(
                "SELECT * FROM card_requests WHERE state='RUNNING' AND lease_until<=?", (now,)
            ).fetchall():
                db.execute(
                    """UPDATE card_runs SET
state='ABANDONED',error_code='WORKER_INTERRUPTED',finished_at=? WHERE id=? AND
state='RUNNING'""",
                    (now, expired["lease_token"]),
                )
                db.execute(
                    """UPDATE card_requests SET
state=?,error_code='WORKER_INTERRUPTED',lease_token=NULL,next_attempt_at=?
WHERE id=?""",
                    (
                        "RETRY_WAIT"
                        if expired["attempts"] < self.settings.max_attempts
                        else "ACTION_REQUIRED",
                        now,
                        expired["id"],
                    ),
                )
            slot = db.execute("SELECT * FROM ai_worker_slot WHERE id=1").fetchone()
            if (slot and slot["lease_until"] > now) or self._attempts(
                db
            ) >= self.settings.daily_attempt_limit:
                return None
            for row in db.execute(
                """SELECT * FROM card_requests WHERE state IN ('QUEUED','RETRY_WAIT') AND
next_attempt_at<=? ORDER BY created_at,id""",
                (now,),
            ).fetchall():
                if not self._valid(db, row):
                    db.execute(
                        """UPDATE card_requests SET state='STALE',
error_code='SOURCE_OR_PROVIDER_CHANGED'
WHERE id=?""",
                        (row["id"],),
                    )
                    continue
                if row["attempts"] >= self.settings.max_attempts:
                    db.execute(
                        """UPDATE card_requests SET state='ACTION_REQUIRED',error_code='CARDS_LIMIT'
WHERE id=?""",
                        (row["id"],),
                    )
                    continue
                token = str(uuid4())
                until = now + self.settings.timeout + 15
                db.execute(
                    """UPDATE card_requests SET
state='RUNNING',attempts=attempts+1,lease_token=?,lease_until=?,updated_at=?
WHERE id=?""",
                    (token, until, now, row["id"]),
                )
                db.execute("INSERT OR REPLACE INTO ai_worker_slot VALUES(1,?,?)", (token, until))
                db.execute(
                    """INSERT INTO card_daily_usage VALUES(?,1) ON CONFLICT(day) DO UPDATE SET
attempts=attempts+1""",
                    (int(now // 86400),),
                )
                db.execute(
                    "INSERT INTO card_runs(id,request_id,state,started_at) VALUES(?,?,'RUNNING',?)",
                    (token, row["id"], now),
                )
                source = self.eligible(db, row["result_id"])
                return {
                    **dict(row),
                    "lease_token": token,
                    "knowledge": source["content"],
                    "evidence": source["evidence"],
                    "source_start": source["source_start"],
                    "language": source["language"],
                }
        return None

    def finish(self, claimed, completion=None, batch=None, error=None):
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            row = db.execute("SELECT * FROM card_requests WHERE id=?", (claimed["id"],)).fetchone()
            current = bool(
                row
                and row["state"] == "RUNNING"
                and row["lease_token"] == claimed["lease_token"]
                and row["lease_until"] > self.clock()
                and self._valid(db, row)
            )
            code = error or ""
            if not current:
                state, code = "STALE", "SOURCE_OR_PROVIDER_CHANGED"
            elif error:
                state = (
                    "RETRY_WAIT"
                    if error in TEMPORARY and row["attempts"] < self.settings.max_attempts
                    else "ACTION_REQUIRED"
                )
            else:
                state = "SUCCEEDED"
                for index, proposal in enumerate(
                    batch.grounded(claimed["evidence"], claimed["source_start"])
                ):
                    db.execute(
                        "INSERT INTO card_proposals VALUES(?,?,?,?,?,?,?)",
                        (
                            str(uuid5(UUID(row["id"]), str(index))),
                            row["id"],
                            proposal["question"],
                            proposal["answer"],
                            proposal["evidence"],
                            proposal["source_start"],
                            proposal["source_end"],
                        ),
                    )
            db.execute(
                """UPDATE card_runs SET
state=?,error_code=?,finished_at=?,input_tokens=?,output_tokens=? WHERE id=?
AND state='RUNNING'""",
                (
                    state,
                    code,
                    self.clock(),
                    completion.input_tokens if completion else None,
                    completion.output_tokens if completion else None,
                    claimed["lease_token"],
                ),
            )
            # A stale lease must never acknowledge or overwrite a newer worker's result.
            db.execute(
                """UPDATE card_requests SET
state=?,error_code=?,lease_token=NULL,lease_until=0,next_attempt_at=?,updated_at=?
WHERE id=? AND lease_token=?""",
                (
                    state,
                    code,
                    self.clock() + 30,
                    self.clock(),
                    claimed["id"],
                    claimed["lease_token"],
                ),
            )
            db.execute(
                "DELETE FROM ai_worker_slot WHERE id=1 AND lease_token=?", (claimed["lease_token"],)
            )
            return current and not error
