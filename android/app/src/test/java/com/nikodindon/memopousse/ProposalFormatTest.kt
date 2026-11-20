package com.nikodindon.memopousse

import com.nikodindon.memopousse.backup.*
import com.nikodindon.memopousse.proposals.*
import com.nikodindon.memopousse.review.ReviewCard
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class ProposalFormatTest {
    private fun id(n: Int) = UUID(0,n.toLong()).toString()
    private fun payload(): BackupPayload {
        val source = BackupCapture(id(1), "🌱 日本 Les poulpes ont trois cœurs.", 1000, "fr")
        val card = ReviewCard(id(2), source.id, "Combien de cœurs ?", "Trois.", 2000, 2000, origin = "AI_ACCEPTED")
        val provenance = CardProvenance(card.id, id(3),id(4),id(5),2,1,ProposalRules.hash(source.originalText),"a".repeat(64),
            id(6),id(7),"b".repeat(64),"c".repeat(64),"synthetic","memopousse-cards-1",1,source.originalText,
            0,source.originalText.codePointCount(0,source.originalText.length),2000,false)
        return BackupPayload(listOf(source),listOf(card),emptyList(),emptyList(),emptyList(),listOf(provenance))
    }
    private fun invalid(p: BackupPayload) {
        try { BackupValidator.validate(p); fail("Invalid provenance must be refused") } catch (_: BackupFailure) {}
    }
    @Test fun readsFrozenV1ArchiveWithoutReinterpretingItsPayloadOrHash() {
        val archive = javaClass.classLoader!!.getResourceAsStream("backup-v1.json")!!.use(BackupFormat::read)
        assertEquals(1, archive.payload.formatVersion)
        assertEquals("MANUAL", archive.payload.cards.single().origin)
        assertTrue(archive.payload.provenance.isEmpty())
        assertEquals(archive.payloadHash, BackupFormat.payloadHash(archive.payload))
        assertEquals(archive.payload, BackupFormat.read(BackupFormat.bytes(archive.payload).inputStream()).payload)
    }
    @Test fun v2PreservesAcceptedProvenanceAndUnicodeExactly() {
        val original = payload()
        val archive = BackupFormat.read(BackupFormat.bytes(original).inputStream())
        assertEquals(2, archive.payload.formatVersion)
        assertEquals(original, archive.payload)
        assertEquals(1, archive.payload.counts.provenance)
        assertFalse(String(BackupFormat.bytes(original)).contains("provider_url"))
        assertFalse(String(BackupFormat.bytes(original)).contains("serverEpoch"))
    }
    @Test fun rejectsLostDivergentDuplicateAndOrphanedProvenance() {
        val p = payload(); val origin = p.provenance.single()
        invalid(p.copy(provenance = emptyList()))
        invalid(p.copy(provenance = listOf(origin.copy(cardId = id(99)))))
        invalid(p.copy(provenance = p.provenance + p.provenance))
        invalid(p.copy(provenance = listOf(origin.copy(sourceHash = "d".repeat(64)))))
        invalid(p.copy(provenance = listOf(origin.copy(humanModified = true))))
        invalid(p.copy(provenance = listOf(origin.copy(evidence = "Invented"))))
        invalid(p.copy(formatVersion = 1))
    }
    @Test fun eligibleMeansPersonallyVerifiedKnowledgeOnlyAndIdentityIsStable() {
        assertTrue(ProposalRules.eligible("knowledge", "corrected", "user_verified"))
        for (kind in listOf("explore_topic", "personal_reflection")) assertFalse(ProposalRules.eligible(kind,"extracted","user_verified"))
        assertFalse(ProposalRules.eligible("knowledge","rejected","user_verified"))
        assertFalse(ProposalRules.eligible("knowledge","extracted","unverified"))
        assertEquals(ProposalRules.cardId(id(3)), ProposalRules.cardId(id(3)))
        assertNotEquals(id(3), ProposalRules.cardId(id(3)))
    }
}
