package com.nikodindon.memopousse.review

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ReviewDao {
    @Query("SELECT * FROM captures WHERE id=:id AND deleted=0")
    fun source(id: String): Flow<com.nikodindon.memopousse.data.RawCapture?>
    @Insert suspend fun insertCard(card: ReviewCard)
    @Update suspend fun updateCard(card: ReviewCard)
    @Query("UPDATE review_steps SET state='SKIPPED',revealed=0 WHERE cardId=:id AND state='PENDING'")
    suspend fun skipCardSteps(id: String)
    @Query("SELECT * FROM review_cards WHERE id=:id") suspend fun card(id: String): ReviewCard?
    @Query("SELECT * FROM review_cards WHERE id=:id") fun observeCard(id: String): Flow<ReviewCard?>
    @Query("DELETE FROM review_cards WHERE id=:id") suspend fun deleteCard(id: String)

    @Query("""SELECT c.*, e.rating AS lastRating, e.cardRevision AS lastReviewedRevision,
        (SELECT COUNT(*) FROM review_events n WHERE n.cardId=c.id) AS reviews
        FROM review_cards c JOIN captures source ON source.id=c.captureId AND source.deleted=0
        LEFT JOIN review_events e ON e.id=(SELECT id FROM review_events WHERE cardId=c.id ORDER BY sequence DESC LIMIT 1)
        WHERE (instr(lower(c.question),lower(:search))>0 OR instr(lower(c.answer),lower(:search))>0)
        ORDER BY c.createdAt DESC,c.id LIMIT :limit""")
    fun cards(search: String, limit: Int): Flow<List<CardSummary>>

    @Query("""SELECT COUNT(*) FROM review_cards c JOIN captures s ON s.id=c.captureId
        WHERE s.deleted=0 AND (instr(lower(c.question),lower(:search))>0 OR instr(lower(c.answer),lower(:search))>0)""")
    fun count(search: String): Flow<Int>

    @Query("SELECT * FROM review_events WHERE cardId=:id ORDER BY sequence DESC LIMIT :limit")
    fun history(id: String, limit: Int): Flow<List<ReviewEvent>>

    @Query("""SELECT COUNT(*) AS total,
        COALESCE(SUM(CASE WHEN e.id IS NULL THEN 1 ELSE 0 END),0) AS neverReviewed,
        COALESCE(SUM(CASE WHEN e.cardRevision=c.revision AND e.rating IN (1,2) THEN 1 ELSE 0 END),0) AS difficult,
        COALESCE(SUM(CASE WHEN e.cardRevision=c.revision AND e.rating IN (3,4) THEN 1 ELSE 0 END),0) AS positive,
        (SELECT COUNT(*) FROM review_events) AS events,
        (SELECT COUNT(*) FROM review_events WHERE occurredAt>=:dayStart AND occurredAt<:dayEnd) AS today
        FROM review_cards c JOIN captures s ON s.id=c.captureId AND s.deleted=0
        LEFT JOIN review_events e ON e.id=(SELECT id FROM review_events WHERE cardId=c.id ORDER BY sequence DESC LIMIT 1)""")
    fun statistics(dayStart: Long, dayEnd: Long): Flow<ReviewStatistics>

    @Query("""SELECT c.* FROM review_cards c JOIN captures s ON s.id=c.captureId AND s.deleted=0
        LEFT JOIN review_events e ON e.id=(SELECT id FROM review_events WHERE cardId=c.id ORDER BY sequence DESC LIMIT 1)
        WHERE :difficult=0 OR (e.cardRevision=c.revision AND e.rating IN (1,2)) ORDER BY c.createdAt,c.id""")
    suspend fun candidates(difficult: Boolean): List<ReviewCard>
    @Insert suspend fun insertSession(session: ReviewSession)
    @Insert suspend fun insertSteps(steps: List<ReviewStep>)
    @Query("SELECT * FROM review_sessions WHERE state='ACTIVE' ORDER BY createdAt DESC,id LIMIT 1")
    suspend fun active(): ReviewSession?
    @Query("SELECT * FROM review_sessions WHERE state='ACTIVE' ORDER BY createdAt DESC,id LIMIT 1")
    fun observeActive(): Flow<ReviewSession?>
    @Query("SELECT * FROM review_sessions WHERE id=:id") suspend fun session(id: String): ReviewSession?
    @Query("SELECT * FROM review_sessions WHERE id=:id") fun observeSession(id: String): Flow<ReviewSession?>
    @Update suspend fun updateSession(session: ReviewSession)
    @Query("SELECT * FROM review_steps WHERE id=:id") suspend fun step(id: String): ReviewStep?
    @Query("SELECT * FROM review_steps WHERE sessionId=:id AND state='PENDING' ORDER BY position LIMIT 1") suspend fun next(id: String): ReviewStep?
    @Update suspend fun updateStep(step: ReviewStep)
    @Query("""SELECT step.*,c.question,c.answer FROM review_steps step
        JOIN review_cards c ON c.id=step.cardId JOIN captures s ON s.id=c.captureId AND s.deleted=0
        JOIN review_sessions session ON session.id=step.sessionId AND session.state='ACTIVE'
        WHERE step.sessionId=:id AND step.state='PENDING' ORDER BY step.position LIMIT 1""")
    fun question(id: String): Flow<ReviewQuestion?>
    @Query("SELECT * FROM review_events WHERE id=:id") suspend fun event(id: String): ReviewEvent?
    @Query("SELECT COALESCE(MAX(sequence),0)+1 FROM review_events") suspend fun nextSequence(): Long
    @Insert suspend fun insertEvent(event: ReviewEvent)
    @Query("""SELECT (SELECT COUNT(*) FROM review_steps WHERE sessionId=:id) AS total,
        (SELECT COUNT(*) FROM review_steps WHERE sessionId=:id AND state='PENDING') AS pending,
        COALESCE(SUM(CASE WHEN rating=1 THEN 1 ELSE 0 END),0) AS again,
        COALESCE(SUM(CASE WHEN rating=2 THEN 1 ELSE 0 END),0) AS hard,
        COALESCE(SUM(CASE WHEN rating=3 THEN 1 ELSE 0 END),0) AS good,
        COALESCE(SUM(CASE WHEN rating=4 THEN 1 ELSE 0 END),0) AS easy FROM review_events WHERE sessionId=:id""")
    fun progress(id: String): Flow<SessionProgress>
}
