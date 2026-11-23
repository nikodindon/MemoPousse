package com.nikodindon.memopousse.domain.reminders

import java.time.*

/** Product policy only. Never changes a card, FSRS date or session. */
data class ReminderPreferences(
    val enabled: Boolean = false,
    val preferredTime: LocalTime = LocalTime.of(19, 0),
    val allowedDaysMask: Int = 127,
    val quietEnabled: Boolean = true,
    val quietStart: LocalTime = LocalTime.of(21, 0),
    val quietEnd: LocalTime = LocalTime.of(8, 0),
    val snoozeUntil: Instant? = null,
    val vacationEnabled: Boolean = false,
    val vacationFrom: LocalDate? = null,
    val vacationThrough: LocalDate? = null,
    val policyVersion: String = ReminderPolicy.VERSION,
) {
    init {
        require(policyVersion == ReminderPolicy.VERSION)
        require(allowedDaysMask in 0..127)
        require(listOf(preferredTime, quietStart, quietEnd).all { it.second == 0 && it.nano == 0 })
        require(!quietEnabled || quietStart != quietEnd)
        require(!quietEnabled || !quietAt(preferredTime)) { "Preferred time must be outside quiet hours" }
        require((vacationFrom == null) == (vacationThrough == null))
        require(vacationFrom == null || !vacationThrough!!.isBefore(vacationFrom))
        require(listOfNotNull(vacationFrom, vacationThrough).all { it.year in 1970..9999 })
        require(snoozeUntil == null || snoozeUntil.toEpochMilli() >= 0)
    }
    fun quietAt(time: LocalTime): Boolean = quietEnabled && if (quietStart < quietEnd)
        time >= quietStart && time < quietEnd else time >= quietStart || time < quietEnd
    fun allows(day: DayOfWeek) = allowedDaysMask and (1 shl (day.value - 1)) != 0
    fun onVacation(date: LocalDate) = vacationEnabled &&
        (vacationFrom == null || (date >= vacationFrom && date <= vacationThrough!!))
}

enum class ReminderCalendar { INITIALIZING, REBUILDING, READY, ERROR }
enum class ReminderPermission { GRANTED, NOT_REQUIRED, DENIED, UNKNOWN }
enum class ReminderAction { OPEN_DAILY_REVIEW, RESUME_SESSION }
enum class ReminderSuppressionReason {
    DISABLED, PERMISSION, CALENDAR, NO_DUE_CARDS, QUIET_HOURS, DAY_DISABLED,
    SNOOZED, VACATION, ALREADY_DELIVERED, CONCURRENT_ATTEMPT, OUTSIDE_WINDOW, CLOCK_REGRESSION,
}
/** Receipt is an input from the future durable delivery ledger, not an eligibility result. */
data class ReminderDelivery(val deliveredAt: Instant, val localDay: LocalDate)
data class ReminderContext(
    val now: Instant,
    val zone: ZoneId,
    val calendar: ReminderCalendar,
    val pendingProjections: Int,
    val dueCards: Int,
    val activeSession: Boolean,
    val permission: ReminderPermission,
    val lastDelivery: ReminderDelivery? = null,
    val reservationInFlight: Boolean = false,
) {
    init { require(pendingProjections >= 0 && dueCards >= 0); require(now.toEpochMilli() >= 0) }
}
data class ReminderWindow(val day: LocalDate, val start: Instant, val endExclusive: Instant)
data class ReminderDecision(
    val eligible: Boolean,
    val reason: ReminderSuppressionReason?,
    val nextCandidate: Instant?,
    val window: ReminderWindow? = null,
    val action: ReminderAction? = null,
)

object ReminderPolicy {
    const val VERSION = "memopousse-reminders-1"
    val SNOOZE: Duration = Duration.ofHours(24)

    /** Gaps shift forward by the gap duration; overlaps choose the earlier offset once. */
    fun resolve(date: LocalDate, time: LocalTime, zone: ZoneId): Instant = date.atTime(time).atZone(zone).toInstant()

