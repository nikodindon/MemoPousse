package com.nikodindon.memopousse.proposals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nikodindon.memopousse.BuildConfig
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.knowledge.*
import com.nikodindon.memopousse.sync.Credentials
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

interface ProposalRemote {
    suspend fun configuration(): CardProvider
    suspend fun epoch(): String
    suspend fun request(local: LocalCardRequest): ProposalBatch
    suspend fun requests(resultId: String): List<ProposalBatch>
    suspend fun status(id: String): ProposalBatch
}
class ServerProposalRemote(private val app: MemoPousseApplication, private val source: RawCapture) : ProposalRemote {
    private val api = HttpKnowledgeApi(BuildConfig.DEBUG)
    private suspend fun <T> call(block: (Credentials) -> T): T = withContext(Dispatchers.IO) {
        val config = app.captures.dao.config() ?: throw AiProblem(AiFailure.CONFIGURATION)
        if (!config.enabled || config.url != source.serverUrl || source.syncState != "SYNCED") throw AiProblem(AiFailure.CONFIGURATION)
        val token = try { app.tokenCipher.decrypt(config.encryptedToken, config.url) } catch (_: java.security.GeneralSecurityException) { throw AiProblem(AiFailure.KEY) }
        val value = block(Credentials(config.url, token))
        val current = app.captures.dao.find(source.id)
        if (app.captures.dao.config()?.epoch != config.epoch || current == null || current.deleted || current.serverUrl != config.url || current.remoteRevision != source.remoteRevision) throw AiProblem(AiFailure.SOURCE_CHANGED)
        value
    }
    override suspend fun epoch() = app.captures.dao.config()?.epoch ?: throw AiProblem(AiFailure.CONFIGURATION)
    override suspend fun configuration() = call(api::cardProvider)
    override suspend fun request(local: LocalCardRequest) = call { api.requestCards(it, source, local) }
    override suspend fun requests(resultId: String) = call { api.cardRequests(it, source, resultId) }
    override suspend fun status(id: String) = call { api.cardRequest(it, source, id) }
}

data class ProposalUiState(val provider: CardProvider? = null, val busy: Boolean = false,
    val error: Boolean = false, val batch: ProposalBatch? = null, val accepted: String? = null)

class ProposalViewModel(private val repository: ProposalRepository, private val remote: ProposalRemote,
    private val captureId: String) : ViewModel() {
    private val mutable = MutableStateFlow(ProposalUiState())
    val state = mutable.asStateFlow()
    val drafts = repository.dao.drafts(captureId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private var operation: Job? = null
    private fun action(block: suspend () -> Unit) {
        if (mutable.value.busy) return
        mutable.update { it.copy(busy = true, error = false, accepted = null) }
        operation = viewModelScope.launch {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (problem: AiProblem) {
                if (problem.reason in setOf(AiFailure.NOT_FOUND, AiFailure.SOURCE_CHANGED)) repository.invalidate(captureId, emptyMap())
                mutable.update { it.copy(error = true) }
            }
            catch (_: Exception) { mutable.update { it.copy(error = true) } }
            finally { mutable.update { it.copy(busy = false) } }
        }
    }
    fun load() = action {
        mutable.update { it.copy(provider = remote.configuration()) }
        val pending = repository.dao.requests(captureId).lastOrNull { it.state in setOf("QUEUED", "RUNNING", "RETRY_WAIT") }
        if (pending != null) {
            val batch = remote.status(pending.id)
            repository.cache(batch, remote.epoch())
            mutable.update { it.copy(batch = batch) }
        }
    }
    fun generate(result: KnowledgeResult, cloudConsent: Boolean, renew: Boolean = false) = action {
        check(ProposalRules.eligible(result.kind, result.status, result.verification))
        val provider = remote.configuration()
        val epoch = remote.epoch()
        val local = repository.prepare(captureId, result.id, result.revision, provider, epoch, cloudConsent, renew)
        val batch = remote.request(local)
        repository.cache(batch, epoch)
        mutable.update { it.copy(provider = provider, batch = batch) }
    }
    fun refresh(resultId: String? = null) = action {
        val epoch = remote.epoch()
        val batches = if (resultId != null) remote.requests(resultId) else mutable.value.batch?.let { listOf(remote.status(it.id)) }.orEmpty()
        for (batch in batches) repository.cache(batch, epoch)
        mutable.update { it.copy(batch = batches.firstOrNull() ?: it.batch) }
    }
    fun eligibility(results: List<KnowledgeResult>) = viewModelScope.launch {
        repository.invalidate(captureId, results.filter { ProposalRules.eligible(it.kind, it.status, it.verification) }.associate { it.id to it.revision })
    }
    fun save(id: String, question: String, answer: String) = action { repository.saveDraft(id, question, answer) }
    fun reject(id: String) = action { repository.reject(id) }
    fun accept(id: String, question: String, answer: String) = action {
        val draft = repository.dao.draft(id) ?: error("Missing proposal")
        if (draft.decision == "PENDING") repository.saveDraft(id, question, answer)
        val fresh = remote.status(draft.requestId)
        repository.cache(fresh, remote.epoch())
        val card = repository.accept(id, fresh)
        mutable.update { it.copy(accepted = card, batch = fresh) }
    }
    fun stop() { operation?.cancel() }
}
