package com.nikodindon.memopousse.backup

import androidx.room.withTransaction
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.proposals.CardProvenance

/** Portable whitelisted data only. No scheduler, network client, configuration writes or REPLACE. */
class BackupRepository(private val db: CaptureDatabase) {
    private val dao = db.backups()
    private fun capture(c: RawCapture) = BackupCapture(c.id, c.originalText, c.createdAt, c.language)
    suspend fun snapshot(): BackupPayload = db.withTransaction {
        val textBytes = dao.captureTextBytes(BackupLimits.CAPTURES + 1) +
            dao.cardTextBytes(BackupLimits.CARDS + 1) + dao.eventTextBytes(BackupLimits.EVENTS + 1) + dao.provenanceBytes()
        if (textBytes > BackupLimits.BYTES) throw BackupFailure("LIMIT")
        val payload = BackupPayload(
            dao.captures(BackupLimits.CAPTURES + 1).map(::capture),
            dao.cards(BackupLimits.CARDS + 1), dao.sessions(BackupLimits.SESSIONS + 1),
            dao.steps(BackupLimits.STEPS + 1), dao.events(BackupLimits.EVENTS + 1), dao.provenance(BackupLimits.CARDS + 1),
        )
        BackupValidator.validate(payload)
        payload
    }
    private fun stopped(s: ReviewSession) = if (s.state == "ACTIVE") s.copy(state = "STOPPED") else s
    private fun compatible(s: ReviewSession, existing: ReviewSession) = existing == s || existing == stopped(s)
    private fun sameEvent(a: ReviewEvent, b: ReviewEvent) = a.copy(sequence = 0) == b.copy(sequence = 0)
    private suspend fun <T> lookup(ids: List<String>, query: suspend (List<String>) -> List<T>): List<T> = ids.chunked(400).flatMap { query(it) }
    private suspend fun <T> bounded(ids: List<String>, max: Int, query: suspend (List<String>, Int) -> List<T>): List<T> {
        val result = ArrayList<T>()
        for (chunk in ids.chunked(400)) {
            val rows = query(chunk, max - result.size + 1)
            if (rows.size > max - result.size) throw BackupFailure("LIMIT")
            result.addAll(rows)
        }
        return result
    }
    private data class Analysis(
        val plan: BackupPlan, val captures: List<BackupCapture>, val cards: List<ReviewCard>,
        val sessions: List<ReviewSession>, val steps: List<ReviewStep>, val events: List<ReviewEvent>, val provenance: List<CardProvenance>,
    )
    private suspend fun analyze(p: BackupPayload): Analysis {
        BackupValidator.validate(p)
        var localBytes = 0L
        suspend fun budget(ids: List<String>, query: suspend (List<String>) -> Long) {
            for (chunk in ids.chunked(400)) {
                localBytes += query(chunk)
                if (localBytes > BackupLimits.BYTES) throw BackupFailure("LIMIT")
            }
        }
        budget(p.captures.map { it.id }, dao::matchingCaptureBytes)
        budget(p.cards.map { it.id }, dao::matchingCardBytes)
        budget(p.cards.map { it.id }, dao::matchingProvenanceBytes)
        budget(p.cards.map { it.id }) { dao.relatedEventBytes(it, BackupLimits.EVENTS + 1) }
        var conflicts = 0
        var existingCount = 0
        val oldCaptures = lookup(p.captures.map { it.id }, dao::findCaptures).associateBy { it.id }
        val oldCards = lookup(p.cards.map { it.id }, dao::findCards).associateBy { it.id }
        val oldSessions = lookup(p.sessions.map { it.id }, dao::findSessions).associateBy { it.id }
        val oldSteps = lookup(p.steps.map { it.id }, dao::findSteps).associateBy { it.id }
        val oldProvenance = lookup(p.provenance.map { it.cardId }, dao::findProvenance).associateBy { it.cardId }
        val proposalOwners = lookup(p.provenance.map { it.proposalId }, dao::findAcceptedProposals).associateBy { it.proposalId }
        for (entry in p.provenance) if (proposalOwners[entry.proposalId]?.cardId?.let { it != entry.cardId } == true) conflicts++
        val oldEvents = lookup(p.events.map { it.id }, dao::findEvents).associateBy { it.id }
        fun <T> missing(rows: List<T>, id: (T) -> String, old: Map<String, T>, equal: (T,T) -> Boolean): List<T> = rows.filter { row ->
            val previous = old[id(row)]
            if (previous == null) true else {
                existingCount++
                if (!equal(row, previous)) conflicts++
                false
            }
        }
        val captures = p.captures.filter { row ->
            val old = oldCaptures[row.id]
            if (old == null) true else {
                existingCount++; if (old.deleted || capture(old) != row) conflicts++
                false
            }
        }
        val cards = missing(p.cards, { it.id }, oldCards) { a,b -> a == b }
        val sessions = missing(p.sessions, { it.id }, oldSessions, ::compatible).map(::stopped)
        val steps = missing(p.steps, { it.id }, oldSteps) { a,b -> a == b }
        val provenance = missing(p.provenance, { it.cardId }, oldProvenance) { a,b -> a == b }
        val events = missing(p.events, { it.id }, oldEvents, ::sameEvent)
        val existingSessionSteps = bounded(p.sessions.map { it.id }, BackupLimits.STEPS, dao::sessionSteps)
        if (existingSessionSteps.size > BackupLimits.STEPS) throw BackupFailure("LIMIT")
        val positions = existingSessionSteps.associateBy { it.sessionId to it.position }
        val sessionCards = existingSessionSteps.associateBy { it.sessionId to it.cardId }
        for (step in steps) {
            if (positions[step.sessionId to step.position]?.id?.let { it != step.id } == true ||
                sessionCards[step.sessionId to step.cardId]?.id?.let { it != step.id } == true) conflicts++
        }
        // Appending a missing older event would change per-card order. Do not rewrite existing rows to hide this.
        val localEvents = bounded(p.cards.map { it.id }, BackupLimits.EVENTS, dao::cardEvents)
        if (localEvents.size > BackupLimits.EVENTS) throw BackupFailure("LIMIT")
        val archiveByCard = p.events.groupBy { it.cardId }
        val newCards = events.map { it.cardId }.toSet()
        for ((cardId, local) in localEvents.groupBy { it.cardId }) {
            val archive = archiveByCard[cardId].orEmpty().sortedBy { it.sequence }
            val ordered = local.sortedBy { it.sequence }
            val commonArchive = archive.filter { it.id in oldEvents }.map { it.id }
            val commonLocal = ordered.filter { it.id in oldEvents }.map { it.id }
            if (commonArchive != commonLocal) conflicts++
            if (cardId in newCards && ordered.map { it.id } != archive.take(ordered.size).map { it.id }) conflicts++
        }
        val activeIds = p.sessions.filter { it.state == "ACTIVE" }.map { it.id }.toSet()
        return Analysis(BackupPlan(p.counts, captures.size + cards.size + sessions.size + steps.size + events.size + provenance.size,
            existingCount, conflicts, sessions.count { it.id in activeIds }),
            captures, cards, sessions, steps, events.sortedBy { it.sequence }, provenance)
    }
    suspend fun preview(p: BackupPayload): BackupPlan = db.withTransaction { analyze(p).plan }
    suspend fun restore(p: BackupPayload): BackupPlan = db.withTransaction {
        val analysis = analyze(p) // Recheck every collision under the write transaction, never trust the preview alone.
        if (analysis.plan.conflicts > 0) throw BackupFailure("CONFLICT")
        for (c in analysis.captures) db.captures().insert(RawCapture(c.id, c.originalText, c.createdAt, c.language))
        for (c in analysis.cards) db.reviews().insertCard(c)
        for (p in analysis.provenance) db.proposals().insertProvenance(p)
        for (s in analysis.sessions) db.reviews().insertSession(s)
        db.reviews().insertSteps(analysis.steps)
        var sequence = db.reviews().nextSequence()
        for (event in analysis.events) {
            if (sequence <= 0 || sequence == Long.MAX_VALUE) throw BackupFailure("LIMIT")
            db.reviews().insertEvent(event.copy(sequence = sequence++))
        }
        // Reconstruct from historic event times, never import time. No derived cache is archived.
        for (id in (analysis.cards.map { it.id } + analysis.events.map { it.cardId }).distinct()) db.schedules().invalidate(id)
        val verified = analyze(p)
        if (verified.plan.newObjects != 0 || verified.plan.conflicts != 0 || verified.plan.existingObjects != p.counts.total) throw BackupFailure("VERIFY")
        analysis.plan
    }
}
