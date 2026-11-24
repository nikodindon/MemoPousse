package com.nikodindon.memopousse

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.*
import com.nikodindon.memopousse.data.CaptureDatabase
import com.nikodindon.memopousse.domain.reminders.*
import com.nikodindon.memopousse.reminders.*
import com.nikodindon.memopousse.review.daily.DailyRepository
import com.nikodindon.memopousse.review.scheduling.ScheduleRepository
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.time.*
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Real app WorkManager and Worker lifecycle; synthetic Room/file, simulated permission/publication.
 * Never changes global WorkManager configuration, production unique work, channel or OS permission. */
@RunWith(AndroidJUnit4::class)
class ReminderWorkManagerTest {
    private val app=ApplicationProvider.getApplicationContext<MemoPousseApplication>()
    private val key=UUID.randomUUID().toString()
    private val work="reminder-running-fixture-$key"
    private val dbName="$work.db"
    private val directory=File(app.noBackupFilesDir,work).also { it.mkdirs() }
    private var db=Room.databaseBuilder(app,CaptureDatabase::class.java,dbName).build()
    private val store=ReminderStore(File(directory,"preferences"))
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val wm=WorkManager.getInstance(app)
    private var now=Instant.parse("2026-11-24T18:00:00Z")
    private val zone=ZoneId.of("Europe/Paris")
    private val gates=ConcurrentHashMap<UUID,CompletableDeferred<Unit>>()
    private val calls=AtomicInteger()
    private val executing=AtomicInteger()
    private var token=""
    private var generation=0L
    private var permission=ReminderPermission.GRANTED
    private val android=AndroidReminderEffects(app,work,{ data ->
        OneTimeWorkRequestBuilder<ReminderFixtureWorker>().setBackoffCriteria(BackoffPolicy.LINEAR,10,TimeUnit.SECONDS).setInputData(Data.Builder().putAll(data).putString("fixture",key).build())
    },{now})
    private val effects=object:ReminderEffects {
        override fun permission()=permission
        override fun prepareChannel() {}
        override suspend fun schedule(at:Instant,generation:Long,configuration:String,successor:Boolean) {
            this@ReminderWorkManagerTest.generation=generation;token=configuration
            android.schedule(at,generation,configuration,successor)
        }
        override fun cancelWork()=android.cancelWork()
        override fun cancelNotification() {}
        override fun publish():Boolean { calls.incrementAndGet();return true }
    }
    private fun createRuntime()=ReminderRuntime(store,DailyRepository(db,ScheduleRepository(db)),effects,scope,{now},{zone})
    private var runtime=createRuntime()
    private fun install(handler:suspend (ReminderFixtureWorker)->ListenableWorker.Result) {
        ReminderFixtureWorker.fixtures[key]={ worker ->
            executing.incrementAndGet()
            try { handler(worker) } finally { executing.decrementAndGet() }
        }
    }
    private suspend fun pause(worker:ReminderFixtureWorker) {
        val gate=CompletableDeferred<Unit>();gates[worker.id]=gate;gate.await()
    }
    private suspend fun deliver(worker:ReminderFixtureWorker) {
        runtime.execute(worker.inputData.getLong("generation",-1),worker.inputData.getString("configuration").orEmpty())
    }
    @Before fun fixture() { install { worker -> pause(worker);deliver(worker);ListenableWorker.Result.success() } }
    @After fun cleanup()=runBlocking<Unit> {
        wm.cancelUniqueWork(work).result.get()
        withTimeout(10000) { while(wm.getWorkInfosForUniqueWork(work).get().any { !it.state.isFinished }) delay(20) }
        withTimeout(15000) { while(executing.get()!=0) delay(20) }
        ReminderFixtureWorker.fixtures.remove(key)
        scope.cancel();db.close();app.deleteDatabase(dbName);directory.deleteRecursively()
    }
    private fun infos()=wm.getWorkInfosForUniqueWork(work).get()
    private suspend fun running():WorkInfo=withTimeout(15000) {
        var info:WorkInfo?
        do { info=infos().firstOrNull { it.state==WorkInfo.State.RUNNING && gates.containsKey(it.id) };if(info==null) delay(20) } while(info==null)
        info
    }
    private suspend fun finished(id:UUID, timeout:Long=15000):WorkInfo=withTimeout(timeout) {
        var info:WorkInfo
        do { info=checkNotNull(wm.getWorkInfoById(id).get());if(!info.state.isFinished) delay(20) } while(!info.state.isFinished)
        info
    }
    private suspend fun start():WorkInfo {
        DailyFixtures.card(db,"REVIEW",now.toEpochMilli());runtime.activate();return running()
    }
    @Test fun validRunningSurvivesTwoColdStartReconciliationsAndPublishesOnce()=runBlocking {
        val first=start()
        // Same path as Application.onCreate, while WM is RUNNING but execute has not acquired its mutex.
        runtime=createRuntime()
        runtime.reconcile();runtime.reconcile()
        assertEquals("Cold reconciliation must preserve the live worker ID",WorkInfo.State.RUNNING,wm.getWorkInfoById(first.id).get()?.state)
        gates.getValue(first.id).complete(Unit)
        assertEquals(WorkInfo.State.SUCCEEDED,finished(first.id).state)
        assertEquals(1,calls.get());assertEquals("PUBLISHED",db.reminders().latest()!!.state)
        assertEquals(1,infos().count { !it.state.isFinished }) // one deferred successor, not a second delivery
        runtime.execute(generation,token);assertEquals(1,calls.get())
        assertEquals(1,infos().count { !it.state.isFinished })
    }

