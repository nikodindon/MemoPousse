package com.nikodindon.memopousse.audio

import android.Manifest
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.domain.CaptureRules
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

@Composable
fun AudioScreen(app: MemoPousseApplication, language: String, focusCapture: String?, onCapture: (String) -> Unit, modifier: Modifier = Modifier) {
    val model: AudioViewModel = viewModel(factory = viewModelFactory { initializer { AudioViewModel(app) } })
    val drafts by model.repository.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val active by model.recorder.active.collectAsStateWithLifecycle()
    val started by model.recorder.started.collectAsStateWithLifecycle()
    val playing by model.recorder.playing.collectAsStateWithLifecycle()
    val recorderError by model.recorder.error.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val config by model.configuration.collectAsStateWithLifecycle()
    val text by model.text.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable(focusCapture) { mutableStateOf<String?>(null) }
    var cloud by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmCancel by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0) }
    val selected = drafts.find { it.id == selectedId }
    LaunchedEffect(active) { if (active != null) selectedId = active else confirmCancel = false }
    LaunchedEffect(drafts.map { it.id }, focusCapture) {
        if (selectedId == null) selectedId = drafts.find { it.captureId == focusCapture }?.id ?: drafts.firstOrNull()?.id
    }
    LaunchedEffect(selected?.id) { selected?.let { model.select(it) }; cloud = false }
    LaunchedEffect(selected?.editedText, selected?.state) { selected?.let(model::updateFromDraft) }
    LaunchedEffect(active, started) {
        while (active != null) { elapsed = SystemClock.elapsedRealtime() - started; delay(250) }
    }
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle, model) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) { model.recorder.foreground.set(false); model.recorder.stop(); model.recorder.stopPlayback(); model.configuration.value = null }
            if (event == Lifecycle.Event.ON_START) { model.recorder.foreground.set(true); AudioScheduler.recover(app) }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer); model.recorder.foreground.set(false); model.recorder.stop(); model.recorder.stopPlayback(); model.configuration.value = null }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && model.recorder.foreground.get()) model.recorder.start(language) { selectedId = it }
        else model.recorder.error.value = "PERMISSION"
    }
    Column(modifier) {
        if (active != null) Text(stringResource(R.string.audio_recording_banner, (elapsed / 1000).toInt()),
            color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth().padding(16.dp), style = MaterialTheme.typography.titleMedium)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { Text(stringResource(R.string.audio_title), style = MaterialTheme.typography.headlineSmall) }
            item { Text(stringResource(R.string.audio_help)) }
            item {
                if (active == null) Button(enabled = !busy, onClick = { permission.launch(Manifest.permission.RECORD_AUDIO) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.audio_start)) }
                else Button(onClick = { model.recorder.stop() }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.audio_stop)) }
            }
            if (active != null) item {
                OutlinedButton(onClick = { confirmCancel = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.audio_cancel_recording))
                }
            }
            if (recorderError.isNotEmpty()) item { Text(stringResource(if (recorderError == "PERMISSION") R.string.audio_permission_denied else R.string.audio_recording_error)) }
            if (busy) item { CircularProgressIndicator() }
            if (error.isNotEmpty()) item { Text(stringResource(when (error) { "SAVE" -> R.string.audio_save_error; "CONSENT" -> R.string.audio_consent_error; else -> R.string.audio_server_error })) }
            if (selected != null) {
                item { HorizontalDivider() }
                item { Text(stringResource(R.string.audio_selected), style = MaterialTheme.typography.titleMedium) }
                item { Text(DateFormat.getDateTimeInstance().format(Date(selected.createdAt))) }
                item { Text(stringResource(R.string.audio_duration, (selected.durationMs / 1000).toInt(), selected.size / 1024)) }
                item { Text(stringResource(audioStateLabel(selected.state))) }
                if (selected.errorCode.isNotEmpty()) item { Text(stringResource(when (selected.errorCode) {
                    "NO_SPEECH" -> R.string.audio_no_speech
                    "INCOMPLETE" -> R.string.audio_incomplete
                    else -> R.string.audio_server_error
                })) }
                item { OutlinedButton(enabled = selected.size > 0 && active == null, onClick = {
                    if (playing) model.recorder.stopPlayback() else model.recorder.play(selected)
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(if (playing) R.string.audio_stop_playback else R.string.audio_play)) } }
                if (selected.state == "LOCAL" && selected.serverUrl.isEmpty()) {
                    item { Text(stringResource(R.string.audio_language_request)) }
                    item { AudioLanguageChoices(selected.requestedLanguage, true, !busy) { model.selectLanguage(selected.id, it) } }
                }
                if (selected.detectedLanguage.isNotEmpty()) item {
                    Text(stringResource(R.string.audio_detected_language, selected.detectedLanguage))
                }
                if (selected.state in listOf("LOCAL", "ERROR", "ACTION_REQUIRED", "AUTH_REQUIRED", "RETRY_WAIT")) {
                    item { OutlinedButton(enabled = !busy && active == null, onClick = model::loadConfiguration, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.audio_check_service)) } }
                    if (config != null) {
                        item { Text(stringResource(if (config!!.kind == "cloud") R.string.audio_cloud_provider else R.string.audio_local_provider)) }
                        item { Text(stringResource(R.string.audio_provider, config!!.model, config!!.providerUrl)) }
                        if (config!!.kind == "cloud") item {
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = cloud, role = Role.Checkbox, onValueChange = { cloud = it })) {
                                Checkbox(checked = cloud, onCheckedChange = null)
                                Text(stringResource(R.string.audio_cloud_consent), modifier = Modifier.weight(1f))
                            }
                        }
                        if (!config!!.available) item { Text(stringResource(R.string.audio_not_configured)) }
                        item { Button(enabled = config!!.available && !busy && (config!!.kind != "cloud" || cloud), onClick = { model.authorize(selected.id, cloud) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.audio_authorize)) } }
                    }
                }
                if (selected.state in listOf("QUEUED", "UPLOADING", "REMOTE_WAIT", "RETRY_WAIT")) {
                    item { Text(stringResource(R.string.audio_pending_help)) }
                    item { OutlinedButton(onClick = { AudioScheduler.enqueue(app, manual = true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.audio_refresh)) } }
                }
                if (selected.state == "TRANSCRIBED") {
                    item { Text(stringResource(R.string.audio_review_help)) }
                    item { Text(stringResource(R.string.audio_language_correction, selected.language)) }
                    item { AudioLanguageChoices(selected.language, false, !busy) { model.selectLanguage(selected.id, it) } }
                    item { Text(stringResource(R.string.audio_language_help)) }
                    item { OutlinedTextField(value = text, onValueChange = { if (it.length <= CaptureRules.MAX_LENGTH) model.edit(selected.id, it) },
                        label = { Text(stringResource(R.string.audio_transcript)) }, minLines = 5, modifier = Modifier.fillMaxWidth()) }
                    item { Button(enabled = !busy && CaptureRules.isValid(text), onClick = { model.approve(selected.id, onCapture) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.audio_approve)) } }
                }
                if (selected.state == "APPROVED") item { OutlinedButton(onClick = { onCapture(selected.captureId) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.audio_show_capture)) } }
                item { OutlinedButton(enabled = active == null && !busy, onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.audio_delete)) } }
            }
            item { Text(stringResource(R.string.audio_drafts), style = MaterialTheme.typography.titleMedium) }
            items(drafts, key = { it.id }) { draft ->
                OutlinedButton(enabled = active == null, onClick = { model.recorder.stopPlayback(); selectedId = draft.id }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(DateFormat.getDateTimeInstance().format(Date(draft.createdAt)) + " · " + stringResource(audioStateLabel(draft.state)))
                }
            }
        }
    }
    if (confirmCancel && active != null) AlertDialog(onDismissRequest = { confirmCancel = false },
        title = { Text(stringResource(R.string.audio_cancel_recording)) },
        text = { Text(stringResource(R.string.audio_cancel_help)) },
        confirmButton = { TextButton(onClick = { model.recorder.cancel(); selectedId = null; confirmCancel = false }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text(stringResource(R.string.cancel)) } })
    if (confirmDelete && selected != null) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.audio_delete)) }, text = { Text(stringResource(R.string.audio_delete_help)) },
        confirmButton = { TextButton(onClick = { model.delete(selected.id); selectedId = null; confirmDelete = false }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } })
}

fun audioStateLabel(state: String): Int = when (state) {
    "RECORDING" -> R.string.audio_state_recording
    "LOCAL" -> R.string.audio_state_local
    "QUEUED", "RETRY_WAIT" -> R.string.audio_state_pending
    "UPLOADING" -> R.string.audio_state_uploading
    "REMOTE_WAIT" -> R.string.audio_state_remote
    "TRANSCRIBED" -> R.string.audio_state_transcribed
    "APPROVED" -> R.string.audio_state_approved
    else -> R.string.audio_state_action
}

@Composable
private fun AudioLanguageChoices(value: String, allowAuto: Boolean, enabled: Boolean, choose: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val choices = if (allowAuto) listOf("", "fr", "ja") else listOf("fr", "ja")
        choices.forEach { code ->
            FilterChip(selected = value == code, enabled = enabled, onClick = { choose(code) },
                label = { Text(stringResource(when (code) {
                    "fr" -> R.string.audio_language_fr
                    "ja" -> R.string.audio_language_ja
                    else -> R.string.audio_language_auto
                })) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp))
        }
    }
}
