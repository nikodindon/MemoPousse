package com.nikodindon.memopousse

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nikodindon.memopousse.data.CaptureDatabase
import com.nikodindon.memopousse.domain.reminders.*
import com.nikodindon.memopousse.reminders.*
import com.nikodindon.memopousse.review.daily.*
import com.nikodindon.memopousse.review.scheduling.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.time.*
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ReminderRuntimeTest {
    private val app=ApplicationProvider.getApplicationContext<MemoPousseApplication>()
    private val dir=File(app.noBackupFilesDir,"reminder-runtime-${UUID.randomUUID()}").also { it.mkdirs() }
    private val db=Room.inMemoryDatabaseBuilder(app,CaptureDatabase::class.java).build()
    private val store=ReminderStore(File(dir,"prefs"))
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var now=Instant.parse("2026-11-23T18:00:00Z")
    private var zone=ZoneId.of("Europe/Paris")
    private class Fake : ReminderEffects {
        var granted=ReminderPermission.GRANTED;var calls=0;var cancelled=0;var crash=false
        var generation=0L;var token="";var at:Instant?=null
        var onPermission: (() -> Unit)?=null
        override fun permission():ReminderPermission { onPermission?.invoke();return granted }
        override fun prepareChannel() {}
        override suspend fun schedule(at:Instant,generation:Long,configuration:String,successor:Boolean) { this.at=at;this.generation=generation;token=configuration }
        override fun cancelWork() { at=null }
        override fun cancelNotification() { cancelled++ }
        override fun publish():Boolean { calls++;if(crash) error("synthetic interruption");return true }
    }
    private val effects=Fake()
    private fun runtime()=ReminderRuntime(store,DailyRepository(db,ScheduleRepository(db)),effects,scope,{now},{zone})
    private var runtime=runtime()
    @After fun cleanup() { scope.cancel();db.close();dir.deleteRecursively() }
    private suspend fun activate(due:Long=now.toEpochMilli()):String {
        val card=DailyFixtures.card(db,"REVIEW",due);runtime.activate();return card
    }
    private suspend fun execute() { runtime.execute(effects.generation,effects.token) }
    @Test fun upgradeEnabled06ADoesNotAuthorizeRealDelivery()=runBlocking {
        store.load();store.update { it.copy(enabled=true) };DailyFixtures.card(db,"REVIEW",now.toEpochMilli())
        runtime.reconcile(true);assertNull(db.reminders().activation());assertNull(effects.at);assertEquals(0,effects.calls)
    }
    @Test fun explicitActivationAndTwoWorkersOnlyPublishOnce()=runBlocking {
        activate();val g=effects.generation;val t=effects.token
        coroutineScope { (1..8).map { async { runtime.execute(g,t) } }.awaitAll() }
        assertEquals(1,effects.calls);assertEquals("PUBLISHED",db.reminders().latest()!!.state)
    }
    @Test fun crashAfterSimulatedNotifyIsNeverReplayedOnRestart()=runBlocking {
        activate();val g=effects.generation;val t=effects.token;effects.crash=true;execute()
        assertEquals(1,effects.calls);assertEquals("CONSUMED",db.reminders().latest()!!.state)
        effects.crash=false;runtime=runtime();runtime.execute(g,t)
        assertEquals(1,effects.calls);assertEquals("UNCERTAIN",db.reminders().latest()!!.state)
        assertNull(db.reminders().latest()!!.publishedAt)
    }
    @Test fun consentDisabledAndOldGenerationAreRejected()=runBlocking {
        activate();val old=effects.generation;val token=effects.token
        runtime.revoke();assertFalse(runtime.state.value.enabled)
        withTimeout(5000) { while(db.reminders().activation()?.enabled!=false) delay(10) }
        runtime.activate();runtime.execute(old,token);assertEquals(0,effects.calls)
    }
    @Test fun permissionDeniedUnknownRevokedAndChannelBlockedDoNotSend()=runBlocking {
        activate();val g=effects.generation;val token=effects.token
        for(p in listOf(ReminderPermission.DENIED,ReminderPermission.UNKNOWN)) {
            effects.granted=p;runtime.execute(g,token);assertEquals(0,effects.calls);assertNull(db.reminders().latest())
        }
        // Channel-disabled maps to DENIED through the Android permission adapter.
        effects.granted=ReminderPermission.DENIED;runtime.reconcile(true);assertNull(effects.at)
    }
    @Test fun newCardsAloneNeverSchedule()=runBlocking {
        DailyFixtures.card(db);runtime.activate();assertNull(effects.at);execute();assertEquals(0,effects.calls)
    }
    @Test fun dueReviewedBeforeWorkerExecutionDoesNotSend()=runBlocking {
        val card=activate();db.schedules().update(db.schedules().get(card)!!.copy(due=now.plusSeconds(86400).toEpochMilli()))
        execute();assertEquals(0,effects.calls);assertEquals(now.plusSeconds(86400),effects.at)
    }
    @Test fun futureCardInsideWindowIsAnticipatedWithoutReopening()=runBlocking {
        val future=now.plusSeconds(1800);activate(future.toEpochMilli());assertEquals(future,effects.at)
        now=future;execute();assertEquals(1,effects.calls)
    }
    @Test fun futureCardTomorrowIsScheduled()=runBlocking {
        activate(now.plusSeconds(86400).toEpochMilli());assertEquals(now.plusSeconds(86400),effects.at)
    }
    @Test fun missedWindowDoesNotCatchUp()=runBlocking {
        activate();now=now.plusSeconds(10800);execute();assertEquals(0,effects.calls);assertEquals(Instant.parse("2026-11-24T18:00:00Z"),effects.at)
    }
    @Test fun snoozeVacationAndConfigurationObsolescenceBlockOldWork()=runBlocking {
        activate();val g=effects.generation;val t=effects.token
        store.update { it.copy(snoozeUntil=now.plusSeconds(86400)) };runtime.preferencesChanged()
        runtime.execute(g,t);assertEquals(0,effects.calls);assertEquals(now.plusSeconds(86400),effects.at)
        store.update { it.copy(vacationEnabled=true) };runtime.preferencesChanged();assertNull(effects.at)
    }
    @Test fun incompleteProjectionAndReconstructionCompletionDoNotSendImmediately()=runBlocking {
        val card=activate();db.schedules().invalidate(card);runtime.reconcile();assertNull(effects.at)
        ScheduleRepository(db).rebuild();runtime.reconcile();assertEquals(now.plusSeconds(86400),effects.at);assertEquals(0,effects.calls)
    }
    @Test fun activeSessionIsNotModifiedByNotification()=runBlocking {
        activate();val review=com.nikodindon.memopousse.review.ReviewRepository(db){now.toEpochMilli()}
        val session=review.startDueReview()!!;val step=db.reviews().next(session)
        execute();assertEquals(1,effects.calls);assertEquals(step,db.reviews().next(session));assertEquals(session,db.reviews().active()!!.id)
    }
    @Test fun storageErrorBlocksSchedulingAndSend()=runBlocking {
        activate();val g=effects.generation;val t=effects.token
        File(dir,"prefs").writeBytes(byteArrayOf(1,2,3));store.load()
        runtime.execute(g,t);runtime.reconcile(true);assertEquals(0,effects.calls);assertNull(effects.at);assertTrue(runtime.state.value.error)
    }
    @Test fun revocationAtFinalPermissionCheckBlocksNotify()=runBlocking {
        activate();var reads=0
        effects.onPermission={ reads++;if(reads==3) { effects.onPermission=null;runtime.revoke() } }
        execute();assertTrue(reads>=3);assertEquals(0,effects.calls)
    }
    @Test fun clockRegressionAndTimezoneChangesNeverResetFrequency()=runBlocking {
        activate();execute();assertEquals(1,effects.calls)
        now=now.minusSeconds(86400);runtime.reconcile(true);execute();assertEquals(1,effects.calls)
        now=now.plusSeconds(86401);zone=ZoneId.of("Asia/Tokyo");runtime.reconcile(true);execute();assertEquals(1,effects.calls)
    }
    @Test fun thousandsOfNewCardsDoNotMaskFirstReviewedFutureCard()=runBlocking {
        db.withTransaction {
            repeat(3000) { DailyFixtures.card(db,source="synthetic-shared-source") }
            DailyFixtures.card(db,"REVIEW",now.plusSeconds(1800).toEpochMilli())
        }
        runtime.activate();assertEquals(now.plusSeconds(1800),effects.at);assertEquals(0,effects.calls)
    }
    @Test fun revokeDuringReservationInvalidatesItImmediatelyAndDurably()=runBlocking {
        activate();val g=effects.generation;val row=db.reminders().reserve(now,zone,g)!!
        runtime.revoke();assertFalse(runtime.state.value.enabled)
        withTimeout(5000) { while(db.reminders().attempt(row.id)!!.state=="RESERVED") delay(10) }
        assertEquals(0,db.reminders().consume(row.id,g,now.toEpochMilli()));assertEquals(0,effects.calls)
        assertTrue(effects.cancelled>0)
    }
    @Test fun registryWriteFailureStillPersistsPreferenceRevocationAndReportsError()=runBlocking {
        activate();db.openHelper.writableDatabase.execSQL("DROP TABLE reminder_activation")
        runtime.revoke()
        withTimeout(5000) { while(!runtime.state.value.error) delay(10) }
        val reopened=ReminderStore(File(dir,"prefs"));reopened.load()
        assertFalse((reopened.state.value as ReminderStorageState.Ready).preferences.enabled)
        assertEquals(0,effects.calls);assertNull(effects.at)
    }
    @Test fun freshInstallAndPedagogicalRestoreDoNotRestoreDeliveryState()=runBlocking {
        val original=Room.inMemoryDatabaseBuilder(app,CaptureDatabase::class.java).build()
        try {
            DailyFixtures.card(original);original.reminders().configure(true)
            val backup=com.nikodindon.memopousse.backup.BackupRepository(original).snapshot()
            for(version in 1..2) {
                com.nikodindon.memopousse.backup.BackupRepository(db).restore(backup.copy(formatVersion=version))
                assertNull(db.reminders().activation());assertNull(db.reminders().latest())
            }
            runtime.reconcile(true);assertFalse(runtime.state.value.enabled);assertNull(effects.at)
        } finally { original.close() }
    }
}
