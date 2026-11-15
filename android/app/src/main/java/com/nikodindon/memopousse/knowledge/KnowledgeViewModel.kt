package com.nikodindon.memopousse.knowledge

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nikodindon.memopousse.BuildConfig
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.sync.Credentials
import java.security.GeneralSecurityException
import java.security.ProviderException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

interface KnowledgeRemote {
    suspend fun configuration(): AiConfiguration
    suspend fun analysis(): CaptureAnalysis
    suspend fun authorize(fingerprint: String, enabled: Boolean, cloud: Boolean, automatic: Boolean): AiConfiguration
    suspend fun request(fingerprint: String, retry: Boolean, confirmProviderChange: Boolean = false): CaptureAnalysis
    suspend fun review(item: KnowledgeResult, action: String, content: String?)
    suspend fun delete(item: KnowledgeResult)
}

class ServerKnowledgeRemote(private val app: MemoPousseApplication, private val capture: RawCapture? = null) : KnowledgeRemote {
    private val api = HttpKnowledgeApi(BuildConfig.DEBUG)
    private suspend fun <T> call(action: (Credentials) -> T): T = withContext(Dispatchers.IO) {
        val config = app.captures.dao.config() ?: throw AiProblem(AiFailure.CONFIGURATION)
        if (!config.enabled || config.url.isEmpty() || config.encryptedToken.isEmpty() ||
            (capture != null && (capture.deleted || capture.syncState != "SYNCED" || capture.serverUrl != config.url))) {
            throw AiProblem(AiFailure.CONFIGURATION)
        }
        val token = try { app.tokenCipher.decrypt(config.encryptedToken, config.url) }
            catch (_: GeneralSecurityException) { throw AiProblem(AiFailure.KEY) }
            catch (_: ProviderException) { throw AiProblem(AiFailure.KEY) }
        val result = action(Credentials(config.url, token))
        // Never expose a late answer from a server whose configuration has been changed.
        if (app.captures.dao.config()?.epoch != config.epoch) throw AiProblem(AiFailure.CONFIGURATION)
        if (capture != null) {
            val current = app.captures.dao.find(capture.id)
            if (current == null || current.deleted || current.serverUrl != config.url || current.syncState != "SYNCED") {
                throw AiProblem(AiFailure.SOURCE_CHANGED)
            }
        }
        result
    }
    override suspend fun configuration() = call(api::configuration)
    override suspend fun analysis() = call { api.analysis(it, capture ?: throw AiProblem(AiFailure.CONFIGURATION)) }
    override suspend fun authorize(fingerprint: String, enabled: Boolean, cloud: Boolean, automatic: Boolean) =
        call { api.authorize(it, fingerprint, enabled, cloud, automatic) }
    override suspend fun request(fingerprint: String, retry: Boolean, confirmProviderChange: Boolean) = call {
        api.request(it, capture ?: throw AiProblem(AiFailure.CONFIGURATION), fingerprint, retry, confirmProviderChange)
    }
    override suspend fun review(item: KnowledgeResult, action: String, content: String?) = call { api.review(it, item, action, content) }
    override suspend fun delete(item: KnowledgeResult) = call { api.delete(it, item) }
}

data class KnowledgeUiState(
    val configuration: AiConfiguration? = null,
    val analysis: CaptureAnalysis? = null,
    val busy: Boolean = false,
    val error: AiFailure? = null,
    val saved: Boolean = false,
)

/** Screen-scoped, volatile results only. The original Room capture is never replaced. */
class KnowledgeViewModel(private val remote: KnowledgeRemote, private val forCapture: Boolean) : ViewModel() {
    private val mutableState = MutableStateFlow(KnowledgeUiState())
    val state: StateFlow<KnowledgeUiState> = mutableState
    private var call: Job? = null
    private var epoch = 0L
    private fun action(block: suspend () -> KnowledgeUiState) {
        if (mutableState.value.busy) return
        mutableState.value = mutableState.value.copy(busy = true, error = null, saved = false)
        val turn = ++epoch
        call = viewModelScope.launch {
            try {
                val result = block()
                currentCoroutineContext().ensureActive()
                if (turn == epoch) mutableState.value = result
            }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (problem: AiProblem) { if (turn == epoch) mutableState.value = mutableState.value.copy(analysis = null, error = problem.reason) }
            catch (_: Exception) { if (turn == epoch) mutableState.value = mutableState.value.copy(analysis = null, error = AiFailure.UNREACHABLE) }
            finally { if (turn == epoch) mutableState.value = mutableState.value.copy(busy = false) }
        }
    }
    fun load() = action {
        val config = remote.configuration()
        val analysis = if (forCapture) remote.analysis() else null
        mutableState.value.copy(configuration = config, analysis = analysis)
    }
    fun refresh() = action { mutableState.value.copy(analysis = remote.analysis()) }
    fun authorize(enabled: Boolean, cloud: Boolean, automatic: Boolean) = action {
        val config = mutableState.value.configuration ?: throw AiProblem(AiFailure.CONFIGURATION)
        if (enabled && !config.available) throw AiProblem(AiFailure.CONFIGURATION)
        if (enabled && config.kind == "cloud" && !cloud) throw AiProblem(AiFailure.CONFIGURATION)
        mutableState.value.copy(
            configuration = remote.authorize(config.fingerprint, enabled, cloud, automatic), saved = true,
        )
    }
    fun request(retry: Boolean = false, confirmProviderChange: Boolean = false) = action {
        val config = mutableState.value.configuration ?: throw AiProblem(AiFailure.CONFIGURATION)
        if (!forCapture || !config.enabled || !config.available || (config.kind == "cloud" && !config.remoteConsent)) {
            throw AiProblem(AiFailure.UNAVAILABLE)
        }
        mutableState.value.copy(analysis = remote.request(config.fingerprint, retry, confirmProviderChange))
    }
    fun review(item: KnowledgeResult, reviewAction: String, content: String? = null, done: () -> Unit = {}) = action {
        remote.review(item, reviewAction, content)
        val result = mutableState.value.copy(analysis = remote.analysis())
        currentCoroutineContext().ensureActive()
        done()
        result
    }
    fun delete(item: KnowledgeResult, done: () -> Unit) = action {
        remote.delete(item)
        val result = mutableState.value.copy(analysis = remote.analysis())
        currentCoroutineContext().ensureActive()
        done()
        result
    }
    fun clear() {
        epoch++
        call?.cancel()
        mutableState.value = KnowledgeUiState()
    }
}