    @Test fun enqueuedIsKeptAndEarlierCandidateIsUpdatedWithoutChangingId()=runBlocking<Unit> {
        DailyFixtures.card(db,"REVIEW",now.plusSeconds(172800).toEpochMilli());runtime.activate()
        val first=infos().single { !it.state.isFinished };assertEquals(WorkInfo.State.ENQUEUED,first.state)
        runtime.reconcile();runtime.reconcile()
        assertEquals(first.id,infos().single { !it.state.isFinished }.id)
        DailyFixtures.card(db,"REVIEW",now.plusSeconds(86400).toEpochMilli());runtime.reconcile()
        val advanced=infos().single { !it.state.isFinished }
        assertEquals(first.id,advanced.id);assertEquals(WorkInfo.State.ENQUEUED,advanced.state)
        assertEquals(first.generation+1,advanced.generation)
        assertEquals(86400000L,advanced.initialDelayMillis)
        assertEquals(0,calls.get())
    }
    @Test fun blockedSuccessorSurvivesRepeatedReconciliationAndIsNotMultiplied()=runBlocking<Unit> {
        val parent=start();effects.schedule(now.plusSeconds(86400),generation,token,true)
        val child=infos().single { it.state==WorkInfo.State.BLOCKED }
        repeat(3) { runtime.reconcile() }
        assertEquals(WorkInfo.State.BLOCKED,wm.getWorkInfoById(child.id).get()?.state)
        assertEquals(2,infos().count { !it.state.isFinished })
        gates.getValue(parent.id).complete(Unit);assertEquals(WorkInfo.State.SUCCEEDED,finished(parent.id).state)
        assertEquals(1,calls.get());assertEquals(child.id,infos().single { !it.state.isFinished }.id)
    }
    @Test fun workManagerUpdateOfAlreadyRunningRequestDoesNotInterruptIt()=runBlocking<Unit> {
        val current=start()
        val data=workDataOf("fixture" to key,"generation" to generation,"configuration" to token)
        val update=OneTimeWorkRequestBuilder<ReminderFixtureWorker>().setId(current.id).setInputData(data)
            .setInitialDelay(86400,TimeUnit.SECONDS).addTag("generation:$generation").addTag("configuration:$token")
            .addTag("candidate:${now.plusSeconds(86400).toEpochMilli()}").build()
        assertEquals(WorkManager.UpdateResult.APPLIED_FOR_NEXT_RUN,wm.updateWork(update).get())
        assertEquals(WorkInfo.State.RUNNING,wm.getWorkInfoById(current.id).get()?.state)
        gates.getValue(current.id).complete(Unit);assertEquals(WorkInfo.State.SUCCEEDED,finished(current.id).state)
        assertEquals(1,calls.get())
    }
    @Test fun obsoleteRunningGenerationIsReplacedAndCannotDeliver()=runBlocking<Unit> {
        val old=start();val oldGeneration=generation;val oldToken=token
        runtime.preferencesChanged() // explicit new durable generation, even with equal civil settings
        val current=running();assertNotEquals(old.id,current.id);assertTrue(generation>oldGeneration)
        assertTrue(wm.getWorkInfoById(old.id).get()?.state?.isFinished!=false)
        runtime.execute(oldGeneration,oldToken);assertEquals(0,calls.get())
        gates.getValue(current.id).complete(Unit);assertEquals(WorkInfo.State.SUCCEEDED,finished(current.id).state)
        assertEquals(1,calls.get())
    }
    @Test fun hourChangeReplacesObsoleteRunningWithNewDeferredConfiguration()=runBlocking<Unit> {
        val old=start();store.update { it.copy(preferredTime=LocalTime.of(20,0)) };runtime.preferencesChanged()
        assertTrue(wm.getWorkInfoById(old.id).get()?.state?.isFinished!=false)
        val next=infos().single { !it.state.isFinished }
        assertNotEquals(old.id,next.id);assertEquals(WorkInfo.State.ENQUEUED,next.state)
        assertTrue(next.tags.contains("candidate:${now.plusSeconds(3600).toEpochMilli()}"));assertEquals(0,calls.get())
    }
    @Test fun revocationImmediatelyCancelsRunningAndPreventsDelivery()=runBlocking<Unit> {
        val old=start();val g=generation;val t=token;runtime.revoke()
        withTimeout(10000) { while(infos().any { !it.state.isFinished } || db.reminders().activation()?.enabled!=false) delay(20) }
        runtime.execute(g,t);assertEquals(0,calls.get());assertNull(db.reminders().latest())
        assertTrue(wm.getWorkInfoById(old.id).get()?.state?.isFinished!=false)
    }
    @Test fun permissionRevokedWhileRunningCancelsWithoutPublishing()=runBlocking<Unit> {
        val current=start();permission=ReminderPermission.DENIED;runtime.reconcile()
        withTimeout(10000) { while(infos().any { !it.state.isFinished }) delay(20) }
        assertEquals(0,calls.get());assertNull(db.reminders().latest())
        assertTrue(wm.getWorkInfoById(current.id).get()?.state?.isFinished!=false)
    }
    @Test fun newlyDueCardIsReadByRunningWorkerWithoutReplacement()=runBlocking<Unit> {
        val oldCard=DailyFixtures.card(db,"REVIEW",now.toEpochMilli());runtime.activate();val current=running()
        db.schedules().update(db.schedules().get(oldCard)!!.copy(due=now.plusSeconds(86400).toEpochMilli()))
        DailyFixtures.card(db,"REVIEW",now.toEpochMilli())
        runtime.reconcile(true);runtime.reconcile()
        assertEquals(WorkInfo.State.RUNNING,wm.getWorkInfoById(current.id).get()?.state)
        gates.getValue(current.id).complete(Unit);finished(current.id);assertEquals(1,calls.get())
    }
    @Test fun failureBeforeConsumptionAllowsFreshWorkAndOnePublication()=runBlocking<Unit> {
        val attempts=AtomicInteger()
        install { worker ->
            if(attempts.incrementAndGet()==1) ListenableWorker.Result.failure()
            else { pause(worker);deliver(worker);ListenableWorker.Result.success() }
        }
        DailyFixtures.card(db,"REVIEW",now.toEpochMilli());runtime.activate()
        withTimeout(10000) { while(infos().none { it.state==WorkInfo.State.FAILED }) delay(20) }
        assertNull(db.reminders().latest());assertEquals(0,calls.get())
        runtime.reconcile(true);val restarted=running();gates.getValue(restarted.id).complete(Unit);finished(restarted.id)
        assertEquals(1,calls.get())
    }
    @Test fun interruptedAfterReservationIsAbandonedAcrossDatabaseReopen()=runBlocking<Unit> {
        install { worker ->
            val g=worker.inputData.getLong("generation",-1)
            checkNotNull(db.reminders().reserve(now,zone,g));pause(worker);ListenableWorker.Result.success()
        }
        val current=start();assertEquals("RESERVED",db.reminders().latest()!!.state)
        wm.cancelUniqueWork(work).result.get()
        withTimeout(10000) { while(executing.get()!=0) delay(20) }
        db.close();db=Room.databaseBuilder(app,CaptureDatabase::class.java,dbName).build();runtime=createRuntime()
        runtime.reconcile(true)
        assertEquals("ABANDONED",db.reminders().latest()!!.state);assertNull(db.reminders().latest()!!.consumedAt)
        runtime.execute(generation,token);assertEquals(0,calls.get())
        assertTrue(wm.getWorkInfoById(current.id).get()?.state?.isFinished!=false)
    }
    @Test fun interruptedAfterConsumptionIsUncertainAndNeverReplayed()=runBlocking<Unit> {
        install { worker ->
            val g=worker.inputData.getLong("generation",-1);val row=checkNotNull(db.reminders().reserve(now,zone,g))
            check(db.reminders().consume(row.id,g,now.toEpochMilli())==1)
            pause(worker);ListenableWorker.Result.success()
        }
        start();assertEquals("CONSUMED",db.reminders().latest()!!.state)
        wm.cancelUniqueWork(work).result.get();withTimeout(10000) { while(executing.get()!=0) delay(20) }
        db.close();db=Room.databaseBuilder(app,CaptureDatabase::class.java,dbName).build();runtime=createRuntime()
        runtime.reconcile(true);runtime.execute(generation,token)
        assertEquals("UNCERTAIN",db.reminders().latest()!!.state);assertNull(db.reminders().latest()!!.publishedAt)
        assertEquals(0,calls.get()) // a genuinely missed simulated publication, not a success
    }
    @Test fun actualWorkManagerRetryAfterUnconfirmedPublicationNeverCallsPublisherTwice()=runBlocking<Unit> {
        val attempts=AtomicInteger()
        install { worker ->
            if(attempts.incrementAndGet()==1) {
                val g=worker.inputData.getLong("generation",-1);val row=checkNotNull(db.reminders().reserve(now,zone,g))
                check(db.reminders().consume(row.id,g,now.toEpochMilli())==1)
                effects.publish() // simulate process interruption before success can be persisted
                ListenableWorker.Result.retry()
            } else { runtime=createRuntime();deliver(worker);ListenableWorker.Result.success() }
        }
        DailyFixtures.card(db,"REVIEW",now.toEpochMilli());runtime.activate()
        withTimeout(10000) { while(infos().none { it.runAttemptCount>=1 && it.state==WorkInfo.State.ENQUEUED }) delay(20) }
        val retried=infos().single { !it.state.isFinished }
        assertEquals(1,calls.get());assertNull(db.reminders().latest()!!.publishedAt)
        assertEquals(WorkInfo.State.SUCCEEDED,finished(retried.id,45000).state)
        assertTrue(attempts.get()>=2);assertEquals(1,calls.get());assertEquals("UNCERTAIN",db.reminders().latest()!!.state)
        assertEquals(1,infos().count { !it.state.isFinished })
    }
}
