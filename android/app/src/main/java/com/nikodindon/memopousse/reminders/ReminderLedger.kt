package com.nikodindon.memopousse.reminders

import androidx.room.*
import com.nikodindon.memopousse.domain.reminders.*
import java.time.*
import java.util.UUID

/** Operational state only. Absent row means real delivery has NEVER been authorized. */
@Entity(tableName = "reminder_activation")
data class ReminderActivation(@PrimaryKey val id: Int = 1, val enabled: Boolean, val generation: Long)

@Entity(tableName = "reminder_attempts", indices = [Index(value = ["localDay"], unique = true), Index("reservedAt")])
data class ReminderAttempt(
    @PrimaryKey val id: String,
    val reservedAt: Long,
    val localDay: String,
    val zone: String,
    val policy: String,
    val generation: Long,
    val state: String = "RESERVED",
    val consumedAt: Long? = null,
    val publishedAt: Long? = null,
    val outcome: String = "NONE",
) {
    @get:Ignore val protectedAt: Long get() = maxOf(reservedAt, consumedAt ?: reservedAt, publishedAt ?: reservedAt)
}

@Dao
abstract class ReminderLedger {
    @Query("SELECT * FROM reminder_activation WHERE id=1") abstract suspend fun activation(): ReminderActivation?
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun put(value: ReminderActivation)
    @Query("SELECT * FROM reminder_attempts ORDER BY MAX(reservedAt,COALESCE(consumedAt,reservedAt),COALESCE(publishedAt,reservedAt)) DESC,id DESC LIMIT 1") abstract suspend fun latest(): ReminderAttempt?
    @Query("SELECT * FROM reminder_attempts WHERE id=:id") abstract suspend fun attempt(id: String): ReminderAttempt?
    @Insert(onConflict = OnConflictStrategy.IGNORE) protected abstract suspend fun insert(value: ReminderAttempt): Long
    @Query("UPDATE reminder_attempts SET state='ABANDONED',outcome='REVOKED' WHERE state='RESERVED'") protected abstract suspend fun invalidate()
    @Query("UPDATE reminder_attempts SET state='UNCERTAIN',outcome='INTERRUPTED' WHERE state='CONSUMED'") abstract suspend fun recoverConsumed()
    @Query("UPDATE reminder_attempts SET state='ABANDONED',outcome='INTERRUPTED' WHERE state='RESERVED'") abstract suspend fun recoverReservations()
    @Query("UPDATE reminder_attempts SET state='CONSUMED',consumedAt=:at WHERE id=:id AND state='RESERVED' AND generation=:generation AND EXISTS (SELECT 1 FROM reminder_activation WHERE id=1 AND enabled=1 AND generation=:generation)")
    abstract suspend fun consume(id: String, generation: Long, at: Long): Int
    @Query("UPDATE reminder_attempts SET state=:state,publishedAt=:publishedAt,outcome=:outcome WHERE id=:id AND state='CONSUMED'")
    protected abstract suspend fun finishRow(id: String, state: String, publishedAt: Long?, outcome: String)
    suspend fun finish(id: String, publishedAt: Long?, outcome: String) {
        require(outcome in setOf("PUBLISHED", "SYSTEM_FAILURE", "REVALIDATION", "INTERRUPTED"))
        finishRow(id, if (publishedAt != null) "PUBLISHED" else if (outcome == "REVALIDATION") "ABANDONED" else "UNCERTAIN", publishedAt, outcome)
    }
    /** New activation/configuration generation invalidates every outstanding reservation.
     * Frequency history is never erased on toggles or backup restore. */
    @Transaction open suspend fun configure(enabled: Boolean): ReminderActivation {
        val next = ReminderActivation(enabled = enabled, generation = Math.addExact(activation()?.generation ?: 0L, 1L))
        invalidate(); put(next); return next
    }
    @Transaction open suspend fun reserve(now: Instant, zone: ZoneId, generation: Long): ReminderAttempt? {
        val consent = activation() ?: return null
        check(consent.generation > 0)
        if (!consent.enabled || consent.generation != generation) return null
        // All reservations conservatively protect a period, even an abandoned one.
        // Thus a crash before consumption may miss today's reminder, never produce a burst.
        val last = latest()
        check(last == null || (last.policy == ReminderPolicy.VERSION && last.generation > 0 && last.reservedAt >= 0 &&
            last.state in setOf("RESERVED","CONSUMED","PUBLISHED","ABANDONED","UNCERTAIN")))
        val day = now.atZone(zone).toLocalDate()
        if (last != null && (now.toEpochMilli() < last.protectedAt + Duration.ofHours(24).toMillis() ||
            day <= LocalDate.parse(last.localDay) || day <= Instant.ofEpochMilli(last.protectedAt).atZone(zone).toLocalDate())) return null
        val row = ReminderAttempt(UUID.randomUUID().toString(), now.toEpochMilli(), day.toString(), zone.id, ReminderPolicy.VERSION, generation)
        return if (insert(row) == -1L) null else row
    }
}
