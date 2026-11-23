package com.nikodindon.memopousse.review.daily

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nikodindon.memopousse.review.scheduling.ReconstructionStatus
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import java.time.ZoneId

/** Work exists only while a screen collects. No polling in Compose, alarm or background service. */
@OptIn(ExperimentalCoroutinesApi::class)
class DailyViewModel(
    val repository: DailyRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {
    private val refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var recovery: Job? = null
    private fun <T> observe(failed: T, cooldown: (T) -> Long = { 0 }, read: suspend () -> Pair<T,Long>): Flow<T> = channelFlow {
        val signals = Channel<Unit>(Channel.CONFLATED)
        val observer = launch {
            merge(repository.changes.map { Unit }, repository.schedules.status.map { Unit }, refreshes)
                .collect { signals.trySend(Unit) }
        }
        var timer: Job? = null
        signals.trySend(Unit)
        try {
            for (signal in signals) {
                timer?.cancel()
                val (value,wait) = try { read() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { failed to 30000L }
                send(value)
                timer = launch { delay(wait); signals.send(Unit) }
                // A backfill can commit thousands of rows. Coalesce its invalidations instead
                // of making the worker compete with one whole-library aggregate per commit.
                delay(cooldown(value))
            }
        } finally { timer?.cancel(); observer.cancel(); signals.close() }
    }
    val state = observe(DailyState(CalendarPhase.RECOVERABLE_ERROR),
        cooldown = { if ((it.snapshot?.counts?.pending ?: 0) > 0) 500L else 0L }) {
        val snapshot = repository.snapshot(clock(),zone())
        val phase = if (snapshot.counts.pending == 0) CalendarPhase.READY
            else if (repository.schedules.status.value == ReconstructionStatus.RECOVERABLE_ERROR) CalendarPhase.RECOVERABLE_ERROR
            else CalendarPhase.REBUILDING
        DailyState(phase,snapshot) to snapshot.window.refreshDelay(snapshot.future.minOfOrNull { it.nextDue },clock())
    }.stateIn(viewModelScope,SharingStarted.WhileSubscribed(stopTimeoutMillis=0,replayExpirationMillis=0),DailyState())

    fun card(id: String): Flow<CardPlanning> = observe(CardPlanning(null,null,failed=true)) {
        val plan = repository.planning(id,clock(),zone())
        plan to requireNotNull(plan.window).refreshDelay(plan.schedule?.due?.takeIf { it > plan.window.at },clock())
    }
    fun refresh() { refreshes.tryEmit(Unit) }
    fun retry() {
        if (recovery?.isActive == true) return
        recovery = viewModelScope.launch(Dispatchers.IO) { repository.schedules.rebuild(); refresh() }
    }
}
