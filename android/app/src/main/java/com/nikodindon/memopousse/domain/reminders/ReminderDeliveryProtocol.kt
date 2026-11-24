package com.nikodindon.memopousse.domain.reminders

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Pure, fault-injectable protocol. The durable consume MUST commit before any OS call.
 * Re-entry always reserves a new period; consumed/uncertain attempts are never replayed. */
interface ReminderAttemptPort {
    suspend fun reserve(): String?
    suspend fun consume(id: String): Boolean
    suspend fun revalidate(): Boolean
    fun publish(): Boolean
    suspend fun finish(id: String, published: Boolean, attempted: Boolean)
}
object ReminderDeliveryProtocol {
    suspend fun run(port: ReminderAttemptPort) {
        val id = port.reserve() ?: return
        if (!port.consume(id)) return
        if (!port.revalidate()) { port.finish(id, false, false); return }
        // No suspending operation between the final in-memory gate inside publish and notify.
        currentCoroutineContext().ensureActive()
        val published = port.publish()
        port.finish(id, published, true)
    }
}

/** Forecast only; it never changes FSRS or makes delivery eligible.
 * A newly completed reconstruction cannot cause an immediate catch-up notification. */
object ReminderForecast {
    fun next(p: ReminderPreferences, now: java.time.Instant, zone: java.time.ZoneId,
        firstDue: java.time.Instant?, last: ReminderDelivery?, allowCurrentWindow: Boolean): java.time.Instant? {
        if (!p.enabled || firstDue == null) return null
        var earliest = maxOf(now, firstDue)
        if (!allowCurrentWindow && firstDue <= now && ReminderPolicy.window(p, now.atZone(zone).toLocalDate(), zone)?.let { now >= it.start } == true)
            earliest = maxOf(earliest, now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant())
        val c = ReminderContext(earliest, zone, ReminderCalendar.READY, 0, 1, false, ReminderPermission.GRANTED, last)
        val decision = ReminderPolicy.decide(p, c)
        return if (decision.eligible) earliest else decision.nextCandidate
    }
}
