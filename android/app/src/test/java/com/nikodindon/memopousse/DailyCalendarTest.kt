package com.nikodindon.memopousse

import com.nikodindon.memopousse.review.daily.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class DailyCalendarTest {
    private fun ms(value:String)=Instant.parse(value).toEpochMilli()
    @Test fun daylightSavingUsesCivilDaysNot86400000() {
        val spring=ReviewWindow.at(ms("2026-03-29T12:00:00Z"),ZoneId.of("Europe/Paris"))
        val fall=ReviewWindow.at(ms("2026-10-25T12:00:00Z"),ZoneId.of("Europe/Paris"))
        assertEquals(23*3600000L,spring.todayEnd-spring.dayStart)
        assertEquals(25*3600000L,fall.todayEnd-fall.dayStart)
        assertEquals(ms("2026-03-29T22:00:00Z"),spring.todayEnd)
        assertEquals(ms("2026-10-25T23:00:00Z"),fall.todayEnd)
    }
    @Test fun sameInstantDifferentPresentationZones() {
        val now=ms("2026-01-01T23:30:00Z")
        val tokyo=ReviewWindow.at(now,ZoneId.of("Asia/Tokyo"))
        val honolulu=ReviewWindow.at(now,ZoneId.of("Pacific/Honolulu"))
        assertEquals(now,tokyo.at);assertEquals(now,honolulu.at)
        assertEquals(ms("2026-01-01T15:00:00Z"),tokyo.dayStart)
        assertEquals(ms("2026-01-01T10:00:00Z"),honolulu.dayStart)
        assertNotEquals(tokyo.todayEnd,honolulu.todayEnd)
    }
    @Test fun refreshAtExactDueMidnightAndClockChanges() {
        val at=ms("2026-01-01T23:59:59Z");val w=ReviewWindow.at(at,ZoneId.of("UTC"))
        assertEquals(500L,w.refreshDelay(at+500))
        assertEquals(1000L,w.refreshDelay(null))
        assertEquals(30000L,ReviewWindow.at(at-60000,ZoneId.of("UTC")).refreshDelay(null))
        assertEquals(1L,w.refreshDelay(at))
        assertEquals(1L,w.refreshDelay(at+500,at+600)) // Due crossed during a slow SQL read.
        assertEquals(1L,w.refreshDelay(at+500,at-1000)) // Clock changed during the read.
    }
    @Test fun limitsArePerSessionAndStrictlyBounded() {
        DailyPolicy.dueLimit(30);DailyPolicy.newLimit(5)
        for (check in listOf<()->Unit>({DailyPolicy.dueLimit(31)},{DailyPolicy.newLimit(6)},{DailyPolicy.newLimit(0)},{DailyPolicy.dueLimit(-1)},
            {ReviewWindow.at(-1,ZoneId.of("UTC"))})) {
            try { check();fail("Expected invalid input") }catch (_:IllegalArgumentException) { }
        }
    }
}
