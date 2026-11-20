package com.nikodindon.memopousse.proposals

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.isActive
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.knowledge.KnowledgeResult
import kotlinx.coroutines.delay

@Composable
fun ProposalPane(model: ProposalViewModel, results: List<KnowledgeResult>, ready: Boolean) {
    val state by model.state.collectAsStateWithLifecycle()
    val drafts by model.drafts.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<KnowledgeResult?>(null) }
    var renew by rememberSaveable { mutableStateOf(false) }
    var cloud by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(model) { model.load() }
    DisposableEffect(model) { onDispose { model.stop() } }
    LaunchedEffect(results, ready) { if (ready) model.eligibility(results) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(model, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                delay(5000)
                if (model.state.value.batch?.state in setOf("QUEUED", "RUNNING", "RETRY_WAIT")) model.refresh()
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.proposal_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.proposal_help))
        if (state.busy) CircularProgressIndicator()
        if (state.error) Text(stringResource(R.string.proposal_error), color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        state.provider?.let { provider ->
            Text(stringResource(R.string.proposal_provider, provider.model, provider.url))
            if (provider.kind != "disabled") Text(stringResource(if (provider.kind == "cloud") R.string.proposal_cloud else R.string.proposal_local))
            if (!provider.available) Text(stringResource(R.string.proposal_disabled))
            for (result in results.filter { ProposalRules.eligible(it.kind, it.status, it.verification) }) {
                Text(result.content)
                OutlinedButton(enabled = !state.busy && provider.available && ready, onClick = { selected = result; cloud = false; renew = false },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.proposal_generate)) }
                if (state.batch?.resultId == result.id && state.batch?.state in setOf("SUCCEEDED", "ACTION_REQUIRED", "STALE")) {
                    OutlinedButton(enabled = !state.busy && provider.available && ready, onClick = { selected = result; cloud = false; renew = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.proposal_regenerate)) }
                }
                TextButton(enabled = !state.busy, onClick = { model.refresh(result.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.proposal_refresh)) }
            }
        }
        state.batch?.let { batch -> Text(stringResource(when (batch.state) {
            "SUCCEEDED" -> R.string.proposal_ready
            "STALE" -> R.string.proposal_stale
            "ACTION_REQUIRED" -> R.string.proposal_error
            else -> R.string.proposal_waiting
        }), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        Text(stringResource(R.string.proposal_created_count, drafts.count { it.decision == "ACCEPTED" }))
        for (draft in drafts) {
            var question by rememberSaveable(draft.id) { mutableStateOf(draft.question) }
            var answer by rememberSaveable(draft.id) { mutableStateOf(draft.answer) }
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(when {
                    draft.stale -> R.string.proposal_stale
                    draft.decision == "ACCEPTED" -> R.string.proposal_accepted
                    draft.decision == "REJECTED" -> R.string.proposal_rejected
                    else -> R.string.proposal_pending
                }), style = MaterialTheme.typography.titleMedium)
                if (draft.decision == "PENDING" && !draft.stale) {
                    OutlinedTextField(question, { question = it }, enabled = !state.busy, label = { Text(stringResource(R.string.review_question)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(answer, { answer = it }, enabled = !state.busy, label = { Text(stringResource(R.string.review_answer)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                } else { Text(draft.question); Text(draft.answer) }
                Text(draft.provenance.evidence)
                Text(stringResource(R.string.proposal_provenance, draft.provenance.model, draft.provenance.promptVersion, draft.provenance.resultRevision))
                if (draft.decision == "PENDING" && !draft.stale) {
                    val valid = com.nikodindon.memopousse.review.ReviewRules.valid(question, answer)
                    OutlinedButton(enabled = !state.busy && valid, onClick = { model.save(draft.id, question, answer) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.proposal_save)) }
                    Button(enabled = !state.busy && valid && ready && results.any { it.id == draft.provenance.resultId && it.revision == draft.provenance.resultRevision && ProposalRules.eligible(it.kind, it.status, it.verification) }, onClick = { model.accept(draft.id, question, answer) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.proposal_accept)) }
                    OutlinedButton(enabled = !state.busy, onClick = { model.reject(draft.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.proposal_reject)) }
                }
            } }
        }
    }
    if (selected != null) {
        val result = selected!!
        val provider = state.provider
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(stringResource(R.string.proposal_generate)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(if (renew) R.string.proposal_renew_consent else R.string.proposal_consent))
                Text(stringResource(R.string.proposal_provider, provider?.model.orEmpty(), provider?.url.orEmpty()))
                Text(result.content)
                if (provider?.kind == "cloud") Row { Checkbox(cloud, { cloud = it }); Text(stringResource(R.string.proposal_cloud_consent)) }
            } },
            confirmButton = { TextButton(enabled = provider != null && (provider.kind != "cloud" || cloud), onClick = {
                selected = null; model.generate(result, cloud, renew)
            }) { Text(stringResource(R.string.proposal_confirm)) } },
            dismissButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.cancel)) } })
    }
}
