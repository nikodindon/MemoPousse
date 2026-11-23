package com.nikodindon.memopousse

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nikodindon.memopousse.backup.*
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
class ReminderPersistenceTest {
    private val app = ApplicationProvider.getApplicationContext<MemoPousseApplication>()
    private val directory = File(app.noBackupFilesDir, "reminder-test-${UUID.randomUUID()}").also { it.mkdirs() }
    private fun store(name: String = "preferences") = ReminderStore(File(directory,name))
    private suspend fun ready(s: ReminderStore) = (s.state.value as ReminderStorageState.Ready).preferences
    @After fun cleanup() { directory.deleteRecursively() } // only this test's UUID directory

    @Test fun resolvingAndReadingTheDestinationNeverUsesMainThread()=runBlocking<Unit> {
        var resolved=false
        val s=ReminderStore {
            assertNotEquals(android.os.Looper.getMainLooper(),android.os.Looper.myLooper())
            resolved=true;File(directory,"lazy-io")
        }
        assertFalse(resolved)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertEquals(ReminderStorageState.Loading,s.state.value)
        }
        s.load();assertTrue(resolved);assertFalse(ready(s).enabled)
    }
    @Test fun absentDisabledExplicitEnableAndRevokeSurviveReopen() = runBlocking<Unit> {
        val s=store(); s.load(); assertFalse(ready(s).enabled)
        assertFalse(File(directory,"preferences").exists())
        assertTrue(s.update { it.copy(enabled=true) }); val reopened=store(); reopened.load(); assertTrue(ready(reopened).enabled)
        assertTrue(reopened.update { it.copy(enabled=false) }); val revoked=store(); revoked.load(); assertFalse(ready(revoked).enabled)
    }
    @Test fun allNonContentPreferencesPersistAndConcurrentUpdatesAreSerialized() = runBlocking<Unit> {
        val s=store();s.load()
        val p=ReminderPreferences(true,LocalTime.of(18,30),0,true,LocalTime.of(22,0),LocalTime.of(7,30),
            Instant.parse("2026-11-25T18:30:00Z"),true,LocalDate.parse("2026-12-01"),LocalDate.parse("2026-12-31"))
        assertTrue(s.update { p })
        coroutineScope { (0..6).map { bit -> async(Dispatchers.Default) { s.update { it.copy(allowedDaysMask=it.allowedDaysMask or (1 shl bit)) } } }.awaitAll().forEach { assertTrue(it) } }
        val reopened=store();reopened.load();assertEquals(p.copy(allowedDaysMask=127),ready(reopened))
        assertTrue(File(directory,"preferences").length()<=ReminderCodec.MAX_BYTES)
    }
    @Test fun corruptAndFutureRecordsFailClosedWithoutSilentReplacement()=runBlocking<Unit> {
        for ((index,bytes) in listOf(byteArrayOf(1,2,3),ByteArray(513),ReminderCodec.encode(ReminderPreferences(true)).also { it[3]=99 }).withIndex()) {
            val f=File(directory,"bad$index");f.writeBytes(bytes);val s=store("bad$index");s.load()
            assertEquals(ReminderStorageState.Error,s.state.value);assertFalse(s.update { it.copy(enabled=true) })
            assertArrayEquals(bytes,f.readBytes());assertTrue(s.resetDisabled());assertFalse(ready(s).enabled)
        }
    }
    @Test fun failedWriteAndInvalidEditNeverExposeGrantedConsent()=runBlocking<Unit> {
        val s=store();s.load()
        assertThrows(IllegalArgumentException::class.java) { runBlocking { s.update { it.copy(preferredTime=LocalTime.of(23,0)) } } }
        assertFalse(ready(s).enabled)
        // AtomicFile may replace an empty destination directory successfully. A parent
        // that is a regular file reliably makes creation impossible without permissions changes.
        val blocked=store("obstruction/preferences");blocked.load()
        File(directory,"obstruction").writeText("synthetic write obstruction")
        assertFalse(blocked.update { it.copy(enabled=true) });assertEquals(ReminderStorageState.Error,blocked.state.value)
    }
    @Test fun interruptedAtomicWriteKeepsLastCommittedConsent()=runBlocking<Unit> {
        val s=store();s.load();s.update { it.copy(enabled=false) }
        File(directory,"preferences.new").writeBytes(ReminderCodec.encode(ReminderPreferences(true)))
        val reopened=store();reopened.load();assertFalse(ready(reopened).enabled)
    }
    @Test fun readerUsesRealCanonicalCountsPermissionAndSessionWithoutMutation()=runBlocking<Unit> {
        val db=Room.inMemoryDatabaseBuilder(app,CaptureDatabase::class.java).build()
        try {
            val s=store();s.load();s.update { it.copy(enabled=true) }
            val at=Instant.parse("2026-11-23T18:00:00Z");val zone=ZoneId.of("Europe/Paris")
            val schedules=ScheduleRepository(db);val daily=DailyRepository(db,schedules);val reader=ReminderReader(s,daily)
            DailyFixtures.card(db)
            assertEquals(ReminderSuppressionReason.NO_DUE_CARDS,reader.evaluate(at,zone,ReminderPermission.GRANTED)!!.reason)
            val due=DailyFixtures.card(db,"RELEARNING",at.toEpochMilli())
            assertTrue(reader.evaluate(at,zone,ReminderPermission.GRANTED)!!.eligible)
            assertEquals(ReminderSuppressionReason.PERMISSION,reader.evaluate(at,zone,ReminderPermission.DENIED)!!.reason)
            assertEquals(ReminderSuppressionReason.CONCURRENT_ATTEMPT,reader.evaluate(at,zone,ReminderPermission.GRANTED,reserved=true)!!.reason)
            val before=db.schedules().get(due)
            val session=com.nikodindon.memopousse.review.ReviewRepository(db){at.toEpochMilli()}.startDueReview()!!
            val step=db.reviews().next(session)!!
            assertEquals(ReminderAction.RESUME_SESSION,reader.evaluate(at,zone,ReminderPermission.GRANTED)!!.action)
            assertEquals(step,db.reviews().next(session));assertEquals(before,db.schedules().get(due))
            db.schedules().invalidate(due)
            assertEquals(ReminderSuppressionReason.CALENDAR,reader.evaluate(at,zone,ReminderPermission.GRANTED)!!.reason)
            assertTrue(db.captures().operations().isEmpty())
            s.update { it.copy(enabled=false) }
            assertEquals(ReminderSuppressionReason.DISABLED,reader.evaluate(at,zone,ReminderPermission.GRANTED)!!.reason)
        } finally { db.close() }
    }
    @Test fun revocationBlocksReadersBeforeTheDurableWrite()=runBlocking<Unit> {
        val db=Room.inMemoryDatabaseBuilder(app,CaptureDatabase::class.java).build()
        try {
            val s=store();s.load();assertTrue(s.update { it.copy(enabled=true) })
            DailyFixtures.card(db,"RELEARNING",DailyFixtures.AT)
            val reader=ReminderReader(s,DailyRepository(db,ScheduleRepository(db)))
            val at=Instant.ofEpochMilli(DailyFixtures.AT);val zone=ZoneId.of("Europe/Paris")
            val ticket=s.requestRevocation()
            assertTrue(s.isRevocationPending)
            assertNull(reader.evaluate(at,zone,ReminderPermission.GRANTED))
            // Another queued write cannot remove the gate while old consent is still true.
            assertTrue(s.update { it.copy(allowedDaysMask=3) })
            assertTrue(s.isRevocationPending)
            assertNull(reader.evaluate(at,zone,ReminderPermission.GRANTED))
            val latest=s.requestRevocation()
            assertTrue(s.update(ticket) { it.copy(enabled=false) })
            assertTrue(s.isRevocationPending)
            assertNull(reader.evaluate(at,zone,ReminderPermission.GRANTED))
            assertTrue(s.update(latest) { it.copy(enabled=false) })
            assertFalse(s.isRevocationPending);assertFalse(ready(s).enabled)
            val reopened=store();reopened.load();assertFalse(ready(reopened).enabled)
        } finally { db.close() }
    }
    @Test fun backupRestoreDoesNotRestoreConsentOrAlterFsrsAndNotificationPermissionIsDeclaredWithoutExactAlarms()=runBlocking<Unit> {
        val source=Room.inMemoryDatabaseBuilder(app,CaptureDatabase::class.java).build()
        val target=Room.inMemoryDatabaseBuilder(app,CaptureDatabase::class.java).build()
        try {
            val s=store();s.load();s.update { it.copy(enabled=true,allowedDaysMask=3) }
            val card=DailyFixtures.card(source);DailyFixtures.realGrade(source,card,DailyFixtures.AT,3)
            val before=source.schedules().get(card)!!.state()
            val payload=BackupRepository(source).snapshot()
            val fresh=store("other-device");fresh.load();assertFalse(ready(fresh).enabled)
            for(version in 1..2) {
                BackupRepository(target).restore(payload.copy(formatVersion=version));ScheduleRepository(target).rebuild()
                assertEquals(before,target.schedules().get(card)!!.state());assertFalse(ready(fresh).enabled)
                assertTrue(ready(s).enabled);assertTrue(target.captures().operations().isEmpty())
            }
            @Suppress("DEPRECATION")
            val permissions=app.packageManager.getPackageInfo(app.packageName,android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
            assertTrue(permissions.contains("android.permission.POST_NOTIFICATIONS"))
            assertFalse(permissions.any { it.contains("EXACT_ALARM") })
        } finally { source.close();target.close() }
    }
}
