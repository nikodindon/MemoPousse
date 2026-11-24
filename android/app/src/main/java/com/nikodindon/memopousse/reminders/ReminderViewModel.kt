package com.nikodindon.memopousse.reminders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nikodindon.memopousse.domain.reminders.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.*

class ReminderViewModel(val store: ReminderStore, private val onChanged: suspend () -> Unit = {}, private val onRevoked: () -> Unit = {},
    private val clock: () -> Instant = Instant::now) : ViewModel() {
    val state = store.state
    private val messageState = MutableStateFlow(false)
    val invalid = messageState.asStateFlow()
    private var work: Job? = null
    init { reload() }
    fun reload() { if (work?.isActive != true) work = viewModelScope.launch { store.load() } }
    private fun change(acceptWhileBusy: Boolean = false, revocationTicket: Long? = null, transform: (ReminderPreferences) -> ReminderPreferences) {
        if (!acceptWhileBusy && work?.isActive == true) return
        messageState.value = false
        work = viewModelScope.launch {
            try { if (!store.update(revocationTicket, transform)) messageState.value = true
                onChanged() }
            catch (_: IllegalArgumentException) { messageState.value = true }
            catch (_: DateTimeException) { messageState.value = true }
            catch (_: ArithmeticException) { messageState.value = true }
        }
    }
    fun enable(value: Boolean) {
        if (!value) onRevoked()
        val ticket = if (!value) store.requestRevocation() else null
        val generation = store.revocationVersion
        // Never discard revocation. A previously queued grant must not overtake it.
        change(acceptWhileBusy = !value, revocationTicket = ticket) {
            if (value && store.revocationVersion != generation) it else it.copy(enabled = value)
        }
    }
    fun day(day: DayOfWeek, value: Boolean) = change {
        val bit = 1 shl (day.value - 1)
        it.copy(allowedDaysMask = if (value) it.allowedDaysMask or bit else it.allowedDaysMask and bit.inv())
    }
    fun times(preferred: String, quiet: Boolean, start: String, end: String) = change {
        fun parse(text: String): LocalTime { require(Regex("[0-2][0-9]:[0-5][0-9]").matches(text)); return LocalTime.parse(text) }
        it.copy(preferredTime = parse(preferred), quietEnabled = quiet, quietStart = parse(start), quietEnd = parse(end))
    }
    fun snooze() = change { it.copy(snoozeUntil = clock().plus(ReminderPolicy.SNOOZE)) }
    fun resume() = change { it.copy(snoozeUntil = null) }
    fun vacation(enabled: Boolean, from: String, through: String) = change {
        it.copy(vacationEnabled = enabled, vacationFrom = from.takeIf(String::isNotBlank)?.let(LocalDate::parse),
            vacationThrough = through.takeIf(String::isNotBlank)?.let(LocalDate::parse))
    }
    fun resetDisabled() { onRevoked(); if (work?.isActive != true) { messageState.value = false; work = viewModelScope.launch { store.resetDisabled(); onChanged() } } }
}
