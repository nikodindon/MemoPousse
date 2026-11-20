package com.nikodindon.memopousse.backup

import com.nikodindon.memopousse.domain.CaptureRules
import com.nikodindon.memopousse.review.*
import java.util.UUID
import com.nikodindon.memopousse.proposals.ProposalRules

object BackupValidator {
    private fun check(value: Boolean) { if (!value) throw BackupFailure("INVALID") }
    private fun uuid(value: String) {
        try { check(UUID.fromString(value).toString() == value) } catch (_: IllegalArgumentException) { throw BackupFailure("INVALID") }
    }
    private fun date(value: Long) = check(value in 0..BackupLimits.LAST_DATE)
    private fun text(value: String) = check(StrictJson.validUnicode(value))
    private fun <T> unique(rows: List<T>, max: Int, id: (T) -> String): Map<String, T> {
        if (rows.size > max) throw BackupFailure("LIMIT")
        val map = rows.associateBy(id)
        check(map.size == rows.size)
        map.keys.forEach(::uuid)
        return map
    }
    fun validate(p: BackupPayload) {
        check(p.formatVersion in 1..2)
        if (p.formatVersion == 1) check(p.provenance.isEmpty())
        val provenance = unique(p.provenance, BackupLimits.CARDS) { it.cardId }
        check(p.provenance.map { it.proposalId }.toSet().size == p.provenance.size)
        val captures = unique(p.captures, BackupLimits.CAPTURES) { it.id }
        val cards = unique(p.cards, BackupLimits.CARDS) { it.id }
        val sessions = unique(p.sessions, BackupLimits.SESSIONS) { it.id }
        val steps = unique(p.steps, BackupLimits.STEPS) { it.id }
        val events = unique(p.events, BackupLimits.EVENTS) { it.id }
        captures.values.forEach {
            check(CaptureRules.isValid(it.originalText)); text(it.originalText); date(it.createdAt)
            check(it.language.matches(Regex("[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8}){0,3}")))
        }
        cards.values.forEach {
            check(it.captureId in captures && it.id != it.captureId && it.origin in (if (p.formatVersion == 1) setOf("MANUAL") else setOf("MANUAL", "AI_ACCEPTED", "AI_EDITED")))
            check(ReviewRules.valid(it.question, it.answer)); text(it.question); text(it.answer)
            check(it.revision > 0); date(it.createdAt); date(it.modifiedAt); check(it.modifiedAt >= it.createdAt)
        }
        for (card in cards.values) check((card.origin == "MANUAL") == (card.id !in provenance))
        for (entry in provenance.values) {
            val card = cards[entry.cardId] ?: throw BackupFailure("INVALID")
            val source = captures.getValue(card.captureId)
            listOf(entry.proposalId, entry.requestId, entry.resultId, entry.extractionJobId, entry.extractionRunId).forEach(::uuid)
            listOf(entry.sourceHash, entry.knowledgeHash, entry.providerFingerprint, entry.extractionFingerprint).forEach { check(it.matches(Regex("[a-f0-9]{64}"))) }
            check(entry.sourceHash == ProposalRules.hash(source.originalText))
            check(entry.providerKind in setOf("self_hosted", "cloud"))
            check(entry.resultRevision > 0 && entry.sourceRevision > 0 && entry.schemaVersion == 1)
            check(entry.model.isNotBlank() && entry.model.length <= 200 && entry.promptVersion.isNotBlank() && entry.promptVersion.length <= 100)
            text(entry.model); text(entry.promptVersion); text(entry.evidence); date(entry.acceptedAt)
            check(entry.humanModified == (card.origin == "AI_EDITED"))
            check(entry.providerKind in setOf("self_hosted", "cloud"))
            check(entry.providerKind in setOf("self_hosted", "cloud"))
            val length = source.originalText.codePointCount(0, source.originalText.length)
            check(entry.sourceStart >= 0 && entry.sourceEnd > entry.sourceStart && entry.sourceEnd <= length && entry.evidence.codePointCount(0, entry.evidence.length) <= 2000)
            check(source.originalText.substring(source.originalText.offsetByCodePoints(0, entry.sourceStart), source.originalText.offsetByCodePoints(0, entry.sourceEnd)) == entry.evidence)
        }
        check(sessions.values.count { it.state == "ACTIVE" } <= 1)
        sessions.values.forEach {
            check(it.state in setOf("ACTIVE", "COMPLETE", "STOPPED")); date(it.createdAt); date(it.finishedAt)
            check(it.finishedAt == 0L || it.finishedAt >= it.createdAt)
            if (it.state == "ACTIVE") check(it.finishedAt == 0L)
        }
        val positions = hashSetOf<Pair<String, Int>>()
        val sessionCards = hashSetOf<Pair<String, String>>()
        steps.values.forEach { step ->
            val card = cards[step.cardId] ?: throw BackupFailure("INVALID")
            val session = sessions[step.sessionId] ?: throw BackupFailure("INVALID")
            check(step.position >= 0 && step.cardRevision in 1..card.revision)
            check(positions.add(step.sessionId to step.position) && sessionCards.add(step.sessionId to step.cardId))
            check(step.state in setOf("PENDING", "GRADED", "SKIPPED"))
            when (step.state) {
                "PENDING" -> { check(step.id !in events && step.cardRevision == card.revision); check(session.state != "COMPLETE") }
                "SKIPPED" -> check(step.id !in events && !step.revealed)
                "GRADED" -> check(step.id in events && step.revealed)
            }
        }
        val sequences = hashSetOf<Long>()
        val historicalContent = hashMapOf<Pair<String, Long>, Pair<String, String>>()
        events.values.forEach { event ->
            val step = steps[event.id] ?: throw BackupFailure("INVALID")
            check(step.state == "GRADED" && step.cardId == event.cardId && step.sessionId == event.sessionId && step.cardRevision == event.cardRevision)
            check(event.sequence > 0 && sequences.add(event.sequence)); date(event.occurredAt)
            check(ReviewRules.validRating(event.rating) && ReviewRules.valid(event.question, event.answer))
            text(event.question); text(event.answer)
            val version = event.cardId to event.cardRevision
            val content = event.question to event.answer
            check(historicalContent.putIfAbsent(version, content)?.let { it == content } != false)
            val card = cards.getValue(event.cardId)
            if (event.cardRevision == card.revision) check(event.question == card.question && event.answer == card.answer)
        }
        events.values.groupBy { it.sessionId }.values.forEach { rows ->
            val order = rows.sortedBy { it.sequence }.map { steps.getValue(it.id).position }
            check(order.zipWithNext().all { (a, b) -> a < b })
        }
    }
}
