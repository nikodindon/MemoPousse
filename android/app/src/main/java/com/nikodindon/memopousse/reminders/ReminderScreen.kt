package com.nikodindon.memopousse.reminders

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nikodindon.memopousse.R
import java.time.*
import java.time.format.*

@Composable
private fun ReminderToggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = change), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
fun ReminderScreen(model: ReminderViewModel, back: () -> Unit, modifier: Modifier = Modifier, delivery: ReminderRuntime? = null) {
    val state by model.state.collectAsStateWithLifecycle()
    val invalid by model.invalid.collectAsStateWithLifecycle()
    LazyColumn(modifier, contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text(stringResource(R.string.reminder_title), style = MaterialTheme.typography.headlineMedium) }
        item { Text(stringResource(R.string.reminder_preview)) }
        if (delivery != null) item { ReminderDeliveryControls(delivery) }
        item { Text(stringResource(R.string.reminder_help)) }
        item { OutlinedButton(back, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.back)) } }
        when (val current = state) {
            ReminderStorageState.Loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            ReminderStorageState.Error -> {
                item { Text(stringResource(R.string.reminder_storage_error)) }
                item { OutlinedButton(model::reload) { Text(stringResource(R.string.reminder_retry)) } }
                item { OutlinedButton(model::resetDisabled) { Text(stringResource(R.string.reminder_reset)) } }
            }
            is ReminderStorageState.Ready -> {
                val p = current.preferences
                item { ReminderToggle(stringResource(R.string.reminder_enabled), p.enabled, model::enable) }
                item { Text(stringResource(R.string.reminder_permission)) }
                item { Text(stringResource(R.string.reminder_frequency)) }
                item {
                    var preferred by rememberSaveable(p.preferredTime) { mutableStateOf(p.preferredTime.toString()) }
                    var start by rememberSaveable(p.quietStart) { mutableStateOf(p.quietStart.toString()) }
                    var end by rememberSaveable(p.quietEnd) { mutableStateOf(p.quietEnd.toString()) }
                    var quiet by rememberSaveable(p.quietEnabled) { mutableStateOf(p.quietEnabled) }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(preferred, { preferred = it.take(5) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.reminder_time)) }, singleLine = true)
                        ReminderToggle(stringResource(R.string.reminder_quiet_enabled), quiet, { quiet = it })
                        OutlinedTextField(start, { start = it.take(5) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.reminder_quiet_start)) }, singleLine = true)
                        OutlinedTextField(end, { end = it.take(5) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.reminder_quiet_end)) }, singleLine = true)
                        Text(stringResource(R.string.reminder_time_help))
                        Button({ model.times(preferred, quiet, start, end) }) { Text(stringResource(R.string.reminder_save_times)) }
                        if (invalid) Text(stringResource(R.string.reminder_invalid), color = MaterialTheme.colorScheme.error)
                    }
                }
                item { Text(stringResource(R.string.reminder_days), style = MaterialTheme.typography.titleMedium) }
                items(7) { index ->
                    val day = DayOfWeek.of(index + 1)
                    ReminderToggle(day.getDisplayName(TextStyle.FULL, LocalConfiguration.current.locales[0]), p.allows(day)) { model.day(day, it) }
                }
                item { Text(stringResource(R.string.reminder_snooze_help)) }
                item { OutlinedButton(model::snooze, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.reminder_snooze)) } }
                p.snoozeUntil?.let { until ->
                    item { Text(stringResource(R.string.reminder_snoozed_until, DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(LocalConfiguration.current.locales[0]).withZone(ZoneId.systemDefault()).format(until))) }
                    item { OutlinedButton(model::resume) { Text(stringResource(R.string.reminder_resume)) } }
                }
                item {
                    var from by rememberSaveable(p.vacationFrom) { mutableStateOf(p.vacationFrom?.toString().orEmpty()) }
                    var through by rememberSaveable(p.vacationThrough) { mutableStateOf(p.vacationThrough?.toString().orEmpty()) }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ReminderToggle(stringResource(R.string.reminder_vacation), p.vacationEnabled) { model.vacation(it, from, through) }
                        Text(stringResource(R.string.reminder_vacation_help))
                        OutlinedTextField(from, { from = it.take(10) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.reminder_vacation_from)) }, singleLine = true)
                        OutlinedTextField(through, { through = it.take(10) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.reminder_vacation_through)) }, singleLine = true)
                        Button({ model.vacation(p.vacationEnabled, from, through) }) { Text(stringResource(R.string.reminder_save_vacation)) }
                        if (invalid) Text(stringResource(R.string.reminder_invalid), color = MaterialTheme.colorScheme.error)
                    }
                }
                item { Text(stringResource(R.string.reminder_privacy)) }
            }
        }
    }
}
