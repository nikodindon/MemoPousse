package com.nikodindon.memopousse

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.review.daily.*
import com.nikodindon.memopousse.review.scheduling.*
import com.nikodindon.memopousse.backup.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import androidx.lifecycle.viewModelScope
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class DailySelectionTest {
    private val context:Context=ApplicationProvider.getApplicationContext()
    private val names=mutableListOf<String>();private val databases=mutableListOf<CaptureDatabase>()
    private fun db(name:String="daily-test-${DailyFixtures.id()}"):CaptureDatabase {
        names.add(name)
        return Room.databaseBuilder(context,CaptureDatabase::class.java,name).build().also { databases.add(it) }
    }
    @After fun cleanup() { databases.forEach { it.close() };names.distinct().forEach(context::deleteDatabase) }
    private val at=DailyFixtures.AT
    private val fp=com.nikodindon.memopousse.domain.fsrs.Fsrs().fingerprint
    private suspend fun selected(d:CaptureDatabase,session:String?):List<String> = if(session==null) emptyList() else d.openHelper.writableDatabase.query("SELECT cardId FROM review_steps WHERE sessionId=? ORDER BY position",arrayOf(session)).use { c->buildList { while(c.moveToNext())add(c.getString(0)) } }
    private suspend fun rejected(block:suspend()->Unit) { try { block();fail("Expected calendar not ready") }catch(_:CalendarNotReady){} }

    @Test fun countsDistinguishDueOverdueNewAndFuture()=runBlocking<Unit> {
        val d=db();val s=ScheduleRepository(d);val r=DailyRepository(d,s)
        DailyFixtures.card(d,"REVIEW",at-86400000)
        DailyFixtures.card(d,"LEARNING",at)
        DailyFixtures.card(d,"RELEARNING",at+1000)
        DailyFixtures.card(d)
        val snapshot=r.snapshot(at,ZoneId.of("UTC"));val c=snapshot.counts
        assertEquals(4,c.total);assertEquals(0,c.pending);assertEquals(2,c.due);assertEquals(1,c.overdue)
        assertEquals(1,c.future);assertEquals(1,c.newCards);assertEquals(1,c.learning);assertEquals(1,c.relearning)
        assertEquals(1,snapshot.future.sumOf { it.cards })
    }
    @Test fun duePriorityThenOldestThenStableUuid()=runBlocking<Unit> {
        val d=db();val r=ReviewRepository(d){at}
        val review=DailyFixtures.card(d,"REVIEW",at-100000,id=DailyFixtures.stable(1))
        val learning=DailyFixtures.card(d,"LEARNING",at-1000,id=DailyFixtures.stable(2))
        val relapseB=DailyFixtures.card(d,"RELEARNING",at,id=DailyFixtures.stable(4))
        val relapseA=DailyFixtures.card(d,"RELEARNING",at,id=DailyFixtures.stable(3))
        val relapseOld=DailyFixtures.card(d,"RELEARNING",at-1000,id=DailyFixtures.stable(5))
        assertEquals(listOf(relapseOld,relapseA,relapseB,learning,review),selected(d,r.startDueReview(at)))
    }
    @Test fun thirtyDueOnlyNoDuplicateAndUnselectedDatesUnchanged()=runBlocking<Unit> {
        val d=db();val ids=mutableListOf<String>()
        d.withTransaction { repeat(80){ids+=DailyFixtures.card(d,"REVIEW",at-it*1000,id=DailyFixtures.stable(it+1))} }
        val before=ids.associateWith { d.schedules().get(it) }
        val r=ReviewRepository(d){at};val chosen=selected(d,r.startDueReview(at))
        assertEquals(30,chosen.size);assertEquals(30,chosen.toSet().size)
        assertEquals(ids.reversed().take(30),chosen)
        for(id in ids)assertEquals(before[id],d.schedules().get(id))
    }
    @Test fun newFiveSortedByCreationAndUuidAllAcceptedOrigins()=runBlocking<Unit> {
        val d=db();val ids=mutableListOf<String>()
        d.withTransaction { for(i in 10 downTo 1)ids+=DailyFixtures.card(d,id=DailyFixtures.stable(i),created=if(i<=5)1000 else 2000,
            origin=when(i%3){0->"AI_ACCEPTED";1->"AI_EDITED";else->"MANUAL"}) }
        val r=ReviewRepository(d){at};val chosen=selected(d,r.startNewCards())
        assertEquals(ids.sorted().take(5),chosen)
        r.finish(d.reviews().active()!!.id)
        assertEquals(5,selected(d,r.startNewCards()).size) // Per-session cap, not a daily quota.
    }
    @Test fun futureNeverSelectedEvenOneMillisecondAhead()=runBlocking<Unit> {
        val d=db();val future=DailyFixtures.card(d,"REVIEW",at+1)
        DailyFixtures.card(d)
        val now=DailyFixtures.card(d,"LEARNING",at)
        assertEquals(listOf(now),selected(d,ReviewRepository(d){at}.startDueReview(at)))
        assertFalse(selected(d,d.reviews().active()!!.id).contains(future))
    }
    @Test fun everyInvalidProjectionBlocksPartialDailySelection()=runBlocking<Unit> {
        val d=db();val r=ReviewRepository(d){at}
        DailyFixtures.card(d,"REVIEW",at)
        val bad=DailyFixtures.card(d)
        val original=d.schedules().get(bad)!!
        for(row in listOf(original.copy(status="REBUILDING"),original.copy(cardRevision=2),original.copy(fingerprint="old"),original.copy(lastEventId="old"))) {
            d.schedules().update(row)
            assertEquals(1,d.daily().counts(fp,at,at).pending)
            rejected { r.startDueReview(at) };rejected { r.startNewCards() }
            assertNull(d.reviews().active())
        }
        d.schedules().invalidate(bad);rejected { r.startDueReview(at) }
        ScheduleRepository(d).rebuild();assertEquals(1,selected(d,r.startDueReview(at)).size)
    }
    @Test fun deletedSourceExcludedAndStaleNewerEventInvalidatesCursor()=runBlocking<Unit> {
        val d=db();val id=DailyFixtures.card(d,"REVIEW",at);val card=d.reviews().card(id)!!
        val old=d.schedules().get(id)!!;val original=d.reviews().event(old.lastEventId)!!
        d.reviews().insertEvent(original.copy(id=DailyFixtures.id(),sequence=original.sequence+1))
        assertEquals(1,d.daily().counts(fp,at,at).pending)
        rejected { ReviewRepository(d){at}.startDueReview(at) }
        d.captures().update(d.captures().find(card.captureId)!!.copy(deleted=true))
        assertEquals(0,d.daily().counts(fp,at,at).total)
        assertTrue(selected(d,ReviewRepository(d){at}.startDueReview(at)).isEmpty())
    }
    @Test fun emptySessionIsCompleteNotErrorAndCreatesNoGrades()=runBlocking<Unit> {
        val d=db();val r=ReviewRepository(d){at}
        for(session in listOf(r.startDueReview(at),r.startNewCards())) {
            assertNull(session)
            assertTrue(selected(d,session).isEmpty())
        }
        assertEquals(0,d.reviews().statistics(0,Long.MAX_VALUE).first().events)
    }
    @Test fun simultaneousStartsReuseOneActiveSelectionAndReveal()=runBlocking<Unit> {
        val d=db();val r=ReviewRepository(d){at};val due=DailyFixtures.card(d,"REVIEW",at);DailyFixtures.card(d)
        val first=r.startDueReview(at)!!;val step=d.reviews().next(first)!!;r.reveal(step.id)
        val ids=coroutineScope { listOf(async(Dispatchers.IO){r.startNewCards()},async(Dispatchers.IO){r.startDueReview(at)},async(Dispatchers.IO){r.start(false)}).awaitAll() }
        assertEquals(setOf(first),ids.toSet());assertEquals(listOf(due),selected(d,first));assertTrue(d.reviews().step(step.id)!!.revealed)
    }
    @Test fun simultaneousFirstStartsHaveOneSession()=runBlocking<Unit> {
        val d=db();DailyFixtures.card(d,"REVIEW",at);val r=ReviewRepository(d){at}
        val ids=coroutineScope { (1..2).map { async(Dispatchers.IO){r.startDueReview(at)} }.awaitAll() }
        assertEquals(1,ids.toSet().size);assertEquals(1,selected(d,ids.first()).size)
    }
    @Test fun fixedSessionSurvivesReopenAndNewCardsStayOutside()=runBlocking<Unit> {
        val name="daily-test-${DailyFixtures.id()}";val d=db(name);val r=ReviewRepository(d){at}
        DailyFixtures.card(d);val session=r.startNewCards()!!;val original=selected(d,session);val step=d.reviews().next(session)!!
        r.reveal(step.id);DailyFixtures.card(d);assertEquals(original,selected(d,session))
        d.close();val reopened=db(name);val reused=ReviewRepository(reopened){at}.startNewCards()
        assertEquals(session,reused);assertEquals(original,selected(reopened,reused));assertTrue(reopened.reviews().step(step.id)!!.revealed)
    }
    @Test fun shortStepBecomesDueOnlyAtItsBoundaryAndFreeModeRemains()=runBlocking<Unit> {
        val d=db();var now=at;val r=ReviewRepository(d){now};val card=DailyFixtures.card(d)
        val session=r.startNewCards()!!;val step=d.reviews().next(session)!!;r.reveal(step.id);r.grade(step.id,3)
        val due=d.schedules().get(card)!!.due!!
        assertTrue(selected(d,r.startDueReview(due-1)).isEmpty())
        assertEquals(listOf(card),selected(d,r.startDueReview(due)))
        r.finish(d.reviews().active()!!.id)
        assertEquals(listOf(card),selected(d,r.start(false))) // Voluntary early/free review preserved.
    }
    @Test fun editAndSourceDeletionDoNotGradeNewContent()=runBlocking<Unit> {
        val d=db();val r=ReviewRepository(d){at};val edited=DailyFixtures.card(d,"REVIEW",at);val removed=DailyFixtures.card(d,"REVIEW",at)
        val session=r.startDueReview(at)!!;val step=d.reviews().next(session)!!
        val source=d.reviews().card(removed)!!.captureId
        r.edit(edited,1,"Contenu corrigé ?","Correction")
        d.captures().update(d.captures().find(source)!!.copy(deleted=true))
        assertTrue(d.reviews().next(session)==null)
        assertEquals("NEW",d.schedules().get(edited)!!.phase);assertNull(d.schedules().get(removed))
        assertNull(d.reviews().event(step.id))
    }
    @Test fun futureBucketsUseLocalCalendarAcrossDstAndMidnight()=runBlocking<Unit> {
        val d=db();val zone=ZoneId.of("Europe/Paris");val time=java.time.Instant.parse("2026-03-29T12:00:00Z").toEpochMilli()
        val w=ReviewWindow.at(time,zone)
        for(due in listOf(w.todayEnd-1,w.todayEnd,w.tomorrowEnd,w.weekEnd)) DailyFixtures.card(d,"REVIEW",due)
        val rows=DailyRepository(d,ScheduleRepository(d)).snapshot(time,zone).future
        assertEquals(listOf(0,1,2,3),rows.map { it.bucket });assertTrue(rows.all { it.cards==1&&it.nextDue>time })
        assertEquals(0,DailyRepository(d,ScheduleRepository(d)).snapshot(time,zone).counts.due)
    }
    @Test fun restoreRebuildAndRebasePreserveDailyEligibility()=runBlocking<Unit> {
        val source=db();val card=DailyFixtures.card(source,"REVIEW",at-1000)
        val backup=BackupRepository(source).snapshot()
        for(version in 1..2) {
            val target=db();DailyFixtures.card(target,"REVIEW",at+100000)
            val p=backup.copy(formatVersion=version)
            val b=BackupRepository(target);b.restore(p)
            assertEquals(1,target.daily().pendingCount(fp))
            val s=ScheduleRepository(target);s.rebuild();val expected=s.state(card)!!
            assertEquals(0,b.restore(p).newObjects);s.rebuild();assertEquals(expected,s.state(card))
            assertEquals(2,target.reviews().statistics(0,Long.MAX_VALUE).first().events)
            assertTrue(target.captures().operations().isEmpty());assertEquals("LOCAL_ONLY",target.captures().find(p.captures.single().id)!!.syncState)
        }
    }
    @Test fun canonicalPendingOverridesInstanceReadyAndRecoveryCanRetry()=runBlocking<Unit> {
        val d=db();val card=DailyFixtures.card(d);val schedules=ScheduleRepository(d);schedules.rebuild()
        assertEquals(ReconstructionStatus.READY,schedules.status.value)
        d.schedules().invalidate(card)
        val vm=DailyViewModel(DailyRepository(d,schedules),{at},{ZoneId.of("UTC")})
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Default);val collection=scope.launch { vm.state.collect() }
        try {
            val pending=withTimeout(10000){vm.state.first { it.phase==CalendarPhase.REBUILDING }}
            assertEquals(1,pending.snapshot!!.counts.pending)
            d.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_daily BEFORE INSERT ON review_schedules BEGIN SELECT RAISE(ABORT,'synthetic'); END")
            schedules.rebuild()
            withTimeout(10000){vm.state.first { it.phase==CalendarPhase.RECOVERABLE_ERROR }}
            d.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_daily");vm.retry()
            val ready=withTimeout(10000){vm.state.first { it.phase==CalendarPhase.READY }}
            assertEquals(1,ready.snapshot!!.counts.newCards)
        }finally { collection.cancelAndJoin();scope.cancel();vm.viewModelScope.cancel() }
    }
    @Test fun clockZoneInvalidTimeAndForegroundRefreshDoNotRewriteDates()=runBlocking<Unit> {
        val d=db();val card=DailyFixtures.card(d,"REVIEW",at+1000)
        var time=at;var zone=ZoneId.of("UTC")
        val vm=DailyViewModel(DailyRepository(d,ScheduleRepository(d)),{time},{zone})
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Default);val job=scope.launch { vm.state.collect() }
        val before=d.schedules().get(card)
        try {
            val initial=withTimeout(10000){vm.state.first { it.phase==CalendarPhase.READY }}
            assertEquals(0,initial.snapshot!!.counts.due);assertEquals(1,initial.snapshot.counts.future)
            time=at+1000;vm.refresh()
            val due=withTimeout(10000){vm.state.first { it.snapshot?.window?.at==time }}
            assertEquals(1,due.snapshot!!.counts.due)
            time=at-86400000;zone=ZoneId.of("Asia/Tokyo");vm.refresh()
            val changed=withTimeout(10000){vm.state.first { it.snapshot?.window?.zone==zone.id&&it.snapshot.window.at==time }}
            assertEquals(0,changed.snapshot!!.counts.due);assertEquals(before,d.schedules().get(card))
            time=-1;vm.refresh()
            val invalid=withTimeout(10000){vm.state.first { it.phase==CalendarPhase.RECOVERABLE_ERROR }}
            assertNull(invalid.snapshot)
            time=at;vm.refresh();withTimeout(10000){vm.state.first { it.phase==CalendarPhase.READY }}
        }finally { job.cancelAndJoin();scope.cancel();vm.viewModelScope.cancel() }
    }

    @Test fun incoherentDerivedCursorOrPhaseCanBeRebuiltWithoutChangingEvents()=runBlocking<Unit> {
        val d=db();val card=DailyFixtures.card(d)
        val original=d.schedules().get(card)!!
        for(row in listOf(original.copy(lastEventId="missing"),original.copy(phase="UNKNOWN"))) {
            d.schedules().update(row)
            assertEquals(1,d.daily().pendingCount(fp))
            val schedules=ScheduleRepository(d)
            withTimeout(10000){schedules.rebuild()}
            assertEquals("NEW",schedules.state(card)!!.phase)
            assertEquals(0,d.reviews().history(card,10).first().size)
            assertEquals(0,d.daily().pendingCount(fp))
        }
    }

    @Test fun activeFreeSessionIsResumedWithoutReclassifyingItsFutureCards()=runBlocking<Unit> {
        val d=db();val future=DailyFixtures.card(d,"REVIEW",at+86400000)
        val r=ReviewRepository(d){at};val free=r.start(false)
        assertEquals(free,r.startDueReview(at));assertEquals(listOf(future),selected(d,free))
        r.finish(free)
        assertNull(r.startDueReview(at)) // A newly created due selection never includes this future card.
    }

}
