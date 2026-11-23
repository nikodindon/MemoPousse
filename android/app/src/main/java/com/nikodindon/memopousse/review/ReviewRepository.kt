package com.nikodindon.memopousse.review

import androidx.room.withTransaction
import com.nikodindon.memopousse.data.CaptureDatabase
import java.util.UUID

class ReviewConflict : IllegalStateException()

class ReviewRepository(val database: CaptureDatabase, private val now: () -> Long = System::currentTimeMillis) {
    private val scheduler = com.nikodindon.memopousse.review.scheduling.ScheduleRepository(database)
    val dao = database.reviews()
    val active = dao.observeActive()

    suspend fun create(id: String, captureId: String, question: String, answer: String): String {
        require(ReviewRules.valid(question, answer))
        UUID.fromString(id)
        return database.withTransaction {
            check(database.captures().find(captureId)?.deleted == false)
            val existing = dao.card(id)
            if (existing != null) {
                check(existing.captureId == captureId && existing.question == question && existing.answer == answer)
            } else {
                val time = now()
                val card = ReviewCard(id, captureId, question, answer, time, time)
                dao.insertCard(card)
                scheduler.initialize(card)
            }
            id
        }
    }

    suspend fun edit(id: String, expectedRevision: Long, question: String, answer: String) {
        require(ReviewRules.valid(question, answer))
        database.withTransaction {
            val old = dao.card(id) ?: throw ReviewConflict()
            check(database.captures().find(old.captureId)?.deleted == false)
            if (old.revision != expectedRevision || old.revision == Long.MAX_VALUE) throw ReviewConflict()
            if (old.question != question || old.answer != answer) {
                val provenance = database.proposals().provenance(id)
                dao.updateCard(old.copy(question = question, answer = answer, revision = old.revision + 1, modifiedAt = now(),
                    origin = if (provenance != null) "AI_EDITED" else old.origin))
                if (provenance != null) database.proposals().updateProvenance(provenance.copy(humanModified = true))
                // Never attribute a grade to changed content, or reveal a newly edited answer.
                database.schedules().invalidate(id)
                scheduler.initialize(requireNotNull(dao.card(id)))
                dao.skipCardSteps(id)
            }
        }
    }

    suspend fun delete(id: String) = database.withTransaction { dao.deleteCard(id) }

    suspend fun start(difficultOnly: Boolean): String = database.withTransaction {
        dao.active()?.let { return@withTransaction it.id }
        val id = UUID.randomUUID().toString()
        val cards = dao.candidates(difficultOnly)
        dao.insertSession(ReviewSession(id, now(), if (cards.isEmpty()) "COMPLETE" else "ACTIVE"))
        dao.insertSteps(cards.mapIndexed { index, card ->
            ReviewStep(UUID.randomUUID().toString(), id, card.id, index, card.revision)
        })
        id
    }

    /** Daily selections are distinct from free review. Any ACTIVE session is resumed unchanged; null means no selectable cards. */
    suspend fun startDueReview(at: Long = now(), maxCards: Int = com.nikodindon.memopousse.review.daily.DailyPolicy.DUE_LIMIT): String? {
        com.nikodindon.memopousse.review.daily.DailyPolicy.dueLimit(maxCards)
        require(at in 0..com.nikodindon.memopousse.domain.fsrs.Fsrs.MAX_TIME)
        return selectedSession(at) { database.daily().dueCards(com.nikodindon.memopousse.domain.fsrs.Fsrs().fingerprint,at,maxCards) }
    }
    suspend fun startNewCards(maxCards: Int = com.nikodindon.memopousse.review.daily.DailyPolicy.NEW_LIMIT): String? {
        com.nikodindon.memopousse.review.daily.DailyPolicy.newLimit(maxCards)
        return selectedSession(now()) { database.daily().newCards(com.nikodindon.memopousse.domain.fsrs.Fsrs().fingerprint,maxCards) }
    }
    private suspend fun selectedSession(at: Long, select: suspend () -> List<com.nikodindon.memopousse.review.daily.DailyCandidate>): String? = database.withTransaction {
        dao.active()?.let { return@withTransaction it.id }
        require(at in 0..com.nikodindon.memopousse.domain.fsrs.Fsrs.MAX_TIME)
        val fingerprint = com.nikodindon.memopousse.domain.fsrs.Fsrs().fingerprint
        // Canonical database readiness, not one repository instance's in-memory status.
        if (database.daily().pendingCount(fingerprint) != 0) throw com.nikodindon.memopousse.review.daily.CalendarNotReady()
        val cards = select()
        if(cards.isEmpty()) return@withTransaction null // No empty rows or failure on a stale/empty dashboard.
        val id = UUID.randomUUID().toString()
        dao.insertSession(ReviewSession(id,at))
        dao.insertSteps(cards.mapIndexed { index, card -> ReviewStep(UUID.randomUUID().toString(),id,card.id,index,card.revision) })
        id
    }

    suspend fun reveal(stepId: String) = database.withTransaction {
        val step = dao.step(stepId) ?: return@withTransaction
        val card = dao.card(step.cardId) ?: return@withTransaction
        if (step.state == "PENDING" && dao.session(step.sessionId)?.state == "ACTIVE" &&
            dao.next(step.sessionId)?.id == stepId && card.revision == step.cardRevision) {
            dao.updateStep(step.copy(revealed = true))
        }
    }

    suspend fun grade(stepId: String, rating: Int) = database.withTransaction {
        require(ReviewRules.validRating(rating))
        if (dao.event(stepId) != null) return@withTransaction // First explicit grade wins.
        val step = dao.step(stepId) ?: throw ReviewConflict()
        val card = dao.card(step.cardId) ?: throw ReviewConflict()
        if (!step.revealed || step.state != "PENDING" || dao.session(step.sessionId)?.state != "ACTIVE" ||
            dao.next(step.sessionId)?.id != stepId || card.revision != step.cardRevision ||
            database.captures().find(card.captureId)?.deleted != false) throw ReviewConflict()
        dao.insertEvent(ReviewEvent(step.id, card.id, step.sessionId, card.revision, now(), dao.nextSequence(), rating, card.question, card.answer))
        scheduler.catchUp(card)
        dao.updateStep(step.copy(state = "GRADED"))
        if (dao.next(step.sessionId) == null) dao.session(step.sessionId)?.let {
            dao.updateSession(it.copy(state = "COMPLETE", finishedAt = now()))
        }
    }

    suspend fun finish(sessionId: String) = database.withTransaction {
        dao.session(sessionId)?.takeIf { it.state == "ACTIVE" }?.let {
            dao.updateSession(it.copy(state = if (dao.next(it.id) == null) "COMPLETE" else "STOPPED", finishedAt = now()))
        }
    }
}
