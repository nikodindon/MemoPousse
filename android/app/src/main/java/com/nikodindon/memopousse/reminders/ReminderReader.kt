package com.nikodindon.memopousse.reminders

import androidx.room.withTransaction
import com.nikodindon.memopousse.domain.reminders.*
import com.nikodindon.memopousse.review.daily.DailyRepository
import java.time.*

/** Explicit read only. Never subscribed to reconstruction, never schedules or delivers anything.
 * Future 06B must re-read consent inside its durable reservation/delivery protocol. */
class ReminderReader(private val store: ReminderStore, private val daily: DailyRepository) {
    suspend fun evaluate(now: Instant, zone: ZoneId, permission: ReminderPermission,
        last: ReminderDelivery? = null, reserved: Boolean = false): ReminderDecision? {
        if (store.isRevocationPending) return null
        val preferences = (store.state.value as? ReminderStorageState.Ready)?.preferences ?: return null
        val context = daily.database.withTransaction {
            val snapshot = daily.snapshot(now.toEpochMilli(), zone)
            ReminderContext(now, zone,
                when {
                    daily.schedules.status.value == com.nikodindon.memopousse.review.scheduling.ReconstructionStatus.RECOVERABLE_ERROR -> ReminderCalendar.ERROR
                    snapshot.counts.pending != 0 -> ReminderCalendar.REBUILDING
                    else -> ReminderCalendar.READY
                },
                snapshot.counts.pending, snapshot.counts.due, daily.database.reviews().active() != null,
                permission, last, reserved)
        }
        if (store.isRevocationPending) return null
        if ((store.state.value as? ReminderStorageState.Ready)?.preferences != preferences) return null
        return ReminderPolicy.decide(preferences, context)
    }
}
