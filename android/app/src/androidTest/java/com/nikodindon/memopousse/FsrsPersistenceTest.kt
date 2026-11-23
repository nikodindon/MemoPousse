package com.nikodindon.memopousse

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.review.scheduling.*
import com.nikodindon.memopousse.domain.fsrs.*
import com.nikodindon.memopousse.backup.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FsrsPersistenceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val names = mutableListOf<String>()
    private val databases = mutableListOf<CaptureDatabase>()
    private fun id() = UUID.randomUUID().toString()
    private fun db(name: String = "fsrs-test-${id()}.db"): CaptureDatabase {
        if (name !in names) names += name
        return Room.databaseBuilder(context,CaptureDatabase::class.java,name)
            .addMigrations(CaptureDatabase.MIGRATION_1_2,CaptureDatabase.MIGRATION_2_3,CaptureDatabase.MIGRATION_3_4,
                CaptureDatabase.MIGRATION_4_5,CaptureDatabase.MIGRATION_5_6,CaptureDatabase.MIGRATION_6_7, CaptureDatabase.MIGRATION_7_8).build().also { databases += it }
    }
    @After fun close() { databases.forEach { if(it.isOpen)it.close() };names.forEach(context::deleteDatabase) }
    private var time = 1767225600000L
    private suspend fun card(d: CaptureDatabase): String {
        val source = id();d.captures().insert(RawCapture(source,"Les poulpes ont trois cœurs. 🌱 日本",time))
        return ReviewRepository(d) { time }.create(id(),source,"Combien de cœurs ?","Trois.")
    }
    private suspend fun grade(d: CaptureDatabase, rating: Int): ReviewEvent {
        val r=ReviewRepository(d) { time };val session=r.start(false);val step=d.reviews().next(session)!!
        r.reveal(step.id);r.grade(step.id,rating);r.finish(session)
        return d.reviews().event(step.id)!!
    }
    @Test fun manualNewRevealCancelDoNotReview()=runBlocking {
        val d=db();val card=card(d);val s=ScheduleRepository(d)
        val initial=s.state(card)!!;assertEquals("NEW",initial.phase);assertNull(initial.due)
        val r=ReviewRepository(d) { time };val session=r.start(false);r.reveal(d.reviews().next(session)!!.id);r.finish(session)
        assertEquals(initial,s.state(card));assertEquals(1,s.counts(time).newCards);assertEquals(0,s.counts(time).due)
    }
    @Test fun gradeAndConcurrentRepeatHaveOneTransition()=runBlocking {
        val d=db();val card=card(d);val r=ReviewRepository(d) { time };val session=r.start(false);val step=d.reviews().next(session)!!
        r.reveal(step.id)
        coroutineScope { (1..2).map { async(Dispatchers.IO) { r.grade(step.id,3) } }.awaitAll() }
        val row=ScheduleRepository(d).state(card)!!
        assertEquals(1,d.reviews().history(card,50).first().size);assertEquals(1L,row.lastSequence);assertEquals(step.id,row.lastEventId)
        assertEquals(Fsrs().review(SchedulingState(),FsrsRating.GOOD,time).state,row.state())
        val before=row;r.grade(step.id,1);assertEquals(before,ScheduleRepository(d).state(card))
    }
    @Test fun scheduleFailureRollsBackGradeStepAndSession()=runBlocking {
        val d=db();val card=card(d);val r=ReviewRepository(d) { time };val session=r.start(false);val step=d.reviews().next(session)!!
        r.reveal(step.id)
        d.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_schedule BEFORE UPDATE ON review_schedules BEGIN SELECT RAISE(ABORT,'synthetic'); END")
        try { r.grade(step.id,3);fail() } catch (_: android.database.sqlite.SQLiteException) { }
        assertNull(d.reviews().event(step.id));assertEquals("PENDING",d.reviews().step(step.id)!!.state)
        assertEquals("ACTIVE",d.reviews().session(session)!!.state);assertEquals("NEW",ScheduleRepository(d).state(card)!!.phase)
    }
    @Test fun editResetsOnlyChangedContentAndKeepsHistory()=runBlocking {
        val d=db();val card=card(d);val event=grade(d,3);val s=ScheduleRepository(d);val before=s.state(card)
        val r=ReviewRepository(d) { time };r.edit(card,1,"Combien de cœurs ?","Trois.");assertEquals(before,s.state(card))
        r.edit(card,1,"Nouvelle question ?","Autre réponse")
        assertEquals("NEW",s.state(card)!!.phase);assertEquals(2L,s.state(card)!!.cardRevision)
        assertEquals(event,d.reviews().event(event.id));s.rebuild();assertEquals("NEW",s.state(card)!!.phase)
    }
    @Test fun tombstoneAndPhysicalDeletionCascadeSchedules()=runBlocking {
        for(tombstone in listOf(false,true)) {
            val d=db();val card=card(d);grade(d,1)
            val source=d.reviews().card(card)!!.captureId
            if(tombstone) d.captures().update(d.captures().find(source)!!.copy(deleted=true,syncState="DELETED"))
            else d.captures().delete(source)
            assertNull(d.schedules().get(card));assertNull(d.reviews().card(card));assertTrue(d.reviews().history(card,10).first().isEmpty())
            ScheduleRepository(d).rebuild();assertNull(d.schedules().get(card))
        }
    }
    @Test fun replayUsesSequenceMonotoneTimeNotRawChronology()=runBlocking {
        val d=db();val card=card(d)
        grade(d,3);time-=10000;grade(d,3);grade(d,1)
        val s=ScheduleRepository(d);val expected=s.state(card)!!;val history=d.reviews().history(card,20).first()
        assertEquals(2L,expected.clockRegressions)
        d.schedules().invalidate(card);s.rebuild();assertEquals(expected,s.state(card))
        assertEquals(history,d.reviews().history(card,20).first())
        val previous=s.state(card);s.rebuild();assertEquals(previous,s.state(card))
    }
    @Test fun chunkedReconstructionResumesAcrossDatabaseReopen()=runBlocking {
        val name="fsrs-test-${id()}.db";val d=db(name);val card=card(d)
        val session=id();d.reviews().insertSession(ReviewSession(session,time,"COMPLETE",time))
        d.withTransaction { for(i in 1..600) d.reviews().insertEvent(ReviewEvent(id(),card,session,1,time,i.toLong(),(i%4)+1,"Combien de cœurs ?","Trois.")) }
        d.schedules().invalidate(card)
        val s=ScheduleRepository(d);assertNull(s.state(card));assertEquals(1,s.counts(time).pending)
        assertTrue(s.rebuildChunk(1));assertEquals("REBUILDING",d.schedules().get(card)!!.status)
        assertEquals(256L,d.schedules().get(card)!!.lastSequence);assertNull(s.state(card));assertTrue(s.upcoming().isEmpty())
        d.close();val reopened=db(name);val resumed=ScheduleRepository(reopened);resumed.rebuild()
        val expected=resumed.state(card)!!;assertEquals(600L,expected.lastSequence)
        reopened.schedules().invalidate(card);resumed.rebuild();assertEquals(expected,resumed.state(card))
    }
    @Test fun rebuildErrorIsExplicitRecoverableAndNeverReady()=runBlocking {
        val d=db();val card=card(d);grade(d,3);d.schedules().invalidate(card)
        d.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_schedule BEFORE INSERT ON review_schedules BEGIN SELECT RAISE(ABORT,'synthetic'); END")
        val s=ScheduleRepository(d);s.rebuild();assertEquals(ReconstructionStatus.RECOVERABLE_ERROR,s.status.value);assertNull(s.state(card))
        d.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_schedule");s.rebuild();assertEquals(ReconstructionStatus.READY,s.status.value);assertNotNull(s.state(card))
    }
    @Test fun archiveV1V2RebuildHistoricDueNotImportTime()=runBlocking {
        val source=db();val card=card(source);grade(source,3);time+=600000;grade(source,3);time+=5*Fsrs.DAY;grade(source,1)
        val expected=ScheduleRepository(source).state(card)!!
        val payload=BackupRepository(source).snapshot()
        for(version in 1..2) {
            val target=db();val backup=BackupRepository(target);val archive=payload.copy(formatVersion=version)
            backup.restore(archive);assertNull(ScheduleRepository(target).state(card))
            val s=ScheduleRepository(target);s.rebuild();val actual=s.state(card)!!
            assertEquals(expected.state(),actual.state());assertEquals(expected.clockRegressions,actual.clockRegressions)
            assertEquals(expected.lastEventId,actual.lastEventId)
            backup.restore(archive);s.rebuild();assertEquals(actual,s.state(card))
            assertTrue(target.captures().operations().isEmpty());assertEquals("LOCAL_ONLY",target.captures().find(payload.captures.single().id)!!.syncState)
            val events=target.reviews().history(card,10).first();time+=20*Fsrs.DAY;grade(target,3)
            assertEquals(events.size+1,target.reviews().history(card,10).first().size)
            assertTrue(events.all { target.reviews().event(it.id)==it })
        }
    }
    @Test fun dueCountsBoundaryAndBoundedQuery()=runBlocking {
        val d=db();val card=card(d);grade(d,3);val s=ScheduleRepository(d);val due=s.state(card)!!.due!!
        assertEquals(0,s.counts(due-1).due);assertEquals(1,s.counts(due).due);assertEquals(1,s.counts(due).learning)
        assertEquals(listOf(card),s.upcoming(1).map{it.cardId})
    }
}
