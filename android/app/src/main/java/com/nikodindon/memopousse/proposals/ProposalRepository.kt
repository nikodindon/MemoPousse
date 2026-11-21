package com.nikodindon.memopousse.proposals

import androidx.room.withTransaction
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.review.*
import java.util.UUID

class ProposalRepository(private val db: CaptureDatabase, private val now: () -> Long = System::currentTimeMillis) {
    val dao = db.proposals()
    private suspend fun source(captureId: String, epoch: String): RawCapture {
        val source = db.captures().find(captureId) ?: throw ReviewConflict()
        val config = db.captures().config() ?: throw ReviewConflict()
        if (source.deleted || source.syncState != "SYNCED" || !config.enabled || config.epoch != epoch || config.url != source.serverUrl) throw ReviewConflict()
        return source
    }
    suspend fun prepare(captureId: String, resultId: String, resultRevision: Long, provider: CardProvider, epoch: String, remoteConsent: Boolean, renew: Boolean = false): LocalCardRequest = db.withTransaction {
        val source = source(captureId, epoch)
        check(provider.available && (provider.kind != "cloud" || remoteConsent))
        check(dao.requests(captureId).size < 100 || dao.requestFor(resultId, resultRevision, epoch) != null)
        val previous = dao.requestFor(resultId, resultRevision, epoch)
        if (previous != null && !renew) {
            if (previous.providerFingerprint != provider.fingerprint || previous.remoteConsent != remoteConsent) throw ReviewConflict()
            return@withTransaction previous
        }
        if (renew && previous != null && (previous.generation >= 3 || previous.state in setOf("QUEUED", "RUNNING", "RETRY_WAIT"))) throw ReviewConflict()
        if (dao.requests(captureId).size >= 20) throw ReviewConflict()
        val request = LocalCardRequest(UUID.randomUUID().toString(), captureId, resultId, resultRevision,
            source.remoteRevision, epoch, provider.fingerprint, remoteConsent, generation = (previous?.generation ?: 0) + 1, newGeneration = renew)
        dao.insertRequest(request); request
    }
    suspend fun reject(id: String) = db.withTransaction {
        val old = dao.draft(id) ?: throw ReviewConflict()
        if (old.decision == "ACCEPTED") throw ReviewConflict()
        dao.updateDraft(old.copy(decision = "REJECTED"))
    }
    suspend fun saveDraft(id: String, question: String, answer: String) = db.withTransaction {
        require(ReviewRules.valid(question, answer))
        val draft = dao.draft(id) ?: throw ReviewConflict()
        if (draft.decision != "PENDING" || draft.stale) throw ReviewConflict()
        dao.updateDraft(draft.copy(question = question, answer = answer))
    }
    suspend fun cache(batch: ProposalBatch, epoch: String) = db.withTransaction {
        val source = source(batch.captureId, epoch)
        if (batch.proposals.size > 5 || batch.proposals.map { it.id }.toSet().size != batch.proposals.size) throw ReviewConflict()
        for (item in batch.proposals) {
            val origin = item.provenance
            if (origin.requestId != batch.id || origin.resultId != batch.resultId || origin.resultRevision != batch.resultRevision ||
                origin.sourceHash != ProposalRules.hash(source.originalText) || origin.sourceRevision != source.remoteRevision || origin.providerFingerprint != batch.providerFingerprint ||
                !ReviewRules.valid(item.question, item.answer)) throw ReviewConflict()
        }
        val request = dao.requests(source.id).firstOrNull { it.id == batch.id }
        if (request != null) {
            if (request.providerFingerprint != batch.providerFingerprint || request.resultRevision != batch.resultRevision) throw ReviewConflict()
            dao.updateRequest(request.copy(state = batch.state))
        }
        if (batch.state == "STALE") {
            for (old in dao.requestDrafts(batch.id)) dao.updateDraft(old.copy(stale = true))
        }
        for (item in batch.proposals) {
            val old = dao.draft(item.id)
            if (old != null) {
                if (old.originalQuestion != item.question || old.originalAnswer != item.answer || old.provenance != item.provenance || old.serverEpoch != epoch) throw ReviewConflict()
                // Refresh cannot overwrite a correction, decision, or stale flag.
            } else {
                val accepted = dao.accepted(item.id)
                val card = accepted?.let { db.reviews().card(it.cardId) }
                if (accepted != null && (card == null || card.captureId != source.id ||
                    accepted.copy(cardId = item.provenance.cardId, acceptedAt = 0, humanModified = false) != item.provenance)) throw ReviewConflict()
                dao.insertDraft(ProposalDraft(item.id, source.id, batch.id, epoch, item.question, item.answer,
                    card?.question ?: item.question, card?.answer ?: item.answer, item.provenance,
                    decision = if (card != null) "ACCEPTED" else "PENDING"))
            }
        }
    }
    suspend fun invalidate(captureId: String, current: Map<String, Long>) = db.withTransaction {
        for (request in dao.requests(captureId)) {
            if (current[request.resultId] != request.resultRevision) {
                dao.updateRequest(request.copy(state = "STALE"))
                for (draft in dao.requestDrafts(request.id)) dao.updateDraft(draft.copy(stale = true))
            }
        }
    }
    /** Caller must supply a newly validated server batch. The remaining distributed race is documented. */
    suspend fun accept(id: String, fresh: ProposalBatch): String = db.withTransaction {
        val old = dao.draft(id) ?: throw ReviewConflict()
        val source = source(old.captureId, old.serverEpoch)
        val p = fresh.proposals.singleOrNull { it.id == id } ?: throw ReviewConflict()
        if (old.decision == "REJECTED" || old.stale || fresh.state != "SUCCEEDED" || fresh.id != old.requestId || fresh.resultRevision != old.provenance.resultRevision ||
            p.provenance != old.provenance || ProposalRules.hash(source.originalText) != old.provenance.sourceHash || source.remoteRevision != old.provenance.sourceRevision) throw ReviewConflict()
        val accepted = dao.accepted(id)
        if (accepted != null) {
            val card = db.reviews().card(accepted.cardId) ?: throw ReviewConflict()
            if (card.captureId != old.captureId || card.question != old.question || card.answer != old.answer) throw ReviewConflict()
            dao.updateDraft(old.copy(decision = "ACCEPTED")); return@withTransaction card.id
        }
        if (old.decision == "ACCEPTED") throw ReviewConflict() // Never recreate a deliberately deleted accepted card.
        require(ReviewRules.valid(old.question, old.answer))
        val modified = old.question != old.originalQuestion || old.answer != old.originalAnswer
        val cardId = ProposalRules.cardId(id)
        if (db.reviews().card(cardId) != null) throw ReviewConflict()
        val time = now()
        db.reviews().insertCard(ReviewCard(cardId, old.captureId, old.question, old.answer, time, time, origin = if (modified) "AI_EDITED" else "AI_ACCEPTED"))
        com.nikodindon.memopousse.review.scheduling.ScheduleRepository(db).initialize(requireNotNull(db.reviews().card(cardId)))
        dao.insertProvenance(old.provenance.copy(cardId = cardId, acceptedAt = time, humanModified = modified))
        dao.updateDraft(old.copy(decision = "ACCEPTED"))
        cardId
    }
}
