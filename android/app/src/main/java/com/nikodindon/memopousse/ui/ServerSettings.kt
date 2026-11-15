package com.nikodindon.memopousse.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nikodindon.memopousse.BuildConfig
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.data.SyncConfig
import com.nikodindon.memopousse.sync.*
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ServerViewModel(private val app: MemoPousseApplication) : ViewModel() {
    val config = app.captures.config.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val outbox = app.captures.outbox.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow("")

    private suspend fun credentials(url: String, token: String): Credentials {
        val origin = try { SyncPolicy.normalizeUrl(url, BuildConfig.DEBUG) } catch (_: Exception) { throw InvalidAddress() }
        val saved = app.captures.dao.config()
        val secret = if (token.isNotEmpty()) token else {
            if (saved?.url != origin || saved.encryptedToken.isEmpty()) throw MissingToken()
            app.tokenCipher.decrypt(saved.encryptedToken, origin)
        }
        if (!SyncPolicy.validToken(secret)) throw MissingToken()
        return Credentials(origin, secret)
    }
    private class InvalidAddress : Exception()
    private class MissingToken : Exception()

    fun apply(url: String, token: String, enabled: Boolean, includeExisting: Boolean, onSaved: () -> Unit) = launchAction {
        withContext(Dispatchers.IO) {
            val old = app.captures.dao.config()
            if (!enabled && token.isEmpty() && url == old?.url) {
                app.captures.configure(old.copy(enabled = false), false)
                return@withContext
            }
            val auth = credentials(url, token)
            val encrypted = app.tokenCipher.encrypt(auth.token, auth.url)
            app.captures.configure(SyncConfig(url = auth.url, encryptedToken = encrypted, enabled = enabled), includeExisting)
        }
        message.value = "SAVED"
        onSaved()
    }

    fun test(url: String, token: String) = launchAction {
        val result = withContext(Dispatchers.IO) { HttpSyncApi(BuildConfig.DEBUG).ready(credentials(url, token)) }
        message.value = if (result == SyncFailure.RETRY) "TEST_RETRY" else result?.name ?: "CONNECTED"
    }

    fun forget(onForgotten: () -> Unit) = launchAction {
        app.captures.configure(SyncConfig(), false)
        message.value = "SAVED"
        onForgotten()
    }

    fun sync() = launchAction {
        app.captures.retryNow()
        SyncScheduler.enqueue(app, manual = true)
        message.value = "QUEUED"
    }

    private fun launchAction(action: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        message.value = ""
        viewModelScope.launch {
            try { action() }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: InvalidAddress) { message.value = "URL" }
            catch (_: MissingToken) { message.value = "AUTH" }
            catch (_: java.security.GeneralSecurityException) { message.value = "KEY" }
            catch (_: java.security.ProviderException) { message.value = "KEY" }
            catch (_: Exception) { message.value = "SETTINGS" }
            finally { busy.value = false }
        }
    }
}

@Composable
fun ServerSettings(app: MemoPousseApplication) {
    val model: ServerViewModel = viewModel(factory = viewModelFactory { initializer { ServerViewModel(app) } })
    val config by model.config.collectAsStateWithLifecycle()
    val pending by model.outbox.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val resultPosition = remember { BringIntoViewRequester() }
    LaunchedEffect(message) { if (message.isNotEmpty()) resultPosition.bringIntoView() }
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(false) }
    var includeExisting by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { model.message.value = "" } }
    LaunchedEffect(config?.url, config?.enabled) { url = config?.url.orEmpty(); enabled = config?.enabled == true }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.server_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.sync_scope))
        OutlinedTextField(value = url, onValueChange = { url = it; model.message.value = "" }, enabled = !busy,
            modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.server_url)) },
            singleLine = true, isError = message == "URL",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }))
        OutlinedTextField(value = token, onValueChange = { token = it; model.message.value = "" }, enabled = !busy,
            modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.server_token)) },
            singleLine = true, isError = message == "AUTH", visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }))
        if (config?.encryptedToken?.isNotEmpty() == true) Text(stringResource(R.string.token_stored))
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = enabled, enabled = !busy, role = Role.Switch,
                onValueChange = { enabled = it; model.message.value = "" }),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = enabled, enabled = !busy, onCheckedChange = null)
            Text(stringResource(R.string.sync_enabled), modifier = Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = includeExisting, enabled = !busy, role = Role.Checkbox,
                onValueChange = { includeExisting = it }),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Checkbox(checked = includeExisting, enabled = !busy, onCheckedChange = null)
            Text(stringResource(R.string.send_existing), modifier = Modifier.weight(1f))
        }
        Button(enabled = !busy, onClick = { focus.clearFocus(); model.apply(url, token, enabled, includeExisting) { token = ""; includeExisting = false } }) {
            Text(stringResource(R.string.save_server))
        }
        OutlinedButton(enabled = !busy, onClick = { focus.clearFocus(); model.test(url, token) }) { Text(stringResource(R.string.test_server)) }
        if (message.isNotEmpty()) Text(stringResource(syncMessage(message)),
            modifier = Modifier.bringIntoViewRequester(resultPosition).semantics { liveRegion = LiveRegionMode.Polite })
        OutlinedButton(enabled = !busy && config?.enabled == true, onClick = { focus.clearFocus(); model.sync() }) { Text(stringResource(R.string.sync_now)) }
        if (config?.url?.isNotEmpty() == true) TextButton(enabled = !busy, onClick = { confirmForget = true }) {
            Text(stringResource(R.string.forget_server))
        }
        if (busy) CircularProgressIndicator()
        Text(stringResource(R.string.pending_count, pending.size))
        Text(if (config?.url.isNullOrEmpty()) stringResource(R.string.server_not_configured)
            else if ((config?.lastSuccess ?: 0) > 0) stringResource(R.string.last_sync,
            DateFormat.getDateTimeInstance().format(Date(config!!.lastSuccess))) else stringResource(R.string.never_synced))
        val lastError = config?.lastError.orEmpty()
        if (lastError.isNotEmpty() && lastError != message) Text(stringResource(R.string.last_sync_error, stringResource(syncMessage(lastError))))
        if (pending.any { it.serverUrl != config?.url }) Text(stringResource(R.string.other_destination))
    }
    if (confirmForget) AlertDialog(onDismissRequest = { confirmForget = false },
        title = { Text(stringResource(R.string.forget_server)) },
        text = { Text(stringResource(R.string.forget_server_help)) },
        confirmButton = { TextButton(onClick = {
            confirmForget = false
            model.forget { token = ""; includeExisting = false }
        }) { Text(stringResource(R.string.forget_server)) } },
        dismissButton = { TextButton(onClick = { confirmForget = false }) { Text(stringResource(R.string.cancel)) } })
}

private fun syncMessage(code: String): Int = when (code) {
    "TEST_RETRY" -> R.string.server_test_unreachable
    "CONNECTED" -> R.string.server_connected
    "SAVED" -> R.string.server_saved
    "QUEUED" -> R.string.sync_queued
    "AUTH" -> R.string.sync_auth_error
    "TLS" -> R.string.sync_tls_error
    "URL" -> R.string.sync_url_error
    "CONFLICT" -> R.string.sync_conflict
    "INCOMPATIBLE" -> R.string.sync_incompatible
    "KEY" -> R.string.sync_key_error
    "SETTINGS" -> R.string.sync_settings_error
    else -> R.string.sync_unreachable
}
