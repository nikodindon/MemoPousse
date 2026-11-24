package com.nikodindon.memopousse

import com.nikodindon.memopousse.domain.reminders.*
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.Assert.*
import java.time.*

class ReminderDeliveryProtocolTest {
    private class Crash : RuntimeException()
    private class Port : ReminderAttemptPort {
        var reserved = false; var consumed = false; var calls = 0; var confirmed = false
        var valid = true; var cancelBeforePublish=false; var fail = ""; var published = true
        override suspend fun reserve(): String? {
            if (reserved) return null
            reserved = true
            if (fail == "reserved") throw Crash()
            return "synthetic"
        }
        override suspend fun consume(id: String): Boolean {
            if (fail == "write") throw Crash()
            consumed = true
            if (fail == "consumed") throw Crash()
            return true
        }
        override suspend fun revalidate():Boolean { if(cancelBeforePublish) currentCoroutineContext().cancel();return valid }
        override fun publish(): Boolean { calls++; if (fail == "published") throw Crash(); return published }
        override suspend fun finish(id: String, published: Boolean, attempted: Boolean) { confirmed = published }
    }
    @Test fun crashAfterReservationMissesRatherThanReplaying() = runBlocking {
        val p=Port();p.fail="reserved"
        assertThrows(Crash::class.java) { runBlocking { ReminderDeliveryProtocol.run(p) } }
        p.fail="";ReminderDeliveryProtocol.run(p);assertEquals(0,p.calls);assertFalse(p.confirmed)
    }
    @Test fun crashAfterConsumptionBeforeNotifyMissesAndNeverRetries() = runBlocking {
        val p=Port();p.fail="consumed"
        assertThrows(Crash::class.java) { runBlocking { ReminderDeliveryProtocol.run(p) } }
        p.fail="";repeat(3) { ReminderDeliveryProtocol.run(p) };assertEquals(0,p.calls);assertTrue(p.consumed)
    }
    @Test fun crashAfterNotifyNeverConfirmsOrCallsTwice() = runBlocking {
        val p=Port();p.fail="published"
        assertThrows(Crash::class.java) { runBlocking { ReminderDeliveryProtocol.run(p) } }
        p.fail="";ReminderDeliveryProtocol.run(p);assertEquals(1,p.calls);assertFalse(p.confirmed)
    }
    @Test fun revokeAfterConsumePreventsCall() = runBlocking {
        val p=Port();p.valid=false;ReminderDeliveryProtocol.run(p);assertTrue(p.consumed);assertEquals(0,p.calls)
    }
    @Test fun persistenceFailurePreventsCall() = runBlocking {
        val p=Port();p.fail="write"
        assertThrows(Crash::class.java) { runBlocking { ReminderDeliveryProtocol.run(p) } };assertEquals(0,p.calls)
    }
    @Test fun stoppedCoroutineAfterConsumptionCannotCallPublisher() = runBlocking {
        val p=Port();p.cancelBeforePublish=true
        launch { ReminderDeliveryProtocol.run(p) }.join()
        assertTrue(p.consumed);assertEquals(0,p.calls);assertFalse(p.confirmed)
    }
    @Test fun observedSystemFailureIsNotSuccess() = runBlocking {
        val p=Port();p.published=false;ReminderDeliveryProtocol.run(p);assertEquals(1,p.calls);assertFalse(p.confirmed)
    }
    @Test fun observedSuccessIsConfirmedAndNotRetried() = runBlocking {
        val p=Port();repeat(2) { ReminderDeliveryProtocol.run(p) };assertEquals(1,p.calls);assertTrue(p.confirmed)
    }
    private val now=Instant.parse("2026-11-23T18:00:00Z")
    private val zone=ZoneId.of("Europe/Paris")
    private val p=ReminderPreferences(enabled=true)
    @Test fun futureCardInsideWindowAndTomorrowAreAnticipated() {
        val inWindow=now.plusSeconds(1800)
        assertEquals(inWindow,ReminderForecast.next(p,now,zone,inWindow,null,true))
        assertEquals(inWindow,ReminderForecast.next(p,now,zone,inWindow,null,false))
        val tomorrow=now.plusSeconds(86400)
        assertEquals(tomorrow,ReminderForecast.next(p,now,zone,tomorrow,null,true))
        assertNull(ReminderForecast.next(p,now,zone,null,null,true))
    }
    @Test fun reconstructionNeverTriggersImmediateCatchup() {
        assertEquals(now.plusSeconds(86400),ReminderForecast.next(p,now,zone,now.minusSeconds(1),null,false))
    }
    @Test fun forecastRespectsWindowMissedSnoozeVacationAndReceipt() {
        assertEquals(now.plusSeconds(86400),ReminderForecast.next(p,now.plusSeconds(10800),zone,now,null,true))
        assertEquals(now.plusSeconds(86400),ReminderForecast.next(p.copy(snoozeUntil=now.plusSeconds(86400)),now,zone,now,null,true))
        assertNull(ReminderForecast.next(p.copy(vacationEnabled=true),now,zone,now,null,true))
        assertEquals(now.plusSeconds(86400),ReminderForecast.next(p,now,zone,now,ReminderDelivery(now,now.atZone(zone).toLocalDate()),true))
    }
}