    fun window(p: ReminderPreferences, day: LocalDate, zone: ZoneId): ReminderWindow? {
        if (!p.allows(day.dayOfWeek) || p.onVacation(day)) return null
        val start = resolve(day, p.preferredTime, zone)
        val end = if (p.quietEnabled && p.quietStart > p.preferredTime)
            resolve(day, p.quietStart, zone) else day.plusDays(1).atStartOfDay(zone).toInstant()
        // Re-check the actual civil time: a DST gap can move the preferred time into silence.
        if (start >= end || p.quietAt(start.atZone(zone).toLocalTime()) || start.atZone(zone).toLocalDate() != day) return null
        return ReminderWindow(day, start, end)
    }

    fun decide(p: ReminderPreferences, c: ReminderContext): ReminderDecision {
        val local = c.now.atZone(c.zone)
        val date = local.toLocalDate()
        val last = c.lastDelivery
        val reason = when {
            !p.enabled -> ReminderSuppressionReason.DISABLED
            c.permission !in setOf(ReminderPermission.GRANTED, ReminderPermission.NOT_REQUIRED) -> ReminderSuppressionReason.PERMISSION
            c.calendar != ReminderCalendar.READY || c.pendingProjections != 0 -> ReminderSuppressionReason.CALENDAR
            c.dueCards == 0 -> ReminderSuppressionReason.NO_DUE_CARDS
            last != null && c.now < last.deliveredAt -> ReminderSuppressionReason.CLOCK_REGRESSION
            c.reservationInFlight -> ReminderSuppressionReason.CONCURRENT_ATTEMPT
            p.snoozeUntil != null && c.now < p.snoozeUntil -> ReminderSuppressionReason.SNOOZED
            p.onVacation(date) -> ReminderSuppressionReason.VACATION
            !p.allows(date.dayOfWeek) -> ReminderSuppressionReason.DAY_DISABLED
            p.quietAt(local.toLocalTime()) -> ReminderSuppressionReason.QUIET_HOURS
            last != null && (date <= last.localDay || last.deliveredAt.atZone(c.zone).toLocalDate() == date || c.now < last.deliveredAt.plus(SNOOZE)) -> ReminderSuppressionReason.ALREADY_DELIVERED
            window(p, date, c.zone)?.let { c.now >= it.start && c.now < it.endExclusive } != true -> ReminderSuppressionReason.OUTSIDE_WINDOW
            else -> null
        }
        if (reason == null) return ReminderDecision(true, null, c.now, window(p, date, c.zone),
            if (c.activeSession) ReminderAction.RESUME_SESSION else ReminderAction.OPEN_DAILY_REVIEW)
        // These conditions need an external change, not a clock-only retry.
        if (reason in setOf(ReminderSuppressionReason.DISABLED, ReminderSuppressionReason.PERMISSION,
                ReminderSuppressionReason.CALENDAR, ReminderSuppressionReason.NO_DUE_CARDS, ReminderSuppressionReason.CONCURRENT_ATTEMPT))
            return ReminderDecision(false, reason, null)
        return ReminderDecision(false, reason, next(p, c))
    }

    private fun next(p: ReminderPreferences, c: ReminderContext): Instant? {
        if (p.allowedDaysMask == 0 || (p.vacationEnabled && p.vacationFrom == null)) return null
        var earliest = maxOf(c.now, p.snoozeUntil ?: c.now)
        c.lastDelivery?.let {
            // Across travel and a 25-hour day, 24 elapsed hours can still be
            // the delivery's civil day in the new zone. Apply both day bounds.
            earliest = maxOf(earliest, it.deliveredAt.plus(SNOOZE),
                maxOf(it.localDay, it.deliveredAt.atZone(c.zone).toLocalDate())
                    .plusDays(1).atStartOfDay(c.zone).toInstant())
        }
        var date = earliest.atZone(c.zone).toLocalDate()
        if (p.onVacation(date)) date = p.vacationThrough!!.plusDays(1)
        // At most two weeks after the lower bound; no unbounded per-minute search.
        repeat(15) {
            if (p.onVacation(date)) date = p.vacationThrough!!.plusDays(1)
            val w = window(p, date, c.zone)
            if (w != null) {
                val candidate = maxOf(earliest, w.start)
                val local = candidate.atZone(c.zone)
                if (candidate < w.endExclusive && !p.quietAt(local.toLocalTime())) return candidate
            }
            date = date.plusDays(1)
        }
        return null
    }
}
