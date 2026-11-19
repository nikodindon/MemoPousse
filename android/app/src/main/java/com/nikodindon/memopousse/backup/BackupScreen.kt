package com.nikodindon.memopousse.backup

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nikodindon.memopousse.R
import java.text.DateFormat
import java.util.Date

@Composable
fun BackupScreen(model: BackupViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resolver = context.contentResolver
    var confirm by rememberSaveable { mutableStateOf(false) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) model.cancel() else model.export(resolver, uri)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) model.cancel() else model.analyze(resolver, uri)
    }
    BackHandler { if (!model.state.value.busy) { model.cancel(); onBack() } }
    DisposableEffect(model, context) { onDispose { if ((context as? android.app.Activity)?.isChangingConfigurations != true) model.cancel() } }
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.headlineSmall) }
        item { Text(stringResource(R.string.backup_privacy)) }
        item { Text(stringResource(R.string.backup_exclusions)) }
        item { OutlinedButton(onClick = model::prepareExport, enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.backup_prepare)) } }
        item { OutlinedButton(onClick = { open.launch(arrayOf("application/json", "text/json", "text/plain", "application/octet-stream")) }, enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.backup_open)) } }
        if (state.busy) item { CircularProgressIndicator() }
        state.counts?.let { counts ->
            item { Text(stringResource(R.string.backup_counts, counts.captures, counts.cards, counts.sessions, counts.steps, counts.events)) }
            item { Text(stringResource(R.string.backup_historical_revisions, counts.historicalRevisions)) }
            item { Text(stringResource(R.string.backup_created, DateFormat.getDateTimeInstance().format(Date(state.createdAt)))) }
        }
        if (state.size > 0) item { Text(stringResource(R.string.backup_size, state.size)) }
        if (state.hash.isNotEmpty()) item { Text(stringResource(if (state.payloadHash) R.string.backup_payload_hash else R.string.backup_file_hash, state.hash)) }
        if (state.counts != null && state.preview == null && state.result.isEmpty() && state.error.isEmpty()) item {
            Button(onClick = { create.launch("memopousse-backup-v1.json") }, enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.backup_export)) }
        }
        state.preview?.let { plan ->
            item { Text(stringResource(R.string.backup_plan, plan.newObjects, plan.existingObjects, plan.conflicts, plan.stoppedSessions)) }
            item { Text(stringResource(R.string.backup_restore_warning)) }
            if (plan.conflicts > 0) item { Text(stringResource(R.string.backup_conflict), color = MaterialTheme.colorScheme.error) }
            item { Button(onClick = { confirm = true }, enabled = !state.busy && plan.conflicts == 0 && state.error != "CONFLICT",
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.backup_restore)) } }
        }
        if (state.result.isNotEmpty()) item {
            Text(stringResource(when (state.result) { "EXPORTED" -> R.string.backup_exported; "RESTORED" -> R.string.backup_restored; else -> R.string.backup_cancelled }),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        state.applied?.let { plan -> item { Text(stringResource(R.string.backup_result_counts, plan.newObjects, plan.existingObjects)) } }
        if (state.location.isNotEmpty()) item { Text(stringResource(R.string.backup_location, state.location)) }
        if (state.error.isNotEmpty()) item {
            Text(stringResource(when (state.error) {
                "UNSUPPORTED" -> R.string.backup_unsupported
                "INTEGRITY" -> R.string.backup_altered
                "LIMIT" -> R.string.backup_limit
                "CONFLICT" -> R.string.backup_conflict
                "SPACE" -> R.string.backup_space
                "ACCESS" -> R.string.backup_access
                "VERIFY" -> R.string.backup_verify
                else -> R.string.backup_invalid
            }), color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        item { OutlinedButton(onClick = { confirm = false; model.cancel() }, enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) } }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(stringResource(R.string.backup_confirm_title)) },
        text = { Text(stringResource(R.string.backup_confirm_help)) },
        confirmButton = { TextButton(enabled = !state.busy, onClick = { confirm = false; model.confirm() }) { Text(stringResource(R.string.backup_restore)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } })
}
