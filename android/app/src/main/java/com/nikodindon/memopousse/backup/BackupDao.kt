package com.nikodindon.memopousse.backup

import androidx.room.Dao
import androidx.room.Query
import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.proposals.CardProvenance

@Dao
interface BackupDao {
    @Query("SELECT p.* FROM review_card_provenance p JOIN review_cards c ON c.id=p.cardId JOIN captures s ON s.id=c.captureId WHERE s.deleted=0 ORDER BY p.cardId LIMIT :limit")
    suspend fun provenance(limit: Int): List<CardProvenance>
    @Query("SELECT * FROM review_card_provenance WHERE cardId IN (:ids)") suspend fun findProvenance(ids: List<String>): List<CardProvenance>
    @Query("SELECT * FROM review_card_provenance WHERE proposalId IN (:ids)") suspend fun findAcceptedProposals(ids: List<String>): List<CardProvenance>

    @Query("SELECT COALESCE(SUM(LENGTH(CAST(p.evidence AS BLOB))+LENGTH(CAST(p.model AS BLOB))+LENGTH(CAST(p.promptVersion AS BLOB))),0) FROM review_card_provenance p JOIN review_cards c ON c.id=p.cardId JOIN captures s ON c.captureId=s.id WHERE s.deleted=0")
    suspend fun provenanceBytes(): Long
    @Query("SELECT COALESCE(SUM(LENGTH(CAST(evidence AS BLOB))+LENGTH(CAST(model AS BLOB))+LENGTH(CAST(promptVersion AS BLOB))),0) FROM review_card_provenance WHERE cardId IN (:ids)")
    suspend fun matchingProvenanceBytes(ids: List<String>): Long
    // Refuse oversized text before Room materializes a large list of strings.
    @Query("SELECT COALESCE(SUM(n),0) FROM (SELECT LENGTH(CAST(originalText AS BLOB)) AS n FROM captures WHERE deleted=0 ORDER BY id LIMIT :limit)")
    suspend fun captureTextBytes(limit: Int): Long
    @Query("SELECT COALESCE(SUM(n),0) FROM (SELECT LENGTH(CAST(c.question AS BLOB))+LENGTH(CAST(c.answer AS BLOB)) AS n FROM review_cards c JOIN captures s ON c.captureId=s.id WHERE s.deleted=0 ORDER BY c.id LIMIT :limit)")
    suspend fun cardTextBytes(limit: Int): Long
    @Query("SELECT COALESCE(SUM(n),0) FROM (SELECT LENGTH(CAST(e.question AS BLOB))+LENGTH(CAST(e.answer AS BLOB)) AS n FROM review_events e JOIN review_cards c ON e.cardId=c.id JOIN captures s ON c.captureId=s.id WHERE s.deleted=0 ORDER BY e.id LIMIT :limit)")
    suspend fun eventTextBytes(limit: Int): Long
    @Query("SELECT COALESCE(SUM(LENGTH(CAST(originalText AS BLOB))),0) FROM captures WHERE id IN (:ids)")
    suspend fun matchingCaptureBytes(ids: List<String>): Long
    @Query("SELECT COALESCE(SUM(LENGTH(CAST(question AS BLOB))+LENGTH(CAST(answer AS BLOB))),0) FROM review_cards WHERE id IN (:ids)")
    suspend fun matchingCardBytes(ids: List<String>): Long
    @Query("SELECT COALESCE(SUM(n),0) FROM (SELECT LENGTH(CAST(question AS BLOB))+LENGTH(CAST(answer AS BLOB)) AS n FROM review_events WHERE cardId IN (:ids) ORDER BY sequence LIMIT :limit)")
    suspend fun relatedEventBytes(ids: List<String>, limit: Int): Long
    @Query("SELECT * FROM captures WHERE deleted=0 ORDER BY id LIMIT :limit") suspend fun captures(limit: Int): List<RawCapture>
    @Query("SELECT c.* FROM review_cards c JOIN captures s ON c.captureId=s.id WHERE s.deleted=0 ORDER BY c.id LIMIT :limit") suspend fun cards(limit: Int): List<ReviewCard>
    @Query("SELECT * FROM review_sessions LIMIT :limit") suspend fun sessions(limit: Int): List<ReviewSession>
    @Query("SELECT t.* FROM review_steps t JOIN review_cards c ON t.cardId=c.id JOIN captures s ON c.captureId=s.id WHERE s.deleted=0 ORDER BY t.id LIMIT :limit") suspend fun steps(limit: Int): List<ReviewStep>
    @Query("SELECT e.* FROM review_events e JOIN review_cards c ON e.cardId=c.id JOIN captures s ON c.captureId=s.id WHERE s.deleted=0 ORDER BY e.id LIMIT :limit") suspend fun events(limit: Int): List<ReviewEvent>
    @Query("SELECT * FROM captures WHERE id IN (:ids)") suspend fun findCaptures(ids: List<String>): List<RawCapture>
    @Query("SELECT * FROM review_cards WHERE id IN (:ids)") suspend fun findCards(ids: List<String>): List<ReviewCard>
    @Query("SELECT * FROM review_sessions WHERE id IN (:ids)") suspend fun findSessions(ids: List<String>): List<ReviewSession>
    @Query("SELECT * FROM review_steps WHERE id IN (:ids)") suspend fun findSteps(ids: List<String>): List<ReviewStep>
    @Query("SELECT * FROM review_events WHERE id IN (:ids)") suspend fun findEvents(ids: List<String>): List<ReviewEvent>
    @Query("SELECT * FROM review_events WHERE cardId IN (:ids) ORDER BY sequence LIMIT :limit") suspend fun cardEvents(ids: List<String>, limit: Int): List<ReviewEvent>
    @Query("SELECT * FROM review_steps WHERE sessionId IN (:ids) LIMIT :limit") suspend fun sessionSteps(ids: List<String>, limit: Int): List<ReviewStep>
}
