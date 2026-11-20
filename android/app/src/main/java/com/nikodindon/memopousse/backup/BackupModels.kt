package com.nikodindon.memopousse.backup

import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.proposals.CardProvenance

class BackupFailure(val code: String) : Exception(code)

object BackupLimits {
    const val BYTES = 16 * 1024 * 1024
    const val CAPTURES = 10000
    const val CARDS = 10000
    const val SESSIONS = 50000
    const val STEPS = 50000
    const val EVENTS = 50000
    const val LAST_DATE = 253402300799999L // Last millisecond of year 9999 UTC.
}

data class BackupCapture(val id: String, val originalText: String, val createdAt: Long, val language: String)
data class BackupPayload(
    val captures: List<BackupCapture>,
    val cards: List<ReviewCard>,
    val sessions: List<ReviewSession>,
    val steps: List<ReviewStep>,
    val events: List<ReviewEvent>,
    val provenance: List<CardProvenance> = emptyList(),
    val formatVersion: Int = 2,
) {
    val counts get() = BackupCounts(captures.size, cards.size, sessions.size, steps.size, events.size,
        events.map { it.cardId to it.cardRevision }.toSet().size, provenance.size)
}
data class BackupCounts(val captures: Int, val cards: Int, val sessions: Int, val steps: Int, val events: Int, val historicalRevisions: Int, val provenance: Int = 0) {
    val total get() = captures + cards + sessions + steps + events + provenance
}
data class BackupArchive(val createdAt: Long, val payload: BackupPayload, val payloadHash: String)
data class BackupPlan(val counts: BackupCounts, val newObjects: Int, val existingObjects: Int, val conflicts: Int, val stoppedSessions: Int)
