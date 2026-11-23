package com.nikodindon.memopousse.review.daily

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteQuery
import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.review.scheduling.ReviewSchedule
import kotlinx.coroutines.flow.Flow

// One indexed latest-event lookup per card; no history or full library loaded into Kotlin.
internal const val DAILY_JOIN = """ FROM review_cards c JOIN captures source ON source.id=c.captureId AND source.deleted=0
    LEFT JOIN review_schedules s ON s.cardId=c.id
    LEFT JOIN review_events e ON e.id=(SELECT id FROM review_events WHERE cardId=c.id AND cardRevision=c.revision ORDER BY sequence DESC,id DESC LIMIT 1) """
internal const val CURRENT_PLAN = """ (s.cardId IS NOT NULL AND s.status='READY' AND s.cardRevision=c.revision
    AND s.fingerprint=:fingerprint AND s.lastEventId=COALESCE(e.id,'') AND s.phase IN ('NEW','LEARNING','RELEARNING','REVIEW')) """

@Dao
interface DailyDao {
    @RawQuery(observedEntities = [RawCapture::class, ReviewCard::class, ReviewSchedule::class, ReviewEvent::class])
    fun changes(query: SupportSQLiteQuery): Flow<Int>

    @Query("SELECT COUNT(*) AS total, " +
        "COALESCE(SUM(CASE WHEN " + CURRENT_PLAN + " THEN 0 ELSE 1 END),0) AS pending, " +
        "COALESCE(SUM(CASE WHEN " + CURRENT_PLAN + " AND s.phase!='NEW' AND s.due<=:at THEN 1 ELSE 0 END),0) AS due, " +
        "COALESCE(SUM(CASE WHEN " + CURRENT_PLAN + " AND s.phase!='NEW' AND s.due<:dayStart AND s.due<=:at THEN 1 ELSE 0 END),0) AS overdue, " +
        "COALESCE(SUM(CASE WHEN " + CURRENT_PLAN + " AND s.phase='NEW' THEN 1 ELSE 0 END),0) AS newCards, " +
        "COALESCE(SUM(CASE WHEN " + CURRENT_PLAN + " AND s.phase='LEARNING' THEN 1 ELSE 0 END),0) AS learning, " +
        "COALESCE(SUM(CASE WHEN " + CURRENT_PLAN + " AND s.phase='RELEARNING' THEN 1 ELSE 0 END),0) AS relearning, " +
        "COALESCE(SUM(CASE WHEN " + CURRENT_PLAN + " AND s.phase!='NEW' AND s.due>:at THEN 1 ELSE 0 END),0) AS future " + DAILY_JOIN)
    suspend fun counts(fingerprint: String, at: Long, dayStart: Long): DailyCounts

    @Query("SELECT COUNT(*) " + DAILY_JOIN + " WHERE NOT " + CURRENT_PLAN)
    suspend fun pendingCount(fingerprint: String): Int

    @Query("SELECT c.id,c.revision " + DAILY_JOIN + " WHERE " + CURRENT_PLAN + " AND s.phase!='NEW' AND s.due<=:at " +
        "ORDER BY CASE s.phase WHEN 'RELEARNING' THEN 0 WHEN 'LEARNING' THEN 1 ELSE 2 END,s.due,c.id LIMIT :limit")
    suspend fun dueCards(fingerprint: String, at: Long, limit: Int): List<DailyCandidate>

    @Query("SELECT c.id,c.revision " + DAILY_JOIN + " WHERE " + CURRENT_PLAN + " AND s.phase='NEW' ORDER BY c.createdAt,c.id LIMIT :limit")
    suspend fun newCards(fingerprint: String, limit: Int): List<DailyCandidate>

    @Query("SELECT CASE WHEN s.due<:todayEnd THEN 0 WHEN s.due<:tomorrowEnd THEN 1 WHEN s.due<:weekEnd THEN 2 ELSE 3 END AS bucket, " +
        "COUNT(*) AS cards, MIN(s.due) AS nextDue " + DAILY_JOIN + " WHERE " + CURRENT_PLAN + " AND s.phase!='NEW' AND s.due>:at GROUP BY bucket ORDER BY bucket")
    suspend fun future(fingerprint: String, at: Long, todayEnd: Long, tomorrowEnd: Long, weekEnd: Long): List<FutureBucket>
}
