package com.nikodindon.memopousse.data

import androidx.room.*
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.proposals.*
import com.nikodindon.memopousse.audio.AudioDraft
import com.nikodindon.memopousse.audio.AudioDao
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "captures")
data class RawCapture(
    @PrimaryKey val id: String,
    val originalText: String,
    val createdAt: Long,
    val language: String = "fr",
    val processingStatus: String = "saved",
    @ColumnInfo(defaultValue = "'LOCAL_ONLY'") val syncState: String = "LOCAL_ONLY",
    @ColumnInfo(defaultValue = "''") val serverUrl: String = "",
    @ColumnInfo(defaultValue = "1") val remoteRevision: Int = 1,
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
)

@Entity(tableName = "sync_outbox", foreignKeys = [ForeignKey(
    entity = RawCapture::class, parentColumns = ["id"], childColumns = ["captureId"],
    onDelete = ForeignKey.CASCADE,
)])
data class OutboxOperation(
    @PrimaryKey val captureId: String,
    val operationId: String,
    val kind: String,
    val serverUrl: String,
    val createdAt: Long,
    val attempts: Int = 0,
    val nextAttemptAt: Long = 0,
    val lastError: String = "",
)

@Entity(tableName = "sync_config")
data class SyncConfig(
    @PrimaryKey val id: Int = 1,
    val url: String = "",
    val encryptedToken: String = "",
    val enabled: Boolean = false,
    val epoch: String = "",
    val lastSuccess: Long = 0,
    val lastError: String = "",
)

@Dao
interface CaptureDao {
    @Query("SELECT * FROM captures WHERE deleted=0 ORDER BY createdAt DESC, id")
    fun observeAll(): Flow<List<RawCapture>>
    @Query("SELECT * FROM captures WHERE id=:id")
    suspend fun find(id: String): RawCapture?
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(capture: RawCapture)
    @Update suspend fun updateRow(capture: RawCapture)
    @Query("DELETE FROM review_cards WHERE captureId=:id")
    suspend fun deleteDependentCards(id: String)
    @Query("DELETE FROM card_proposal_drafts WHERE captureId=:id") suspend fun deleteProposals(id: String)
    @Query("DELETE FROM card_generation_requests WHERE captureId=:id") suspend fun deleteCardRequests(id: String)
    @Transaction suspend fun update(capture: RawCapture) {
        if (capture.deleted) { deleteProposals(capture.id); deleteCardRequests(capture.id); deleteDependentCards(capture.id) }
        updateRow(capture)
    }
    @Query("DELETE FROM captures WHERE id=:id")
    suspend fun delete(id: String)
    @Query("SELECT * FROM captures WHERE deleted=0 AND serverUrl=''")
    suspend fun localOnly(): List<RawCapture>
    @Query("SELECT * FROM sync_config WHERE id=1")
    fun observeConfig(): Flow<SyncConfig?>
    @Query("SELECT * FROM sync_config WHERE id=1")
    suspend fun config(): SyncConfig?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun configure(config: SyncConfig)
    @Query("SELECT * FROM sync_outbox ORDER BY createdAt, captureId")
    fun observeOutbox(): Flow<List<OutboxOperation>>
    @Query("SELECT * FROM sync_outbox ORDER BY createdAt, captureId")
    suspend fun operations(): List<OutboxOperation>
    @Query("SELECT * FROM sync_outbox WHERE captureId=:id")
    suspend fun operation(id: String): OutboxOperation?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(operation: OutboxOperation)
    @Query("DELETE FROM sync_outbox WHERE captureId=:id")
    suspend fun acknowledge(id: String)
}

@Database(entities = [RawCapture::class, OutboxOperation::class, SyncConfig::class, AudioDraft::class, ReviewCard::class, ReviewSession::class, ReviewStep::class, ReviewEvent::class, CardProvenance::class, ProposalDraft::class, LocalCardRequest::class, com.nikodindon.memopousse.review.scheduling.ReviewSchedule::class, com.nikodindon.memopousse.reminders.ReminderActivation::class, com.nikodindon.memopousse.reminders.ReminderAttempt::class], version = 8, exportSchema = true)
abstract class CaptureDatabase : RoomDatabase() {
    abstract fun captures(): CaptureDao
    abstract fun audios(): AudioDao
    abstract fun reviews(): ReviewDao
    abstract fun proposals(): ProposalDao
    abstract fun backups(): com.nikodindon.memopousse.backup.BackupDao

    abstract fun daily(): com.nikodindon.memopousse.review.daily.DailyDao
    abstract fun schedules(): com.nikodindon.memopousse.review.scheduling.ScheduleDao

    abstract fun reminders(): com.nikodindon.memopousse.reminders.ReminderLedger

