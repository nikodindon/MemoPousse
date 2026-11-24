package com.nikodindon.memopousse

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nikodindon.memopousse.data.CaptureDatabase
import com.nikodindon.memopousse.reminders.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.*
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ReminderLedgerTest {
    private val app=ApplicationProvider.getApplicationContext<MemoPousseApplication>()
    private val name="reminder-ledger-${UUID.randomUUID()}.db"
    private fun open()=Room.databaseBuilder(app,CaptureDatabase::class.java,name).openHelperFactory(com.nikodindon.memopousse.data.PreservingOpenHelperFactory()).build()
    private var db=open()
    private val now=Instant.parse("2026-11-23T18:00:00Z")
    private val zone=ZoneId.of("Europe/Paris")
    @After fun close() { db.close();app.deleteDatabase(name) }
    @Test fun absentActivationAndLegacyConsentNeverAuthorize()=runBlocking {
        assertNull(db.reminders().activation());assertNull(db.reminders().reserve(now,zone,1))
    }
    @Test fun competingWorkersOnlyOneReservationAndOneConsume()=runBlocking {
        val l=db.reminders();val g=l.configure(true).generation
        val rows=coroutineScope { (1..12).map { async(Dispatchers.Default) { l.reserve(now,zone,g) } }.awaitAll() }.filterNotNull()
        assertEquals(1,rows.size)
        val counts=coroutineScope { (1..12).map { async(Dispatchers.Default) { l.consume(rows[0].id,g,now.toEpochMilli()) } }.awaitAll() }
        assertEquals(1,counts.sum())
    }
    @Test fun reservationSurvivesProcessReopenAndIsNeverReplayed()=runBlocking {
        val g=db.reminders().configure(true).generation;val row=db.reminders().reserve(now,zone,g)!!
        db.close();db=open();db.reminders().recoverReservations()
        assertEquals("ABANDONED",db.reminders().attempt(row.id)!!.state)
        assertNull(db.reminders().reserve(now,zone,g));assertEquals(0,db.reminders().consume(row.id,g,now.toEpochMilli()))
    }
    @Test fun consumedCrashIsUncertainNotPublishedAndCannotRetry()=runBlocking {
        val g=db.reminders().configure(true).generation;val row=db.reminders().reserve(now,zone,g)!!
        assertEquals(1,db.reminders().consume(row.id,g,now.toEpochMilli()))
        db.close();db=open();db.reminders().recoverConsumed()
        assertEquals("UNCERTAIN",db.reminders().attempt(row.id)!!.state)
        assertNull(db.reminders().attempt(row.id)!!.publishedAt)
        assertNull(db.reminders().reserve(now,zone,g));assertEquals(0,db.reminders().consume(row.id,g,now.toEpochMilli()))
    }
    @Test fun revokeInvalidatesReservationAndOldGeneration()=runBlocking {
        val l=db.reminders();val g=l.configure(true).generation;val r=l.reserve(now,zone,g)!!
        l.configure(false);assertEquals(0,l.consume(r.id,g,now.toEpochMilli()))
        val next=l.configure(true).generation;assertTrue(next>g);assertNull(l.reserve(now.plusSeconds(86400),zone,g))
        assertNotNull(l.reserve(now.plusSeconds(86400),zone,next))
    }
    @Test fun rolling24HoursCivilDayClockAndTravelRemainProtectedAcrossToggles()=runBlocking {
        val l=db.reminders();val g=l.configure(true).generation;l.reserve(now,zone,g)!!
        l.configure(false);val next=l.configure(true).generation
        assertNull(l.reserve(now.minusSeconds(86400),zone,next))
        assertNull(l.reserve(now.plusSeconds(86399),ZoneId.of("Asia/Tokyo"),next))
        assertNull(l.reserve(now.plusSeconds(86399),ZoneId.of("Pacific/Honolulu"),next))
        assertNotNull(l.reserve(now.plusSeconds(86400),zone,next))
    }
    @Test fun successAndSystemFailureHaveDistinctDurableOutcomes()=runBlocking {
        val l=db.reminders();val g=l.configure(true).generation;val r=l.reserve(now,zone,g)!!
        l.consume(r.id,g,now.toEpochMilli());l.finish(r.id,now.toEpochMilli(),"PUBLISHED")
        assertEquals("PUBLISHED",l.attempt(r.id)!!.state)
        val r2=l.reserve(now.plusSeconds(86400),zone,g)!!;l.consume(r2.id,g,now.plusSeconds(86400).toEpochMilli());l.finish(r2.id,null,"SYSTEM_FAILURE")
        assertEquals("UNCERTAIN",l.attempt(r2.id)!!.state);assertNull(l.attempt(r2.id)!!.publishedAt)
    }
    @Test fun rollingProtectionStartsAtLatestConsumptionOrObservedPublication()=runBlocking {
        val l=db.reminders();val g=l.configure(true).generation;val row=l.reserve(now,zone,g)!!
        val later=now.plusSeconds(600);l.consume(row.id,g,later.toEpochMilli())
        l.finish(row.id,later.plusSeconds(10).toEpochMilli(),"PUBLISHED")
        assertNull(l.reserve(now.plusSeconds(86400),zone,g))
        assertNull(l.reserve(later.plusSeconds(86400),zone,g))
        assertNotNull(l.reserve(later.plusSeconds(86410),zone,g))
    }
    @Test fun unreadableDatabaseIsPreservedAndNeverRecreatedWithConsent()=runBlocking {
        db.reminders().configure(true);db.close()
        val file=app.getDatabasePath(name);val damaged=byteArrayOf(1,2,3,4);file.writeBytes(damaged)
        db=open();var failed=false
        try { db.reminders().activation() } catch (_: Exception) { failed=true }
        assertTrue(failed);assertTrue(file.exists());assertArrayEquals(damaged,file.readBytes())
    }
    @Test fun missingOrCorruptRegistryCannotProduceAuthorization()=runBlocking {
        db.openHelper.writableDatabase.execSQL("DROP TABLE reminder_activation")
        var failed=false
        try { db.reminders().activation() } catch (_: Exception) { failed=true }
        assertTrue(failed)
    }
}
