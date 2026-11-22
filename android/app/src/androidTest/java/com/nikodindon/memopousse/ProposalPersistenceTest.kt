package com.nikodindon.memopousse

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nikodindon.memopousse.backup.*
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.proposals.*
import com.nikodindon.memopousse.review.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ProposalPersistenceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val names = mutableListOf<String>()
    private val databases = mutableListOf<CaptureDatabase>()
    private fun id() = UUID.randomUUID().toString()
    private fun db(): CaptureDatabase {
        val name = "proposal-test-${id()}.db"; names += name
        return Room.databaseBuilder(context, CaptureDatabase::class.java, name).build().also { databases += it }
    }
    @After fun close() { databases.forEach { it.close() }; names.forEach { context.deleteDatabase(it) } }
    private data class Fixture(val db: CaptureDatabase, val repo: ProposalRepository, val source: RawCapture, val request: LocalCardRequest, val batch: ProposalBatch) {
        val proposal get() = batch.proposals.first()
    }
    private suspend fun fixture(database: CaptureDatabase = db()): Fixture {
        val source = RawCapture(id(), "🌱 日本 Les poulpes ont trois cœurs.", 1000, syncState = "SYNCED", serverUrl = "https://synthetic.invalid")
        database.captures().insert(source)
        database.captures().configure(SyncConfig(url = source.serverUrl, enabled = true, epoch = id()))
        val repo = ProposalRepository(database) { 2000 }
        val request = repo.prepare(source.id, id(), 2, CardProvider(true, "self_hosted", "https://provider.invalid", "synthetic", "a".repeat(64), "memopousse-cards-1", false), database.captures().config()!!.epoch, false)
        val proposal = id()
        val provenance = CardProvenance(ProposalRules.cardId(proposal), proposal, request.id, request.resultId, 2, 1,
            ProposalRules.hash(source.originalText), "b".repeat(64), id(), id(), "c".repeat(64), request.providerFingerprint,
            "synthetic", "memopousse-cards-1", 1, source.originalText, 0, source.originalText.codePointCount(0,source.originalText.length))
        val batch = ProposalBatch(request.id, request.resultId, 2, source.id, "SUCCEEDED", "", request.providerFingerprint,
            listOf(RemoteProposal(proposal, "Combien de cœurs ?", "Trois.", provenance)))
        repo.cache(batch, request.serverEpoch)
        return Fixture(database, repo, source, request, batch)
    }
    @Test fun concurrentAcceptanceCreatesExactlyOneCardAndProvenance() = runBlocking {
        val f = fixture()
        val ids = coroutineScope { (1..2).map { async(Dispatchers.IO) { f.repo.accept(f.proposal.id, f.batch) } }.awaitAll() }
        assertEquals(1, ids.toSet().size); assertEquals(1, f.db.reviews().count("").first())
        assertEquals("AI_ACCEPTED", f.db.reviews().card(ids.first())!!.origin)
        assertEquals("NEW", f.db.schedules().get(ids.first())!!.phase)
        assertEquals(2000L, f.db.proposals().provenance(ids.first())!!.acceptedAt)
        assertTrue(f.db.captures().operations().isEmpty())
    }
    @Test fun editsAndDecisionsSurviveRefreshAndRejectedProposalCannotBeAccepted() = runBlocking {
        val f = fixture()
        f.repo.saveDraft(f.proposal.id, "Question corrigée 🌱 ?", "Trois 日本")
        f.repo.cache(f.batch, f.request.serverEpoch)
        assertEquals("Question corrigée 🌱 ?", f.db.proposals().draft(f.proposal.id)!!.question)
        val card = f.repo.accept(f.proposal.id, f.batch)
        assertEquals("AI_EDITED", f.db.reviews().card(card)!!.origin)
        assertTrue(f.db.proposals().provenance(card)!!.humanModified)
        val rejected = fixture()
        rejected.repo.reject(rejected.proposal.id); rejected.repo.cache(rejected.batch, rejected.request.serverEpoch)
        try { rejected.repo.accept(rejected.proposal.id, rejected.batch); fail("Rejected") } catch (_: ReviewConflict) {}
        assertEquals(0, rejected.db.reviews().count("").first())
    }
    @Test fun staleSourceConfigurationAndRevisionAreRefused() = runBlocking {
        val f = fixture()
        f.repo.cache(f.batch.copy(state = "STALE", proposals = emptyList()), f.request.serverEpoch)
        try { f.repo.accept(f.proposal.id, f.batch); fail("Stale") } catch (_: ReviewConflict) {}
        val other = fixture()
        other.db.captures().configure(other.db.captures().config()!!.copy(epoch = id()))
        try { other.repo.accept(other.proposal.id, other.batch); fail("Server changed") } catch (_: ReviewConflict) {}
    }
    @Test fun sourceTombstoneRemovesCardsProvenanceAndDraftsWithoutResurrection() = runBlocking {
        val f = fixture(); val card = f.repo.accept(f.proposal.id, f.batch)
        CaptureRepository(f.db).delete(f.source.id)
        assertNull(f.db.schedules().get(card))
        assertNull(f.db.reviews().card(card)); assertNull(f.db.proposals().provenance(card))
        assertNull(f.db.proposals().draft(f.proposal.id)); assertTrue(f.db.captures().find(f.source.id)!!.deleted)
        try { f.repo.cache(f.batch, f.request.serverEpoch); fail("Deleted") } catch (_: ReviewConflict) {}
    }
    @Test fun sqlFailureRollsBackAcceptanceAndExistingHumanHistorySurvivesEdits() = runBlocking {
        val f = fixture()
        f.db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_provenance BEFORE INSERT ON review_card_provenance BEGIN SELECT RAISE(ABORT,'synthetic'); END")
        try { f.repo.accept(f.proposal.id, f.batch); fail("Rollback") } catch (_: android.database.sqlite.SQLiteException) {}
        assertNull(f.db.schedules().get(ProposalRules.cardId(f.proposal.id)))
        assertEquals(0, f.db.reviews().count("").first()); assertEquals("PENDING", f.db.proposals().draft(f.proposal.id)!!.decision)
        f.db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_provenance")
        val card = f.repo.accept(f.proposal.id, f.batch)
        val review = ReviewRepository(f.db); val session = review.start(false); val step = f.db.reviews().next(session)!!
        review.reveal(step.id); review.grade(step.id, 3)
        val history = f.db.reviews().event(step.id)!!
        review.edit(card, 1, "Nouvelle question", "Nouvelle réponse")
        assertEquals(history, f.db.reviews().event(step.id)); assertTrue(f.db.proposals().provenance(card)!!.humanModified)
        assertEquals("AI_EDITED", f.db.reviews().card(card)!!.origin)
    }
    @Test fun v2RoundTripPreservesProvenanceQuizAndRepeatedAcceptanceAfterRestore() = runBlocking {
        val f = fixture(); f.repo.saveDraft(f.proposal.id, "Question validée ?", "Trois.")
        val card = f.repo.accept(f.proposal.id, f.batch)
        val payload = BackupRepository(f.db).snapshot()
        val archive = BackupFormat.read(BackupFormat.bytes(payload).inputStream())
        assertEquals(2, archive.payload.formatVersion)
        val target = db(); val backups = BackupRepository(target)
        backups.restore(archive.payload)
        assertEquals(f.db.proposals().provenance(card), target.proposals().provenance(card))
        assertEquals(0, backups.restore(archive.payload).newObjects)
        val review = ReviewRepository(target); val session = review.start(false); val step = target.reviews().next(session)!!
        review.reveal(step.id); review.grade(step.id, 4)
        assertEquals(1, target.reviews().statistics(0,Long.MAX_VALUE).first().events)
        // Restored card already accepted; a fresh proposal cannot silently create another one.
        target.captures().configure(f.db.captures().config()!!)
        val source = target.captures().find(f.source.id)!!
        target.captures().update(source.copy(syncState = "SYNCED", serverUrl = f.source.serverUrl))
        val repo = ProposalRepository(target)
        repo.cache(f.batch, f.request.serverEpoch)
        val draft = target.proposals().draft(f.proposal.id)!!
        assertEquals("ACCEPTED", draft.decision)
        assertEquals(card, repo.accept(f.proposal.id, f.batch))
        assertEquals(1, target.reviews().count("").first())
    }
    @Test fun bothAcceptedOriginsRestoreWithoutConsentAndProvenanceFailureRollsBack() = runBlocking {
        val first = fixture(); first.repo.accept(first.proposal.id, first.batch)
        val second = fixture(first.db)
        second.repo.saveDraft(second.proposal.id, "Question corrigée", "Réponse corrigée")
        second.repo.accept(second.proposal.id, second.batch)
        val rejected = fixture(first.db); rejected.repo.reject(rejected.proposal.id)
        val pending = fixture(first.db)
        assertEquals("PENDING", pending.db.proposals().draft(pending.proposal.id)!!.decision)
        val p = BackupFormat.read(BackupFormat.bytes(BackupRepository(first.db).snapshot()).inputStream()).payload
        assertEquals(setOf("AI_ACCEPTED", "AI_EDITED"), p.cards.map { it.origin }.toSet())
        assertEquals(2, p.provenance.size)
        assertFalse(p.provenance.any { it.proposalId in setOf(rejected.proposal.id, pending.proposal.id) })
        val target = db(); val repo = BackupRepository(target)
        repo.restore(p); assertEquals(0, repo.restore(p).newObjects)
        val schedules = com.nikodindon.memopousse.review.scheduling.ScheduleRepository(target)
        schedules.rebuild()
        for (entry in p.provenance) {
            assertEquals(entry, target.proposals().provenance(entry.cardId))
            assertEquals("NEW", schedules.state(entry.cardId)!!.phase)
        }
        assertNull(target.captures().config()); assertTrue(target.captures().operations().isEmpty())
        for (c in p.captures) assertEquals("LOCAL_ONLY", target.captures().find(c.id)!!.syncState)
        val card = p.cards.first()
        ReviewRepository(target).edit(card.id, card.revision, "Modification locale", card.answer)
        assertTrue(repo.preview(p).conflicts > 0)
        val before = BackupRepository(target).snapshot()
        try { repo.restore(p); fail("Divergent collision") } catch (_: BackupFailure) {}
        assertEquals(before, BackupRepository(target).snapshot())
        val empty = db()
        empty.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_restored_provenance BEFORE INSERT ON review_card_provenance BEGIN SELECT RAISE(ABORT,'synthetic'); END")
        try { BackupRepository(empty).restore(p); fail("Provenance rollback") } catch (_: android.database.sqlite.SQLiteException) {}
        assertEquals(0, BackupRepository(empty).snapshot().counts.total)
    }
    @Test fun frozenV1ArchiveRestoresManualCardsAndCanBeImportedTwice() = runBlocking {
        val p = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open("backup-v1.json").use(BackupFormat::read).payload
        val target = db(); val repo = BackupRepository(target)
        repo.restore(p); assertEquals(0, repo.restore(p).newObjects)
        val card = target.reviews().candidates(false).single()
        assertEquals("MANUAL", card.origin); assertNull(target.proposals().provenance(card.id))
        assertEquals("LOCAL_ONLY", target.captures().find(card.captureId)!!.syncState)
        assertTrue(target.captures().operations().isEmpty())
    }

    @Test fun fsrsForBothAiOriginsSurvivesRestoreAndSequenceRebase() = runBlocking {
        for (modified in listOf(false,true)) {
            val f=fixture()
            if(modified) f.repo.saveDraft(f.proposal.id,"Question corrigée ?","Trois.")
            val card=f.repo.accept(f.proposal.id,f.batch)
            var time=3000L
            val reviews=ReviewRepository(f.db){time}
            for(rating in listOf(3,4,1)) {
                val session=reviews.start(false);val step=f.db.reviews().next(session)!!
                reviews.reveal(step.id);reviews.grade(step.id,rating);time+=86400000L
            }
            val schedules=com.nikodindon.memopousse.review.scheduling.ScheduleRepository(f.db)
            val expected=schedules.state(card)!!
            val payload=BackupRepository(f.db).snapshot()
            val target=db();val extra=id()
            target.captures().insert(RawCapture(extra,"Autre fixture synthétique",1000))
            val local=ReviewRepository(target){3000L};local.create(id(),extra,"Question locale ?","Réponse locale")
            val session=local.start(false);val step=target.reviews().next(session)!!;local.reveal(step.id);local.grade(step.id,3)
            val original=target.reviews().event(step.id)
            val backup=BackupRepository(target);backup.restore(payload)
            val restored=com.nikodindon.memopousse.review.scheduling.ScheduleRepository(target);restored.rebuild()
            val actual=restored.state(card)!!
            assertEquals(expected.state(),actual.state());assertEquals(expected.lastEventId,actual.lastEventId)
            assertTrue(actual.lastSequence>expected.lastSequence)
            assertEquals(f.db.proposals().provenance(card),target.proposals().provenance(card))
            assertEquals(0,backup.restore(payload).newObjects);restored.rebuild();assertEquals(actual,restored.state(card))
            assertEquals(original,target.reviews().event(step.id));assertTrue(target.captures().operations().isEmpty())
        }
    }

}
