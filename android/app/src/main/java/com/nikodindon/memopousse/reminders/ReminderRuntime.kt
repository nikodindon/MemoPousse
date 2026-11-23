package com.nikodindon.memopousse.reminders

import androidx.room.withTransaction
import com.nikodindon.memopousse.domain.reminders.*
import com.nikodindon.memopousse.review.daily.DailyRepository
import com.nikodindon.memopousse.review.scheduling.ReconstructionStatus
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.time.*

interface ReminderEffects {
    fun permission(): ReminderPermission
    fun prepareChannel()
    suspend fun schedule(at: Instant, generation: Long, configuration: String, successor: Boolean)
    fun cancelWork()
    fun cancelNotification()
    /** True means notify returned, NOT proof Android displayed or the user saw it. */
    fun publish(): Boolean
}
data class ReminderDeliveryUi(val enabled: Boolean = false, val permission: ReminderPermission = ReminderPermission.UNKNOWN,
    val next: Instant? = null, val error: Boolean = false)

/** Single application-scoped coordinator; Room remains the cross-worker exclusion mechanism.
 * Revocation's memory barrier does not wait for this mutex or disk. */
class ReminderRuntime(val store: ReminderStore, private val daily: DailyRepository, private val effects: ReminderEffects,
    private val scope: CoroutineScope, private val clock: () -> Instant = Instant::now,
    private val zone: () -> ZoneId = ZoneId::systemDefault) {
    private val ledger = daily.database.reminders()
    private val mutex = Mutex()
    private var initialized = false
    private val epoch = java.util.concurrent.atomic.AtomicLong()
    @Volatile private var blocked = false
    private val mutable = MutableStateFlow(ReminderDeliveryUi())
    val state = mutable.asStateFlow()
    private fun fail() { blocked = true; mutable.value = ReminderDeliveryUi(error = true); runCatching { effects.cancelWork() } }
    private suspend fun initialize() {
        if (initialized) return
        store.load()
        ledger.recoverConsumed(); ledger.recoverReservations()
        initialized = true
    }
    private fun preferences(): ReminderPreferences? = if (blocked || store.isRevocationPending) null else
        (store.state.value as? ReminderStorageState.Ready)?.preferences
    private fun configuration(p: ReminderPreferences): String = MessageDigest.getInstance("SHA-256")
        .digest(ReminderCodec.encode(p)).joinToString("") { "%02x".format(it) }
    private suspend fun <T> guarded(action: suspend () -> T): T? = try { action() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { fail(); null }

    /** Foreground/reboot recovery never interprets a completed reconstruction as an immediate trigger. */
    suspend fun reconcile(allowCurrentWindow: Boolean = false) { mutex.withLock { guarded {
        initialize(); plan(allowCurrentWindow, false)
    } } }
    suspend fun activate() { val ticket = epoch.get(); mutex.withLock { guarded {
        initialize()
        if (epoch.get() != ticket || store.isRevocationPending) return@guarded
        // Explicit action authorizes BOTH layers; an old 06A enabled=true alone never reaches here.
        blocked = false
        if (!store.update { it.copy(enabled = true) }) { fail(); return@guarded }
        if (epoch.get() != ticket) return@guarded
        ledger.configure(true); effects.prepareChannel(); plan(true, false)
    } } }
    fun revoke() {
        val ticket = epoch.incrementAndGet()
        blocked = true
        val storeTicket = store.requestRevocation()
        mutable.value = ReminderDeliveryUi(permission = effects.permission())
        // Cancellation failure must never prevent the two durable revocation attempts.
        val cancellationSucceeded = runCatching { effects.cancelWork() }.isSuccess and
            runCatching { effects.cancelNotification() }.isSuccess
        scope.launch { mutex.withLock { guarded {
            // Try both independent durable barriers even if one storage path fails.
            val ledgerDisabled = try { ledger.configure(false); true } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
            if (store.state.value is ReminderStorageState.Loading) store.load()
            val preferencesDisabled = store.update(storeTicket) { it.copy(enabled = false) }
            if (!ledgerDisabled || !preferencesDisabled) { fail(); return@guarded }
            if (epoch.get() == ticket) blocked = false
            mutable.value = ReminderDeliveryUi(permission = effects.permission(), error = !cancellationSucceeded)
        } } }
    }
    suspend fun preferencesChanged() { mutex.withLock { guarded {
        initialize()
        if (blocked) return@guarded
        val p = preferences()
        val a = ledger.activation()
        if (p == null) { effects.cancelWork(); mutable.value = mutable.value.copy(next = null, error = true); return@guarded }
        if (a?.enabled == true) ledger.configure(p.enabled)
        plan(true, false)
    } } }
    private data class Fresh(val p: ReminderPreferences, val activation: ReminderActivation, val context: ReminderContext, val firstDue: Instant?)
    private suspend fun fresh(): Fresh? {
        val p = preferences() ?: return null
        val now = clock(); val z = zone()
        val result = daily.database.withTransaction {
            val a = ledger.activation()?.takeIf { it.enabled } ?: return@withTransaction null
            val s = daily.snapshot(now.toEpochMilli(), z)
            val last = ledger.latest()?.let { ReminderDelivery(Instant.ofEpochMilli(it.protectedAt), LocalDate.parse(it.localDay)) }
            val calendar = if (daily.schedules.status.value == ReconstructionStatus.RECOVERABLE_ERROR) ReminderCalendar.ERROR
                else if (s.counts.pending > 0) ReminderCalendar.REBUILDING else ReminderCalendar.READY
            Fresh(p, a, ReminderContext(now,z,calendar,s.counts.pending,s.counts.due,
                daily.database.reviews().active()!=null,effects.permission(),last),
                if (s.counts.due>0) now else s.future.minOfOrNull { it.nextDue }?.let(Instant::ofEpochMilli))
        }
        return result?.takeIf { preferences() == p }
    }
    private suspend fun plan(allowCurrent: Boolean, successor: Boolean) {
        val f = fresh()
        val a = ledger.activation()
        val permission = effects.permission()
        val next = f?.takeIf { it.context.calendar == ReminderCalendar.READY &&
            permission in setOf(ReminderPermission.GRANTED,ReminderPermission.NOT_REQUIRED) }?.let {
            ReminderForecast.next(it.p,clock(),zone(),it.firstDue,it.context.lastDelivery,allowCurrent)
        }
        mutable.value = ReminderDeliveryUi(a?.enabled == true && !blocked,permission,next,
            blocked || store.state.value is ReminderStorageState.Error)
        if (next == null || f == null) { if (!successor) effects.cancelWork(); return }
        effects.schedule(next,f.activation.generation,configuration(f.p),successor)
    }
    /** No Result.retry is needed: every crash/retry re-enters the same durable anti-spam gate. */
    suspend fun execute(generation: Long, token: String) { mutex.withLock { guarded {
        initialize()
        val before = fresh()
        if (before == null || before.activation.generation != generation || configuration(before.p) != token) return@guarded
        val decision = ReminderPolicy.decide(before.p,before.context)
        if (decision.eligible) {
            val memoryEpoch = epoch.get()
            ReminderDeliveryProtocol.run(object : ReminderAttemptPort {
                private var attemptId: String? = null
                private var reservedDay: String? = null
                override suspend fun reserve(): String? {
                    val row = ledger.reserve(clock(),zone(),generation) ?: return null
                    attemptId = row.id; reservedDay = row.localDay; return row.id
                }
                override suspend fun consume(id: String) = ledger.consume(id,generation,clock().toEpochMilli()) == 1
                override suspend fun revalidate(): Boolean {
                    val f = fresh() ?: return false
                    // Ignore only OUR reserved period for this last policy check.
                    val reserved = attemptId?.let { ledger.attempt(it) } ?: return false
                    return reserved.localDay == f.context.now.atZone(f.context.zone).toLocalDate().toString() &&
                        reserved.zone == f.context.zone.id && reserved.state == "CONSUMED" && reserved.generation == generation &&
                        f.activation.generation == generation && configuration(f.p) == token &&
                        epoch.get() == memoryEpoch && ReminderPolicy.decide(f.p,f.context.copy(lastDelivery = before.context.lastDelivery)).eligible
                }
                override fun publish(): Boolean {
                    val permission = effects.permission()
                    val at = clock()
                    val window = ReminderPolicy.window(before.p, at.atZone(zone()).toLocalDate(), zone())
                    if (reservedDay != at.atZone(zone()).toLocalDate().toString() || window == null || at < window.start || at >= window.endExclusive || permission !in setOf(ReminderPermission.GRANTED,ReminderPermission.NOT_REQUIRED) ||
                        blocked || epoch.get()!=memoryEpoch || store.isRevocationPending || preferences()!=before.p) return false
                    return effects.publish()
                }
                override suspend fun finish(id: String, published: Boolean, attempted: Boolean) {
                    ledger.finish(id, if (published) clock().toEpochMilli() else null,
                        if (published) "PUBLISHED" else if (attempted) "SYSTEM_FAILURE" else "REVALIDATION")
                }
            })
        }
        plan(true, true)
    } } }
}
