package com.nikodindon.memopousse.proposals

import androidx.room.*
import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.review.ReviewCard
import java.security.MessageDigest
import java.util.UUID

object ProposalRules {
    fun hash(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    fun cardId(proposalId: String) = UUID.nameUUIDFromBytes("memopousse-card:$proposalId".toByteArray(Charsets.UTF_8)).toString()
    fun eligible(kind: String, status: String, verification: String) = kind == "knowledge" && status in setOf("extracted", "corrected") && verification == "user_verified"
}

@Entity(tableName = "card_generation_requests", foreignKeys = [ForeignKey(entity = RawCapture::class,
    parentColumns = ["id"], childColumns = ["captureId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("captureId"), Index(value = ["resultId", "resultRevision", "serverEpoch", "generation"], unique = true)])
data class LocalCardRequest(@PrimaryKey val id: String, val captureId: String, val resultId: String,
    val resultRevision: Long, val sourceRevision: Int, val serverEpoch: String, val providerFingerprint: String,
    val remoteConsent: Boolean, val state: String = "QUEUED", val generation: Int = 1, val newGeneration: Boolean = false)

/** Portable snapshot, independent of remote availability. No URL, credential or configuration epoch. */
@Entity(tableName = "review_card_provenance", foreignKeys = [ForeignKey(entity = ReviewCard::class,
    parentColumns = ["id"], childColumns = ["cardId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["proposalId"], unique = true)])
data class CardProvenance(
    @PrimaryKey val cardId: String, val proposalId: String, val requestId: String, val resultId: String,
    val resultRevision: Long, val sourceRevision: Int, val sourceHash: String, val knowledgeHash: String,
    val extractionJobId: String, val extractionRunId: String, val extractionFingerprint: String,
    val providerFingerprint: String, val model: String, val promptVersion: String, val schemaVersion: Int,
    val evidence: String, val sourceStart: Int, val sourceEnd: Int, val acceptedAt: Long = 0,
    val humanModified: Boolean = false, val providerKind: String = "self_hosted",
)

@Entity(tableName = "card_proposal_drafts", foreignKeys = [ForeignKey(entity = RawCapture::class,
    parentColumns = ["id"], childColumns = ["captureId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("captureId"), Index("requestId")])
data class ProposalDraft(
    @PrimaryKey val id: String, val captureId: String, val requestId: String, val serverEpoch: String,
    val originalQuestion: String, val originalAnswer: String, val question: String, val answer: String,
    @Embedded(prefix = "provenance_") val provenance: CardProvenance,
    val decision: String = "PENDING", val stale: Boolean = false,
)

data class CardProvider(val available: Boolean, val kind: String, val url: String, val model: String,
    val fingerprint: String, val promptVersion: String, val privateGateway: Boolean)
data class RemoteProposal(val id: String, val question: String, val answer: String, val provenance: CardProvenance)
data class ProposalBatch(val id: String, val resultId: String, val resultRevision: Long, val captureId: String,
    val state: String, val errorCode: String, val providerFingerprint: String, val proposals: List<RemoteProposal>)
