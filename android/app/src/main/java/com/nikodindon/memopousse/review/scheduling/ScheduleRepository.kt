package com.nikodindon.memopousse.review.scheduling

import androidx.room.withTransaction
import com.nikodindon.memopousse.data.CaptureDatabase
import com.nikodindon.memopousse.domain.fsrs.*
import com.nikodindon.memopousse.review.*
import kotlinx.coroutines.yield
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ReconstructionStatus { UNINITIALIZED, REBUILDING, READY, RECOVERABLE_ERROR }

/** Derived cache. Every chunk is committed independently and can be resumed after process death. */
class ScheduleRepository(private val db: CaptureDatabase) {
    private val engine = Fsrs()
    private val dao = db.schedules()
    private val _status = MutableStateFlow(ReconstructionStatus.UNINITIALIZED)
    val status = _status.asStateFlow()
    val pending = dao.observePending(engine.fingerprint)
    suspend fun initialize(card: ReviewCard) {
        check(dao.get(card.id) == null)
        dao.insert(ReviewSchedule(card.id, card.revision, fingerprint = engine.fingerprint))
    }
    /** Caller holds the Room transaction, including any newly inserted event. */
    suspend fun advance(card: ReviewCard, limit: Int = 256): ReviewSchedule {
        require(limit in 1..256)
        val existing = dao.get(card.id)
        // A cache is reusable only when its cursor still names a real prefix of this history.
        // Never loop forever on an incoherent derived row: replay the immutable source instead.
        val cursor = existing?.lastEventId?.takeIf { it.isNotEmpty() }?.let { db.reviews().event(it) }
        val prefix = existing != null && existing.cardRevision == card.revision && existing.fingerprint == engine.fingerprint &&
            existing.phase in MemoryPhase.entries.map { it.name } &&
            ((existing.lastSequence == 0L && existing.lastEventId.isEmpty() && existing.phase == "NEW") ||
                (cursor?.cardId == card.id && cursor.cardRevision == card.revision && cursor.sequence == existing.lastSequence))
        var row = existing?.takeIf { prefix } ?: ReviewSchedule(card.id, card.revision, fingerprint = engine.fingerprint)
        val events = dao.events(card.id, card.revision, row.lastSequence, limit)
        check(events.zipWithNext().all { (a,b) -> a.sequence < b.sequence }) { "Invalid event order" }
        for (event in events) {
            val transition = engine.review(row.state(), FsrsRating.from(event.rating), event.occurredAt)
            val s = transition.state
            row = row.copy(phase = s.phase.name, step = s.step, stability = s.memory!!.stability, difficulty = s.memory.difficulty,
                lastReview = s.lastReview, due = s.due, lastSequence = event.sequence, lastEventId = event.id,
                clockRegressions = row.clockRegressions + if (transition.clockRegressed) 1 else 0)
        }
        val latest = dao.latest(card.id, card.revision)
        check(events.isNotEmpty() || latest == null || latest.id == row.lastEventId) { "Invalid event cursor" }
        row = row.copy(status = if (latest == null || latest.id == row.lastEventId) "READY" else "REBUILDING")
        if (existing == null) dao.insert(row) else dao.update(row)
        return row
    }
    /** Grade needs a fully caught-up projection before its enclosing transaction commits. Bounded memory. */
    suspend fun catchUp(card: ReviewCard): ReviewSchedule {
        var row: ReviewSchedule
        do { row = advance(card) } while (row.status != "READY")
        return row
    }
    suspend fun rebuildChunk(maxCards: Int = 32): Boolean = db.withTransaction {
        require(maxCards in 1..32)
        val cards = dao.pending(engine.fingerprint, maxCards)
        for (card in cards) advance(card)
        cards.isNotEmpty()
    }
    suspend fun rebuild() {
        _status.value = ReconstructionStatus.REBUILDING
        try {
            while (rebuildChunk()) yield()
            _status.value = ReconstructionStatus.READY
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { _status.value = ReconstructionStatus.RECOVERABLE_ERROR }
    }
    suspend fun state(id: String): ReviewSchedule? = db.withTransaction {
        val card = db.reviews().card(id) ?: return@withTransaction null
        if (db.captures().find(card.captureId)?.deleted != false) return@withTransaction null
        val row = dao.get(id) ?: return@withTransaction null
        row.takeIf { it.phase in MemoryPhase.entries.map { p -> p.name } && it.status == "READY" && it.cardRevision == card.revision && it.fingerprint == engine.fingerprint &&
            dao.latest(id, card.revision)?.id.orEmpty() == it.lastEventId }
    }
    suspend fun counts(at: Long): ScheduleCounts { require(at in 0..Fsrs.MAX_TIME); return dao.counts(engine.fingerprint, at) }
    suspend fun upcoming(limit: Int = 50): List<ReviewSchedule> { require(limit in 1..500); return dao.upcoming(engine.fingerprint, limit) }
    fun recall(row: ReviewSchedule, at: Long) = engine.recall(row.state(), at)
}
