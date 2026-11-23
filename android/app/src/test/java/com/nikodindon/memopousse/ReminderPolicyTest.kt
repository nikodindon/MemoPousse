package com.nikodindon.memopousse

import com.nikodindon.memopousse.domain.reminders.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class ReminderPolicyTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val p = ReminderPreferences(enabled = true)
    private fun context(at: String = "2026-11-23T18:00:00Z", z: ZoneId = zone) = ReminderContext(
        Instant.parse(at), z, ReminderCalendar.READY, 0, 2, false, ReminderPermission.GRANTED)
    private fun refused(reason: ReminderSuppressionReason, preferences: ReminderPreferences = p, c: ReminderContext = context()): ReminderDecision {
        val d = ReminderPolicy.decide(preferences, c)
        assertFalse(d.eligible); assertEquals(reason, d.reason); assertNull(d.action)
        return d
    }
    @Test fun disabledByDefaultAndExplicitActivation() {
        assertFalse(ReminderPreferences().enabled)
        assertNull(refused(ReminderSuppressionReason.DISABLED, ReminderPreferences()).nextCandidate)
        assertTrue(ReminderPolicy.decide(p, context()).eligible)
        refused(ReminderSuppressionReason.DISABLED, p.copy(enabled = false))
    }
    @Test fun permissionIsIndependentAndRevocationBlocks() {
        for (permission in listOf(ReminderPermission.DENIED, ReminderPermission.UNKNOWN))
            assertNull(refused(ReminderSuppressionReason.PERMISSION, c = context().copy(permission = permission)).nextCandidate)
        assertTrue(ReminderPolicy.decide(p, context().copy(permission = ReminderPermission.NOT_REQUIRED)).eligible)
    }
    @Test fun incompleteAndErroredCalendarsNeverUsePartialCounts() {
        for (calendar in ReminderCalendar.entries.filter { it != ReminderCalendar.READY })
            assertNull(refused(ReminderSuppressionReason.CALENDAR, c = context().copy(calendar = calendar)).nextCandidate)
        refused(ReminderSuppressionReason.CALENDAR, c = context().copy(pendingProjections = 1))
    }
    @Test fun newCardsAloneAndNoDueCardsCannotTrigger() {
        assertNull(refused(ReminderSuppressionReason.NO_DUE_CARDS, c = context().copy(dueCards = 0)).nextCandidate)
    }
    @Test fun sessionActionDoesNotChangeEligibilityOrCreateSteps() {
        val active = ReminderPolicy.decide(p, context().copy(activeSession = true))
        assertTrue(active.eligible); assertEquals(ReminderAction.RESUME_SESSION, active.action)
        assertEquals(ReminderAction.OPEN_DAILY_REVIEW, ReminderPolicy.decide(p, context()).action)
    }
    @Test fun windowStartsAtPreferredAndEndsAtQuietStart() {
        val c = context("2026-11-23T17:59:59Z")
        assertEquals(Instant.parse("2026-11-23T18:00:00Z"), refused(ReminderSuppressionReason.OUTSIDE_WINDOW, c = c).nextCandidate)
        assertTrue(ReminderPolicy.decide(p, context("2026-11-23T19:59:59Z")).eligible)
        assertEquals(Instant.parse("2026-11-24T18:00:00Z"), refused(ReminderSuppressionReason.QUIET_HOURS, c = context("2026-11-23T20:00:00Z")).nextCandidate)
    }
    @Test fun silenceAcrossMidnightHasInclusiveStartExclusiveEnd() {
        assertTrue(p.quietAt(LocalTime.of(21, 0))); assertTrue(p.quietAt(LocalTime.MIDNIGHT))
        assertTrue(p.quietAt(LocalTime.of(7, 59))); assertFalse(p.quietAt(LocalTime.of(8, 0)))
        refused(ReminderSuppressionReason.OUTSIDE_WINDOW, c = context("2026-11-24T07:00:00Z"))
    }
    @Test fun daytimeSilenceAndDisabledSilence() {
        val day = p.copy(preferredTime = LocalTime.of(8, 0), quietStart = LocalTime.of(12, 0), quietEnd = LocalTime.of(14, 0))
        assertTrue(day.quietAt(LocalTime.NOON)); assertFalse(day.quietAt(LocalTime.of(14, 0)))
        refused(ReminderSuppressionReason.OUTSIDE_WINDOW, day, context("2026-11-23T14:00:00Z"))
        assertTrue(ReminderPolicy.decide(p.copy(quietEnabled = false), context("2026-11-23T22:00:00Z")).eligible)
    }
    @Test fun weekdaySelectionAndNoEnabledDays() {
        val tuesday = p.copy(allowedDaysMask = 1 shl 1)
        assertEquals(Instant.parse("2026-11-24T18:00:00Z"), refused(ReminderSuppressionReason.DAY_DISABLED, tuesday).nextCandidate)
        assertNull(refused(ReminderSuppressionReason.DAY_DISABLED, p.copy(allowedDaysMask = 0)).nextCandidate)
    }
    @Test fun deliveredReceiptSuppressesSameLocalDayAndRolling24Hours() {
        val c = context().copy(lastDelivery = ReminderDelivery(Instant.parse("2026-11-23T18:00:00Z"), LocalDate.parse("2026-11-23")))
        assertEquals(Instant.parse("2026-11-24T18:00:00Z"), refused(ReminderSuppressionReason.ALREADY_DELIVERED, c = c).nextCandidate)
        assertTrue(ReminderPolicy.decide(p, c.copy(now = Instant.parse("2026-11-24T18:00:00Z"))).eligible)
    }
    @Test fun inFlightReservationSuppressesConcurrentAttempt() {
        assertNull(refused(ReminderSuppressionReason.CONCURRENT_ATTEMPT, c = context().copy(reservationInFlight = true)).nextCandidate)
    }
    @Test fun eligibilityDoesNotPretendToReserveOrDeliver() {
        val first = ReminderPolicy.decide(p, context())
        assertEquals(first, ReminderPolicy.decide(p, context())) // pure: 06B must atomically reserve before sending
        assertNull(context().lastDelivery)
    }
    @Test fun clockRegressionRetainsReceiptAndWaitsSafely() {
        val receipt = ReminderDelivery(Instant.parse("2026-11-24T18:00:00Z"), LocalDate.parse("2026-11-24"))
        val c = context().copy(lastDelivery = receipt)
        assertEquals(Instant.parse("2026-11-25T18:00:00Z"), refused(ReminderSuppressionReason.CLOCK_REGRESSION, c = c).nextCandidate)
        assertEquals(receipt, c.lastDelivery)
    }
    @Test fun forwardClockDoesNotCatchUpOutsideWindow() {
        refused(ReminderSuppressionReason.QUIET_HOURS, c = context("2027-01-01T23:00:00Z"))
    }
    @Test fun midnightIsNotASecondReminder() {
        val c = context("2026-11-23T23:01:00Z").copy(lastDelivery = ReminderDelivery(Instant.parse("2026-11-23T18:30:00Z"), LocalDate.parse("2026-11-23")))
        assertEquals(Instant.parse("2026-11-24T18:30:00Z"), refused(ReminderSuppressionReason.QUIET_HOURS, c = c).nextCandidate)
    }
    @Test fun snoozeIs24ElapsedHoursAcrossDst() {
        val at = Instant.parse("2026-03-28T18:00:00Z")
        val until = at.plus(ReminderPolicy.SNOOZE)
        assertEquals(Instant.parse("2026-03-29T18:00:00Z"), until)
        assertEquals(20, until.atZone(zone).hour)
        val preferences = p.copy(snoozeUntil = until)
        refused(ReminderSuppressionReason.SNOOZED, preferences, context("2026-03-29T17:00:00Z"))
        assertTrue(ReminderPolicy.decide(preferences, context("2026-03-29T18:00:00Z")).eligible)
    }
    @Test fun indefiniteVacationHasNoCandidate() {
        assertNull(refused(ReminderSuppressionReason.VACATION, p.copy(vacationEnabled = true)).nextCandidate)
    }
    @Test fun vacationBoundsAreInclusiveCivilDates() {
        val preferences = p.copy(vacationEnabled = true, vacationFrom = LocalDate.parse("2026-11-23"), vacationThrough = LocalDate.parse("2026-12-30"))
        assertEquals(Instant.parse("2026-12-31T18:00:00Z"), refused(ReminderSuppressionReason.VACATION, preferences).nextCandidate)
        refused(ReminderSuppressionReason.VACATION, preferences, context("2026-12-30T18:00:00Z"))
        assertTrue(ReminderPolicy.decide(preferences, context("2026-12-31T18:00:00Z")).eligible)
    }
    @Test fun dstGapShiftsForwardByGapAndOverlapUsesEarlierOffset() {
        assertEquals(Instant.parse("2026-03-29T01:30:00Z"), ReminderPolicy.resolve(LocalDate.parse("2026-03-29"), LocalTime.of(2,30), zone))
        assertEquals(Instant.parse("2026-10-25T00:30:00Z"), ReminderPolicy.resolve(LocalDate.parse("2026-10-25"), LocalTime.of(2,30), zone))
    }
    @Test fun gapMovedIntoQuietHoursSkipsThatDay() {
        val preferences = p.copy(preferredTime = LocalTime.of(2,30), quietStart = LocalTime.of(2,45), quietEnd = LocalTime.of(4,0))
        assertNull(ReminderPolicy.window(preferences, LocalDate.parse("2026-03-29"), zone))
    }
    @Test fun daysHave23Or25Hours() {
        val preferences = p.copy(preferredTime = LocalTime.MIDNIGHT, quietEnabled = false)
        for ((day,hours) in listOf("2026-03-29" to 23L,"2026-10-25" to 25L)) {
            val w = ReminderPolicy.window(preferences, LocalDate.parse(day), zone)!!
            assertEquals(hours, Duration.between(w.start,w.endExclusive).toHours())
        }
    }
    @Test fun internationalTravelDoesNotAllowBurstOrRewriteReceipt() {
        val receipt = ReminderDelivery(Instant.parse("2026-11-23T18:00:00Z"), LocalDate.parse("2026-11-23"))
        for (id in listOf("Asia/Tokyo","Pacific/Honolulu","Pacific/Kiritimati")) {
            val c = context("2026-11-24T06:00:00Z", ZoneId.of(id)).copy(lastDelivery = receipt)
            assertFalse(ReminderPolicy.decide(p,c).eligible)
            assertEquals(receipt,c.lastDelivery)
        }
    }
    @Test fun skippedCivilDayHasNoWindow() {
        assertNull(ReminderPolicy.window(p, LocalDate.parse("2011-12-30"), ZoneId.of("Pacific/Apia")))
    }
    @Test fun deterministicAfterRestartAndNoPrivatePayloadInContract() {
        assertEquals(ReminderPolicy.decide(p,context()), ReminderPolicy.decide(ReminderCodec.decode(ReminderCodec.encode(p)),context()))
        val fields = ReminderContext::class.java.declaredFields.map { it.name }
        assertFalse(fields.any { it.contains("question") || it.contains("answer") || it.contains("text") || it.contains("capture") })
    }
    @Test fun invalidPreferencesAreRejected() {
        val invalid = listOf<() -> Unit>(
            { p.copy(preferredTime = LocalTime.of(22,0)) }, { p.copy(allowedDaysMask = 128) },
            { p.copy(quietEnd = p.quietStart) }, { p.copy(policyVersion = "future") },
            { p.copy(preferredTime = LocalTime.of(19,0,1)) },
            { p.copy(vacationFrom = LocalDate.parse("2026-11-24")) },
            { p.copy(vacationFrom = LocalDate.parse("2026-11-24"), vacationThrough = LocalDate.parse("2026-11-23")) })
        invalid.forEach { action -> assertThrows(IllegalArgumentException::class.java) { action() } }
    }
    @Test fun strictCodecRejectsCorruptTruncatedFutureOrExcessiveRecords() {
        val b = ReminderCodec.encode(p)
        assertEquals(p, ReminderCodec.decode(b))
        val bad = listOf(byteArrayOf(), b.copyOf(b.size-1), b+byteArrayOf(1), ByteArray(513), b.copyOf().also { it[3]=2 })
        bad.forEach { bytes -> assertThrows(Exception::class.java) { ReminderCodec.decode(bytes) } }
        assertTrue(b.size <= ReminderCodec.MAX_BYTES)
    }
    @Test fun nonCanonicalBooleanAndOutOfRangeVacationAreRejected() {
        val bytes = ReminderCodec.encode(p)
        bytes[6 + ReminderPolicy.VERSION.length] = 2 // encoded enabled boolean after fixed UTF policy name
        assertThrows(IllegalArgumentException::class.java) { ReminderCodec.decode(bytes) }
        assertThrows(IllegalArgumentException::class.java) { p.copy(vacationFrom = LocalDate.MAX, vacationThrough = LocalDate.MAX) }
    }

    @Test fun candidateAfterTravelOn25HourDayCannotReuseDestinationDeliveryDay() {
        val preferences = p.copy(preferredTime = LocalTime.of(23, 0), quietEnabled = false)
        val receipt = ReminderDelivery(Instant.parse("2026-10-24T22:00:00Z"), LocalDate.parse("2026-10-24"))
        val c = context("2026-10-25T22:00:00Z").copy(lastDelivery = receipt)
        val decision = refused(ReminderSuppressionReason.ALREADY_DELIVERED, preferences, c)
        assertEquals(Instant.parse("2026-10-26T22:00:00Z"), decision.nextCandidate)
        assertTrue(ReminderPolicy.decide(preferences, c.copy(now = decision.nextCandidate!!)).eligible)
        assertEquals(receipt, c.lastDelivery)
    }
    @Test fun secondOccurrenceOfOverlappingTimeDoesNotOpenAnotherWindow() {
        val preferences = p.copy(preferredTime = LocalTime.of(2,30), quietStart = LocalTime.of(2,45), quietEnd = LocalTime.of(8,0))
        assertTrue(ReminderPolicy.decide(preferences, context("2026-10-25T00:30:00Z")).eligible)
        val later = refused(ReminderSuppressionReason.OUTSIDE_WINDOW, preferences, context("2026-10-25T01:30:00Z"))
        assertEquals(Instant.parse("2026-10-26T01:30:00Z"), later.nextCandidate)
    }
    @Test fun candidateObeysDaysSnoozeAndVacationWithInjectedClock() {
        val clock = Clock.fixed(Instant.parse("2026-11-23T18:00:00Z"), zone)
        val preferences = p.copy(allowedDaysMask = 1 shl 4,
            snoozeUntil = clock.instant().plus(ReminderPolicy.SNOOZE),
            vacationEnabled = true, vacationFrom = LocalDate.parse("2026-11-23"),
            vacationThrough = LocalDate.parse("2026-12-30"))
        val c = context().copy(now = clock.instant())
        val decision = ReminderPolicy.decide(preferences, c)
        assertFalse(decision.eligible)
        assertEquals(Instant.parse("2027-01-01T18:00:00Z"), decision.nextCandidate)
        assertTrue(ReminderPolicy.decide(preferences, c.copy(now = decision.nextCandidate!!)).eligible)
    }

}
