package com.nikodindon.memopousse.proposals

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ProposalDao {
    @Query("SELECT * FROM card_generation_requests WHERE resultId=:result AND resultRevision=:revision AND serverEpoch=:epoch ORDER BY generation DESC LIMIT 1")
    suspend fun requestFor(result: String, revision: Long, epoch: String): LocalCardRequest?
    @Query("SELECT * FROM card_generation_requests WHERE captureId=:id ORDER BY id")
    suspend fun requests(id: String): List<LocalCardRequest>
    @Insert suspend fun insertRequest(value: LocalCardRequest)
    @Update suspend fun updateRequest(value: LocalCardRequest)
    @Query("SELECT * FROM card_proposal_drafts WHERE captureId=:id ORDER BY requestId,id LIMIT 100")
    fun drafts(id: String): Flow<List<ProposalDraft>>
    @Query("SELECT * FROM card_proposal_drafts WHERE id=:id") suspend fun draft(id: String): ProposalDraft?
    @Query("SELECT * FROM card_proposal_drafts WHERE requestId=:id") suspend fun requestDrafts(id: String): List<ProposalDraft>
    @Insert suspend fun insertDraft(value: ProposalDraft)
    @Update suspend fun updateDraft(value: ProposalDraft)
    @Insert suspend fun insertProvenance(value: CardProvenance)
    @Update suspend fun updateProvenance(value: CardProvenance)
    @Query("SELECT * FROM review_card_provenance WHERE cardId=:id") suspend fun provenance(id: String): CardProvenance?
    @Query("SELECT * FROM review_card_provenance WHERE cardId=:id") fun observeProvenance(id: String): Flow<CardProvenance?>
    @Query("SELECT * FROM review_card_provenance WHERE proposalId=:id") suspend fun accepted(id: String): CardProvenance?
}
