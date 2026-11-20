package com.nikodindon.memopousse.knowledge

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.proposals.*
import com.nikodindon.memopousse.data.RawCapture
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

@Composable
private fun knowledgeModel(app: MemoPousseApplication, capture: RawCapture? = null): KnowledgeViewModel =
    viewModel(key = "knowledge-${capture?.id ?: "settings"}", factory = viewModelFactory {
        initializer { KnowledgeViewModel(ServerKnowledgeRemote(app, capture), capture != null) }
    })

@Composable
private fun BindScreen(model: KnowledgeViewModel) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(model, owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> model.load()
                Lifecycle.Event.ON_STOP -> model.clear()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); model.clear() }
    }
}

@Composable
fun AiSettingsScreen(app: MemoPousseApplication, modifier: Modifier = Modifier) {
    val model = knowledgeModel(app)
    val state by model.state.collectAsStateWithLifecycle()
    BindScreen(model)
    val config = state.configuration
    var enabled by remember { mutableStateOf(false) }
    var cloud by remember { mutableStateOf(false) }
    var automatic by remember { mutableStateOf(false) }
    LaunchedEffect(config) {
        enabled = config?.enabled == true; cloud = config?.remoteConsent == true; automatic = config?.automaticNew == true
    }
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text(stringResource(R.string.ai_settings_title), style = MaterialTheme.typography.headlineSmall) }
        item { Text(stringResource(R.string.ai_consent_help)) }
        if (state.busy) item { CircularProgressIndicator() }
        if (state.error != null) item { AiError(state.error!!) }
        if (config != null) {
            item { Text(stringResource(providerKind(config.kind)), style = MaterialTheme.typography.titleMedium) }
            if (config.available) {
                item { Text(stringResource(R.string.ai_provider, config.model, config.providerUrl)) }
                item { Text(stringResource(R.string.ai_cost_limits, config.maxOutputTokens, config.dailyAttempts)) }
            } else item { Text(stringResource(R.string.ai_not_configured)) }
            item { Toggle(stringResource(R.string.ai_enabled), enabled, !state.busy && config.available) { enabled = it } }
            if (config.privateGateway) item { Text(stringResource(R.string.ai_private_gateway)) }
            if (config.kind == "cloud") item {
                Toggle(stringResource(R.string.ai_cloud_consent), cloud, !state.busy, checkbox = true) { cloud = it }
            }
            item { Toggle(stringResource(R.string.ai_automatic), automatic, !state.busy && enabled, checkbox = true) { automatic = it } }
            item { Text(stringResource(R.string.ai_old_notes)) }
            item { Button(enabled = !state.busy && (!enabled || config.kind != "cloud" || cloud),
                onClick = { model.authorize(enabled, cloud, automatic) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.ai_save_consent))
            } }
        }
        if (state.saved) item { Text(stringResource(R.string.ai_consent_saved), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        item { OutlinedButton(enabled = !state.busy, onClick = model::load, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.ai_refresh))
        } }
        item { Text(stringResource(R.string.ai_scope)) }
    }
}

@Composable
fun CaptureAnalysisScreen(app: MemoPousseApplication, capture: RawCapture, onSource: () -> Unit, modifier: Modifier = Modifier) {
    val model = knowledgeModel(app, capture)
    val proposals: ProposalViewModel = viewModel(key = "card-proposals-${capture.id}", factory = viewModelFactory {
        initializer { ProposalViewModel(app.proposals, ServerProposalRemote(app, capture), capture.id) }
    })
    CaptureAnalysisContent(model, proposals, onSource, modifier)
}

