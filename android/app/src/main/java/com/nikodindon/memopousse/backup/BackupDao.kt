package com.nikodindon.memopousse.backup

import androidx.room.Dao
import androidx.room.Query
import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.review.*

@Dao
interface BackupDao {
    @Query("SELECT * FROM captures WHERE deleted=0 LIMIT :limit") suspend fun captures(limit: Int): List<RawCapture>
    @Query("SELECT c.* FROM review_cards c JOIN captures s ON c.captureId=s.id WHERE s.deleted=0 LIMIT :limit") suspend fun cards(limit: Int): List<ReviewCard>
    @Query("SELECT * FROM review_sessions LIMIT :limit") suspend fun sessions(limit: Int): List<ReviewSession>
    @Query("SELECT t.* FROM review_steps t JOIN review_cards c ON t.cardId=c.id JOIN captures s ON c.captureId=s.id WHERE s.deleted=0 LIMIT :limit") suspend fun steps(limit: Int): List<ReviewStep>
    @Query("SELECT e.* FROM review_events e JOIN review_cards c ON e.cardId=c.id JOIN captures s ON c.captureId=s.id WHERE s.deleted=0 LIMIT :limit") suspend fun events(limit: Int): List<ReviewEvent>
    @Query("SELECT * FROM captures WHERE id IN (:ids)") suspend fun findCaptures(ids: List<String>): List<RawCapture>
    @Query("SELECT * FROM review_cards WHERE id IN (:ids)") suspend fun findCards(ids: List<String>): List<ReviewCard>
    @Query("SELECT * FROM review_sessions WHERE id IN (:ids)") suspend fun findSessions(ids: List<String>): List<ReviewSession>
    @Query("SELECT * FROM review_steps WHERE id IN (:ids)") suspend fun findSteps(ids: List<String>): List<ReviewStep>
    @Query("SELECT * FROM review_events WHERE id IN (:ids)") suspend fun findEvents(ids: List<String>): List<ReviewEvent>
    @Query("SELECT * FROM review_events WHERE cardId IN (:ids) ORDER BY sequence LIMIT :limit") suspend fun cardEvents(ids: List<String>, limit: Int): List<ReviewEvent>
    @Query("SELECT * FROM review_steps WHERE sessionId IN (:ids) LIMIT :limit") suspend fun sessionSteps(ids: List<String>, limit: Int): List<ReviewStep>
}
