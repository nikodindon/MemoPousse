package com.nikodindon.memopousse.review.scheduling

import androidx.room.*
import com.nikodindon.memopousse.review.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduleDao {
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(row: ReviewSchedule)
    @Update suspend fun update(row: ReviewSchedule)
    @Query("DELETE FROM review_schedules WHERE cardId=:id") suspend fun invalidate(id: String)
    @Query("SELECT * FROM review_schedules WHERE cardId=:id") suspend fun get(id: String): ReviewSchedule?
    @Query("""SELECT * FROM review_events WHERE cardId=:id AND cardRevision=:revision
        AND sequence>:after ORDER BY sequence,id LIMIT :limit""")
    suspend fun events(id: String, revision: Long, after: Long, limit: Int): List<ReviewEvent>
    @Query("""SELECT * FROM review_events WHERE cardId=:id AND cardRevision=:revision
        ORDER BY sequence DESC,id DESC LIMIT 1""")
    suspend fun latest(id: String, revision: Long): ReviewEvent?
    // Only one bounded batch is loaded; the next transaction may resume this very card.
    @Query("""SELECT c.* FROM review_cards c JOIN captures source ON source.id=c.captureId AND source.deleted=0
        LEFT JOIN review_schedules s ON s.cardId=c.id
        WHERE s.cardId IS NULL OR s.cardRevision!=c.revision OR s.fingerprint!=:fingerprint OR s.status!='READY' OR s.phase NOT IN ('NEW','LEARNING','RELEARNING','REVIEW')
        OR s.lastEventId!=COALESCE((SELECT id FROM review_events WHERE cardId=c.id AND cardRevision=c.revision ORDER BY sequence DESC,id DESC LIMIT 1),'')
        ORDER BY c.id LIMIT :limit""")
    suspend fun pending(fingerprint: String, limit: Int): List<ReviewCard>
    @Query("""SELECT COUNT(*) FROM review_cards c JOIN captures source ON source.id=c.captureId AND source.deleted=0
        LEFT JOIN review_schedules s ON s.cardId=c.id
        WHERE s.cardId IS NULL OR s.cardRevision!=c.revision OR s.fingerprint!=:fingerprint OR s.status!='READY' OR s.phase NOT IN ('NEW','LEARNING','RELEARNING','REVIEW')
        OR s.lastEventId!=COALESCE((SELECT id FROM review_events WHERE cardId=c.id AND cardRevision=c.revision ORDER BY sequence DESC,id DESC LIMIT 1),'')""")
    fun observePending(fingerprint: String): Flow<Int>
    @Query("""SELECT
        COALESCE(SUM(CASE WHEN s.cardId IS NULL OR s.cardRevision!=c.revision OR s.fingerprint!=:fingerprint OR s.status!='READY' OR s.phase NOT IN ('NEW','LEARNING','RELEARNING','REVIEW') OR s.lastEventId!=COALESCE((SELECT id FROM review_events WHERE cardId=c.id AND cardRevision=c.revision ORDER BY sequence DESC,id DESC LIMIT 1),'') THEN 1 ELSE 0 END),0) AS pending,
        COALESCE(SUM(CASE WHEN s.status='READY' AND s.phase IN ('NEW','LEARNING','RELEARNING','REVIEW') AND s.lastEventId=COALESCE((SELECT id FROM review_events WHERE cardId=c.id AND cardRevision=c.revision ORDER BY sequence DESC,id DESC LIMIT 1),'') AND s.cardRevision=c.revision AND s.fingerprint=:fingerprint AND s.phase='NEW' THEN 1 ELSE 0 END),0) AS newCards,
        COALESCE(SUM(CASE WHEN s.status='READY' AND s.phase IN ('NEW','LEARNING','RELEARNING','REVIEW') AND s.lastEventId=COALESCE((SELECT id FROM review_events WHERE cardId=c.id AND cardRevision=c.revision ORDER BY sequence DESC,id DESC LIMIT 1),'') AND s.cardRevision=c.revision AND s.fingerprint=:fingerprint AND s.phase!='NEW' AND s.due<=:at THEN 1 ELSE 0 END),0) AS due,
        COALESCE(SUM(CASE WHEN s.status='READY' AND s.phase IN ('NEW','LEARNING','RELEARNING','REVIEW') AND s.lastEventId=COALESCE((SELECT id FROM review_events WHERE cardId=c.id AND cardRevision=c.revision ORDER BY sequence DESC,id DESC LIMIT 1),'') AND s.cardRevision=c.revision AND s.fingerprint=:fingerprint AND s.phase='LEARNING' THEN 1 ELSE 0 END),0) AS learning,
        COALESCE(SUM(CASE WHEN s.status='READY' AND s.phase IN ('NEW','LEARNING','RELEARNING','REVIEW') AND s.lastEventId=COALESCE((SELECT id FROM review_events WHERE cardId=c.id AND cardRevision=c.revision ORDER BY sequence DESC,id DESC LIMIT 1),'') AND s.cardRevision=c.revision AND s.fingerprint=:fingerprint AND s.phase='RELEARNING' THEN 1 ELSE 0 END),0) AS relearning
        FROM review_cards c JOIN captures source ON source.id=c.captureId AND source.deleted=0
        LEFT JOIN review_schedules s ON s.cardId=c.id""")
    suspend fun counts(fingerprint: String, at: Long): ScheduleCounts
    @Query("""SELECT s.* FROM review_schedules s JOIN review_cards c ON c.id=s.cardId AND c.revision=s.cardRevision
        JOIN captures source ON source.id=c.captureId AND source.deleted=0
        WHERE s.status='READY' AND s.phase IN ('NEW','LEARNING','RELEARNING','REVIEW') AND s.lastEventId=COALESCE((SELECT id FROM review_events WHERE cardId=c.id AND cardRevision=c.revision ORDER BY sequence DESC,id DESC LIMIT 1),'') AND s.fingerprint=:fingerprint AND s.phase!='NEW'
        ORDER BY s.due,s.cardId LIMIT :limit""")
    suspend fun upcoming(fingerprint: String, limit: Int): List<ReviewSchedule>
}