    companion object {
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS reminder_activation (id INTEGER NOT NULL PRIMARY KEY, enabled INTEGER NOT NULL, generation INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS reminder_attempts (id TEXT NOT NULL PRIMARY KEY, reservedAt INTEGER NOT NULL, localDay TEXT NOT NULL, zone TEXT NOT NULL, policy TEXT NOT NULL, generation INTEGER NOT NULL, state TEXT NOT NULL, consumedAt INTEGER, publishedAt INTEGER, outcome TEXT NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_reminder_attempts_localDay ON reminder_attempts(localDay)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reminder_attempts_reservedAt ON reminder_attempts(reservedAt)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS review_schedules (cardId TEXT NOT NULL PRIMARY KEY, cardRevision INTEGER NOT NULL, algorithm TEXT NOT NULL, policy TEXT NOT NULL, fingerprint TEXT NOT NULL, status TEXT NOT NULL, phase TEXT NOT NULL, step INTEGER, stability REAL, difficulty REAL, lastReview INTEGER, due INTEGER, lastSequence INTEGER NOT NULL, lastEventId TEXT NOT NULL, clockRegressions INTEGER NOT NULL, FOREIGN KEY(cardId) REFERENCES review_cards(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_review_schedules_status_phase_due ON review_schedules(status,phase,due)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_review_schedules_fingerprint ON review_schedules(fingerprint)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_review_events_cardId_cardRevision_sequence ON review_events(cardId,cardRevision,sequence)")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS review_card_provenance (cardId TEXT NOT NULL PRIMARY KEY, proposalId TEXT NOT NULL, requestId TEXT NOT NULL, resultId TEXT NOT NULL, resultRevision INTEGER NOT NULL, sourceRevision INTEGER NOT NULL, sourceHash TEXT NOT NULL, knowledgeHash TEXT NOT NULL, extractionJobId TEXT NOT NULL, extractionRunId TEXT NOT NULL, extractionFingerprint TEXT NOT NULL, providerFingerprint TEXT NOT NULL, model TEXT NOT NULL, promptVersion TEXT NOT NULL, schemaVersion INTEGER NOT NULL, evidence TEXT NOT NULL, sourceStart INTEGER NOT NULL, sourceEnd INTEGER NOT NULL, acceptedAt INTEGER NOT NULL, humanModified INTEGER NOT NULL, providerKind TEXT NOT NULL, FOREIGN KEY(cardId) REFERENCES review_cards(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_review_card_provenance_proposalId ON review_card_provenance(proposalId)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS card_generation_requests (
                    id TEXT NOT NULL PRIMARY KEY, captureId TEXT NOT NULL, resultId TEXT NOT NULL,
                    resultRevision INTEGER NOT NULL, sourceRevision INTEGER NOT NULL, serverEpoch TEXT NOT NULL,
                    providerFingerprint TEXT NOT NULL, remoteConsent INTEGER NOT NULL, state TEXT NOT NULL, generation INTEGER NOT NULL, newGeneration INTEGER NOT NULL,
                    FOREIGN KEY(captureId) REFERENCES captures(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_card_generation_requests_captureId ON card_generation_requests(captureId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_card_generation_requests_resultId_resultRevision_serverEpoch_generation ON card_generation_requests(resultId,resultRevision,serverEpoch,generation)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS card_proposal_drafts (
                    id TEXT NOT NULL PRIMARY KEY, captureId TEXT NOT NULL, requestId TEXT NOT NULL,
                    serverEpoch TEXT NOT NULL, originalQuestion TEXT NOT NULL, originalAnswer TEXT NOT NULL,
                    question TEXT NOT NULL, answer TEXT NOT NULL, provenance_cardId TEXT NOT NULL, provenance_proposalId TEXT NOT NULL, provenance_requestId TEXT NOT NULL, provenance_resultId TEXT NOT NULL, provenance_resultRevision INTEGER NOT NULL, provenance_sourceRevision INTEGER NOT NULL, provenance_sourceHash TEXT NOT NULL, provenance_knowledgeHash TEXT NOT NULL, provenance_extractionJobId TEXT NOT NULL, provenance_extractionRunId TEXT NOT NULL, provenance_extractionFingerprint TEXT NOT NULL, provenance_providerFingerprint TEXT NOT NULL, provenance_model TEXT NOT NULL, provenance_promptVersion TEXT NOT NULL, provenance_schemaVersion INTEGER NOT NULL, provenance_evidence TEXT NOT NULL, provenance_sourceStart INTEGER NOT NULL, provenance_sourceEnd INTEGER NOT NULL, provenance_acceptedAt INTEGER NOT NULL, provenance_humanModified INTEGER NOT NULL, provenance_providerKind TEXT NOT NULL, decision TEXT NOT NULL, stale INTEGER NOT NULL,
                    FOREIGN KEY(captureId) REFERENCES captures(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_card_proposal_drafts_captureId ON card_proposal_drafts(captureId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_card_proposal_drafts_requestId ON card_proposal_drafts(requestId)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS review_cards (
                    id TEXT NOT NULL PRIMARY KEY, captureId TEXT NOT NULL, question TEXT NOT NULL,
                    answer TEXT NOT NULL, createdAt INTEGER NOT NULL, modifiedAt INTEGER NOT NULL,
                    revision INTEGER NOT NULL, origin TEXT NOT NULL,
                    FOREIGN KEY(captureId) REFERENCES captures(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_review_cards_captureId ON review_cards(captureId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_review_cards_createdAt_id ON review_cards(createdAt,id)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS review_sessions (
                    id TEXT NOT NULL PRIMARY KEY, createdAt INTEGER NOT NULL, state TEXT NOT NULL, finishedAt INTEGER NOT NULL)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_review_sessions_state ON review_sessions(state)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS review_steps (
                    id TEXT NOT NULL PRIMARY KEY, sessionId TEXT NOT NULL, cardId TEXT NOT NULL,
                    position INTEGER NOT NULL, cardRevision INTEGER NOT NULL, revealed INTEGER NOT NULL, state TEXT NOT NULL,
                    FOREIGN KEY(cardId) REFERENCES review_cards(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(sessionId) REFERENCES review_sessions(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_review_steps_cardId ON review_steps(cardId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_review_steps_sessionId_position ON review_steps(sessionId,position)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_review_steps_sessionId_cardId ON review_steps(sessionId,cardId)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS review_events (
                    id TEXT NOT NULL PRIMARY KEY, cardId TEXT NOT NULL, sessionId TEXT NOT NULL,
                    cardRevision INTEGER NOT NULL, occurredAt INTEGER NOT NULL, sequence INTEGER NOT NULL, rating INTEGER NOT NULL,
                    question TEXT NOT NULL, answer TEXT NOT NULL,
                    FOREIGN KEY(cardId) REFERENCES review_cards(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(sessionId) REFERENCES review_sessions(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_review_events_cardId_sequence ON review_events(cardId,sequence)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_review_events_sessionId ON review_events(sessionId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_review_events_occurredAt ON review_events(occurredAt)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE audio_drafts ADD COLUMN requestedLanguage TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE audio_drafts ADD COLUMN detectedLanguage TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE audio_drafts ADD COLUMN languageCorrected INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS audio_drafts (
                    id TEXT NOT NULL PRIMARY KEY, fileName TEXT NOT NULL, createdAt INTEGER NOT NULL,
                    language TEXT NOT NULL, captureId TEXT NOT NULL, state TEXT NOT NULL,
                    durationMs INTEGER NOT NULL, size INTEGER NOT NULL, sha256 TEXT NOT NULL,
                    mime TEXT NOT NULL, serverUrl TEXT NOT NULL, providerFingerprint TEXT NOT NULL,
                    consentHistory TEXT NOT NULL, providerKind TEXT NOT NULL, providerModel TEXT NOT NULL, providerUrl TEXT NOT NULL,
                    cloudConsent INTEGER NOT NULL, retryRequested INTEGER NOT NULL, receivedText TEXT NOT NULL, editedText TEXT NOT NULL,
                    editRevision INTEGER NOT NULL, remoteState TEXT NOT NULL, attempts INTEGER NOT NULL,
                    nextAttemptAt INTEGER NOT NULL, errorCode TEXT NOT NULL, deleted INTEGER NOT NULL)""")
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE captures ADD COLUMN syncState TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE captures ADD COLUMN serverUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE captures ADD COLUMN remoteRevision INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE captures ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("""CREATE TABLE IF NOT EXISTS sync_outbox (
                    captureId TEXT NOT NULL PRIMARY KEY, operationId TEXT NOT NULL,
                    kind TEXT NOT NULL, serverUrl TEXT NOT NULL, createdAt INTEGER NOT NULL,
                    attempts INTEGER NOT NULL, nextAttemptAt INTEGER NOT NULL, lastError TEXT NOT NULL,
                    FOREIGN KEY(captureId) REFERENCES captures(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
                db.execSQL("""CREATE TABLE IF NOT EXISTS sync_config (
                    id INTEGER NOT NULL PRIMARY KEY, url TEXT NOT NULL, encryptedToken TEXT NOT NULL,
                    enabled INTEGER NOT NULL, epoch TEXT NOT NULL, lastSuccess INTEGER NOT NULL,
                    lastError TEXT NOT NULL)""")
            }
        }
    }
}
