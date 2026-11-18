import json
import os
import re
import time
from pathlib import Path
from uuid import uuid4

from app.ai.storage import Problem
from app.stt.media import MAX_BYTES, MAX_SECONDS

TEMPORARY = {"UNAVAILABLE", "RATE_LIMIT", "TIMEOUT", "INTERNAL"}


class AudioStore:
    def __init__(self, store, settings, clock=time.time):
        self.store, self.settings, self.clock = store, settings, clock
        self.root = store.path.parent / "audio"
        self.root.mkdir(parents=True, exist_ok=True)
        self.root.chmod(0o700)

    def cleanup_orphans(self):
        """Remove only aged generated files absent from the durable queue."""
        cutoff = self.clock() - 86400
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            referenced = {r[0] for r in db.execute("SELECT filename FROM audio_drafts")}
            for path in self.root.iterdir():
                generated = re.fullmatch(r"[a-f0-9-]{36}-[a-f0-9]{64}\.audio", path.name)
                if not (generated or path.name.startswith(".upload-")):
                    continue
                if path.name not in referenced and path.stat().st_mtime < cutoff:
                    path.unlink(missing_ok=True)

    def configuration(self):
        s = self.settings
        return {
            "protocol_version": 1,
            "parameters": s.parameters(),
            "available": s.available,
            "engine": s.engine,
            "kind": s.kind,
            "model": s.model,
            "provider_url": s.network().endpoint() if s.available and s.engine == "litellm" else "",
            "provider_fingerprint": s.fingerprint,
            "max_bytes": MAX_BYTES,
            "max_seconds": MAX_SECONDS,
            "error_code": "" if s.available else "STT_NOT_CONFIGURED",
        }

    def consent(self, fp, cloud):
        if not self.settings.available:
            raise Problem(503, "STT_NOT_CONFIGURED")
        if fp != self.settings.fingerprint:
            raise Problem(409, "PROVIDER_CHANGED")
        if self.settings.kind == "cloud" and not cloud:
            raise Problem(422, "REMOTE_CONSENT_REQUIRED")

    def accept(self, id, path: Path, sha, size, mime, duration, language, fp, cloud):
        self.consent(fp, cloud)
        now = self.clock()
        config = self.configuration()
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            if db.execute("SELECT 1 FROM audio_tombstones WHERE id=?", (id,)).fetchone():
                raise Problem(410, "AUDIO_DELETED")
            old = db.execute("SELECT * FROM audio_drafts WHERE id=?", (id,)).fetchone()
            if old:
                if (
                    old["sha256"] != sha
                    or old["language"] != language
                    or old["provider_fingerprint"] != fp
                ):
                    raise Problem(409, "AUDIO_COLLISION")
                return False
            if (
                db.execute(
                    "SELECT count(*) FROM audio_drafts WHERE state NOT IN "
                    "('READY','NO_SPEECH','ACTION_REQUIRED')"
                ).fetchone()[0]
                >= self.settings.queue_limit
            ):
                raise Problem(429, "STT_QUEUE_LIMIT")
            if (
                db.execute("SELECT COALESCE(sum(size),0) FROM audio_drafts").fetchone()[0] + size
                > 256 * 1024 * 1024
            ):
                raise Problem(507, "AUDIO_STORAGE_LIMIT")
            db.execute(
                "INSERT OR IGNORE INTO stt_configurations VALUES (?,?)",
                (fp, json.dumps(self.settings.parameters(), sort_keys=True)),
            )
            name = id + "-" + sha + ".audio"
            os.replace(path, self.root / name)
            directory = os.open(self.root, os.O_DIRECTORY)
            try:
                os.fsync(directory)
            finally:
                os.close(directory)
            db.execute(
                """INSERT INTO audio_drafts
                (id,sha256,filename,size,mime,duration,language,provider_fingerprint,provider_kind,provider_url,model,engine,cloud_consent,state,created_at,updated_at)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,'QUEUED',?,?)""",
                (
                    id,
                    sha,
                    name,
                    size,
                    mime,
                    duration,
                    language,
                    fp,
                    self.settings.kind,
                    config["provider_url"],
                    self.settings.model,
                    self.settings.engine,
                    cloud,
                    now,
                    now,
                ),
            )
        return True

    def status(self, id):
        with self.store.connect() as db:
            row = db.execute("SELECT * FROM audio_drafts WHERE id=?", (id,)).fetchone()
            if not row:
                raise Problem(404, "AUDIO_NOT_FOUND")
            keys = [
                "id",
                "sha256",
                "size",
                "mime",
                "duration",
                "language",
                "provider_fingerprint",
                "provider_kind",
                "provider_url",
                "model",
                "engine",
                "state",
                "attempts",
                "error_code",
                "text",
                "detected_language",
                "created_at",
                "updated_at",
            ]
            result = {k: row[k] for k in keys}
            parameters = db.execute(
                "SELECT parameters_json FROM stt_configurations WHERE fingerprint=?",
                (row["provider_fingerprint"],),
            ).fetchone()
            result["parameters"] = json.loads(parameters[0]) if parameters else {}
            if row["provider_fingerprint"] != self.settings.fingerprint and row["state"] not in {
                "READY",
                "NO_SPEECH",
            }:
                result.update(state="ACTION_REQUIRED", error_code="PROVIDER_CHANGED")
            return result

    def delete(self, id):
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            row = db.execute("SELECT filename FROM audio_drafts WHERE id=?", (id,)).fetchone()
            db.execute("INSERT OR IGNORE INTO audio_tombstones VALUES (?,?)", (id, self.clock()))
            db.execute("DELETE FROM audio_drafts WHERE id=?", (id,))
        if row:
            (self.root / row["filename"]).unlink(missing_ok=True)

    def retry(self, id, fp, cloud):
        self.consent(fp, cloud)
        config = self.configuration()
        now = self.clock()
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            row = db.execute("SELECT * FROM audio_drafts WHERE id=?", (id,)).fetchone()
            if not row:
                raise Problem(404, "AUDIO_NOT_FOUND")
            if row["state"] in {"READY", "NO_SPEECH"}:
                return
            if row["state"] == "RUNNING" and row["lease_until"] > now:
                raise Problem(409, "STT_RUNNING")
            if row["attempts"] >= 4 or now - row["updated_at"] < 60:
                raise Problem(429, "STT_LIMIT_OR_COOLDOWN")
            db.execute(
                "INSERT OR IGNORE INTO stt_configurations VALUES (?,?)",
                (fp, json.dumps(self.settings.parameters(), sort_keys=True)),
            )
            db.execute(
                """UPDATE audio_drafts SET provider_fingerprint=?,provider_kind=?,provider_url=?,
                       model=?,engine=?,cloud_consent=?,
                       state='QUEUED',cycle_attempts=0,next_attempt_at=0,error_code='',
                       updated_at=? WHERE id=?""",
                (
                    fp,
                    self.settings.kind,
                    config["provider_url"],
                    self.settings.model,
                    self.settings.engine,
                    cloud,
                    now,
                    id,
                ),
            )

    def claim(self):
        if not self.settings.available:
            return None
        now = self.clock()
        day = int(now // 86400) * 86400
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            for row in db.execute(
                "SELECT * FROM audio_drafts WHERE state='RUNNING' AND lease_until<=?", (now,)
            ).fetchall():
                db.execute(
                    "UPDATE stt_runs SET "
                    "state='INTERRUPTED',finished_at=?,error_code='INTERRUPTED' WHERE id=?",
                    (now, row["lease_token"]),
                )
                db.execute(
                    "UPDATE audio_drafts SET state=?,error_code='INTERRUPTED' WHERE id=?",
                    (
                        "RETRY_WAIT"
                        if row["cycle_attempts"] < self.settings.max_attempts
                        and row["attempts"] < 4
                        else "ACTION_REQUIRED",
                        row["id"],
                    ),
                )
            slot = db.execute("SELECT * FROM stt_worker_slot WHERE id=1").fetchone()
            if slot and slot["until_at"] > now:
                return None
            used = db.execute("SELECT attempts FROM stt_daily_usage WHERE day=?", (day,)).fetchone()
            if used and used[0] >= self.settings.daily_limit:
                return None
            rows = db.execute(
                "SELECT * FROM audio_drafts WHERE state IN ('QUEUED','RETRY_WAIT') AND "
                "next_attempt_at<=? ORDER BY created_at,id",
                (now,),
            ).fetchall()
            for row in rows:
                if row["provider_fingerprint"] != self.settings.fingerprint or (
                    self.settings.kind == "cloud" and not row["cloud_consent"]
                ):
                    db.execute(
                        "UPDATE audio_drafts SET "
                        "state='ACTION_REQUIRED',error_code='PROVIDER_CHANGED' WHERE id=?",
                        (row["id"],),
                    )
                    continue
                if row["attempts"] >= 4 or row["cycle_attempts"] >= self.settings.max_attempts:
                    continue
                token = str(uuid4())
                until = now + self.settings.timeout + 15
                db.execute(
                    "UPDATE audio_drafts SET "
                    "state='RUNNING',attempts=attempts+1,cycle_attempts=cycle_attempts+1,"
                    "lease_token=?,lease_until=?,updated_at=? WHERE id=?",
                    (token, until, now, row["id"]),
                )
                db.execute("INSERT OR REPLACE INTO stt_worker_slot VALUES (1,?,?)", (token, until))
                db.execute(
                    "INSERT INTO stt_daily_usage VALUES (?,1) ON CONFLICT(day) DO UPDATE "
                    "SET attempts=attempts+1",
                    (day,),
                )
                db.execute(
                    "INSERT INTO stt_runs "
                    "(id,audio_id,provider_fingerprint,model,engine,started_at,state) "
                    "VALUES (?,?,?,?,?,?,'RUNNING')",
                    (
                        token,
                        row["id"],
                        row["provider_fingerprint"],
                        row["model"],
                        row["engine"],
                        now,
                    ),
                )
                return {**dict(row), "lease_token": token, "lease_until": until}
        return None

    def finish(self, job, result=None, error=""):
        now = self.clock()
        with self.store.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            row = db.execute("SELECT * FROM audio_drafts WHERE id=?", (job["id"],)).fetchone()
            valid = (
                row
                and row["state"] == "RUNNING"
                and row["lease_token"] == job["lease_token"]
                and row["lease_until"] > now
            )
            if valid and (
                not self.settings.available
                or row["provider_fingerprint"] != self.settings.fingerprint
            ):
                error = "PROVIDER_CHANGED"
            if valid:
                if error:
                    retry = (
                        error in TEMPORARY
                        and row["cycle_attempts"] < self.settings.max_attempts
                        and row["attempts"] < 4
                    )
                    state = "RETRY_WAIT" if retry else "ACTION_REQUIRED"
                    db.execute(
                        "UPDATE audio_drafts SET "
                        "state=?,error_code=?,next_attempt_at=?,updated_at=? WHERE id=?",
                        (state, error, now + min(3600, 30 * 2 ** row["attempts"]), now, row["id"]),
                    )
                else:
                    text = result.text
                    if not isinstance(text, str) or len(text) > 20000 or "\x00" in text:
                        raise ValueError("Invalid transcript")
                    state = "READY" if text.strip() else "NO_SPEECH"
                    db.execute(
                        "UPDATE audio_drafts SET "
                        "state=?,text=?,detected_language=?,error_code='',updated_at=? WHERE "
                        "id=?",
                        (state, text, result.language[:20], now, row["id"]),
                    )
                db.execute(
                    "UPDATE stt_runs SET state=?,error_code=?,finished_at=? WHERE id=?",
                    (state, error, now, job["lease_token"]),
                )
            db.execute("DELETE FROM stt_worker_slot WHERE token=?", (job["lease_token"],))