/** Dependencies are explicit so the real screen can be qualified against an isolated database/server. */
@Composable
fun CaptureAnalysisContent(model: KnowledgeViewModel, proposals: ProposalViewModel, onSource: () -> Unit, modifier: Modifier = Modifier) {
    val state by model.state.collectAsStateWithLifecycle()
    BindScreen(model)
    val analysis = state.analysis
    // At most twelve reads per foreground visit; stop polling and discard the view on backgrounding.
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(model, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            model.state.first { it.analysis != null && !it.busy }
            for (attempt in 0 until 12) {
                delay(5_000)
                if (model.state.value.analysis?.state !in setOf("QUEUED", "RUNNING", "RETRY_WAIT")) break
                if (!model.state.value.busy) model.refresh()
            }
        }
    }
    var approveProviderChange by remember(analysis?.errorCode) { mutableStateOf(false) }
    var edit by remember { mutableStateOf<KnowledgeResult?>(null) }
    var confirm by remember { mutableStateOf<Pair<KnowledgeResult, String>?>(null) }
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text(stringResource(R.string.ai_results_title), style = MaterialTheme.typography.headlineSmall) }
        item { Text(stringResource(R.string.ai_not_truth)) }
        item { OutlinedButton(onClick = onSource, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.ai_back_source))
        } }
        if (state.configuration != null) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(providerKind(state.configuration!!.kind)), style = MaterialTheme.typography.titleMedium)
                if (state.configuration!!.available) Text(stringResource(R.string.ai_provider,
                    state.configuration!!.model, state.configuration!!.providerUrl))
            }
        }
        if (state.busy) item { CircularProgressIndicator() }
        if (state.error != null) item { AiError(state.error!!) }
        if (analysis != null) {
            item { Text(stringResource(analysisState(analysis.state)), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            if (analysis.errorCode.isNotEmpty()) item { Text(stringResource(workError(analysis.errorCode))) }
            if (analysis.state == "DISABLED") item { Text(stringResource(R.string.ai_enable_in_settings)) }
            if (analysis.processingState == "SUCCEEDED" && analysis.results.isEmpty()) item { Text(stringResource(R.string.ai_empty_result)) }
            if (analysis.state in setOf("QUEUED", "RUNNING", "RETRY_WAIT")) item { Text(stringResource(R.string.ai_durable_work)) }
        }
        item { OutlinedButton(enabled = !state.busy, onClick = model::load, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.ai_refresh))
        } }
        val canRequest = !state.busy && state.configuration?.enabled == true && analysis?.state in setOf("UNANALYSED", "STALE", "RETRY_WAIT", "ACTION_REQUIRED")
        item { Text(stringResource(R.string.ai_manual_consent)) }
        val changedProvider = analysis?.errorCode == "PROVIDER_CHANGED"
        if (changedProvider) item { Toggle(stringResource(R.string.ai_rebind), approveProviderChange, !state.busy, checkbox = true) { approveProviderChange = it } }
        item { Button(enabled = canRequest && (!changedProvider || approveProviderChange), onClick = { model.request(analysis?.state in setOf("RETRY_WAIT", "ACTION_REQUIRED"), approveProviderChange) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(stringResource(if (analysis?.state in setOf("RETRY_WAIT", "ACTION_REQUIRED")) R.string.ai_retry else R.string.ai_request))
        } }
        item { ProposalPane(proposals, analysis?.results.orEmpty(), analysis?.processingState == "SUCCEEDED") }
        items(analysis?.results.orEmpty(), key = { it.id }) { result ->
            KnowledgeCard(result, state.busy, onEdit = { edit = result }, onAction = { confirm = result to it })
        }
    }
    if (edit != null) {
        val result = edit!!
        var draft by remember(result.id) { mutableStateOf(result.content) }
        val focus = LocalFocusManager.current
        AlertDialog(onDismissRequest = { if (!state.busy) edit = null },
            title = { Text(stringResource(R.string.ai_correct)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.ai_correction_help))
                OutlinedTextField(value = draft, onValueChange = { draft = it }, enabled = !state.busy,
                    label = { Text(stringResource(R.string.ai_correction_text)) }, minLines = 3, maxLines = 6,
                    modifier = Modifier.fillMaxWidth())
                if (state.error != null) AiError(state.error!!)
            } },
            confirmButton = { TextButton(enabled = !state.busy && draft.isNotBlank() && draft.codePointCount(0, draft.length) <= 3000,
                onClick = { focus.clearFocus(); model.review(result, "correct", draft) { edit = null } }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(enabled = !state.busy, onClick = { edit = null }) { Text(stringResource(R.string.cancel)) } })
    }
    if (confirm != null) {
        val (result, action) = confirm!!
        val title = when (action) { "reject" -> R.string.ai_reject; "verify" -> R.string.ai_verify; else -> R.string.ai_delete }
        val help = when (action) { "verify" -> R.string.ai_verify_help; "reject" -> R.string.ai_reject_help; else -> R.string.ai_delete_help }
        AlertDialog(onDismissRequest = { if (!state.busy) confirm = null }, title = { Text(stringResource(title)) },
            text = { Column { Text(stringResource(help)); if (state.error != null) AiError(state.error!!) } },
            confirmButton = { TextButton(enabled = !state.busy, onClick = {
                if (action == "delete") model.delete(result) { confirm = null }
                else model.review(result, action) { confirm = null }
            }) { Text(stringResource(title)) } },
            dismissButton = { TextButton(enabled = !state.busy, onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun KnowledgeCard(item: KnowledgeResult, busy: Boolean, onEdit: () -> Unit, onAction: (String) -> Unit) {
    var evidence by remember(item.id, item.revision) { mutableStateOf(false) }
    var actions by remember(item.id, item.revision) { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(when (item.kind) { "knowledge" -> R.string.ai_knowledge; "explore_topic" -> R.string.ai_topic; else -> R.string.ai_reflection }),
                style = MaterialTheme.typography.titleMedium)
            Text(item.content, style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(when {
                item.status == "corrected" && item.verification == "user_verified" -> R.string.ai_corrected_verified
                item.status == "corrected" -> R.string.ai_corrected
                item.verification == "user_verified" -> R.string.ai_user_verified
                else -> R.string.ai_extracted
            }), style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = { evidence = !evidence }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ai_evidence)) }
            if (evidence) {
                Text(item.evidence)
                if (item.theme.isNotEmpty()) Text(item.theme)
                if (item.context.isNotEmpty()) Text(item.context)
                Text(stringResource(R.string.ai_provenance, item.model, item.promptVersion, item.schemaVersion))
                Text(stringResource(R.string.ai_confidence, item.confidence.toString()))
            }
            TextButton(enabled = !busy, onClick = { actions = !actions }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ai_actions)) }
            if (actions) {
                OutlinedButton(enabled = !busy, onClick = onEdit, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.ai_correct)) }
                OutlinedButton(enabled = !busy, onClick = { onAction("reject") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.ai_reject)) }
                if (item.kind == "knowledge") OutlinedButton(enabled = !busy, onClick = { onAction("verify") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.ai_verify)) }
                OutlinedButton(enabled = !busy, onClick = { onAction("delete") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.ai_delete)) }
            }
        }
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, enabled: Boolean, checkbox: Boolean = false, change: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled,
        role = if (checkbox) Role.Checkbox else Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (checkbox) Checkbox(checked, null, enabled = enabled) else Switch(checked, null, enabled = enabled)
        Text(label, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun AiError(error: AiFailure) {
    Text(stringResource(when (error) {
        AiFailure.AUTH -> R.string.sync_auth_error
        AiFailure.TLS -> R.string.sync_tls_error
        AiFailure.KEY -> R.string.sync_key_error
        AiFailure.CONFIGURATION -> R.string.ai_configuration_error
        AiFailure.SOURCE_CHANGED -> R.string.ai_source_changed
        AiFailure.CONFLICT -> R.string.ai_conflict
        AiFailure.LIMITED -> R.string.ai_limited
        AiFailure.NOT_FOUND -> R.string.ai_not_found
        AiFailure.INCOMPATIBLE -> R.string.ai_incompatible
        else -> R.string.ai_unreachable
    }), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}
private fun providerKind(kind: String): Int = when (kind) { "self_hosted" -> R.string.ai_self_hosted; "cloud" -> R.string.ai_cloud; else -> R.string.ai_disabled }
private fun analysisState(state: String): Int = when (state) {
    "QUEUED" -> R.string.ai_queued; "RUNNING" -> R.string.ai_running; "RETRY_WAIT" -> R.string.ai_retry_wait
    "SUCCEEDED" -> R.string.ai_succeeded; "ACTION_REQUIRED" -> R.string.ai_action_required
    "STALE" -> R.string.ai_stale; "DISABLED" -> R.string.ai_disabled; else -> R.string.ai_unanalysed
}
private fun workError(code: String): Int = when (code) {
    "PROVIDER_AUTH", "CONFIGURATION", "PROVIDER_CHANGED", "DESTINATION", "REDIRECT", "MODEL_OR_REQUEST" -> R.string.ai_provider_error
    "INVALID_OUTPUT", "EMPTY", "TRUNCATED", "REFUSAL" -> R.string.ai_output_error
    "AI_LIMIT", "RATE_LIMIT" -> R.string.ai_limited
    "SOURCE_CHANGED", "SOURCE_OR_CONSENT_CHANGED" -> R.string.ai_source_changed
    "TLS" -> R.string.ai_provider_tls
    else -> R.string.ai_work_error
}
