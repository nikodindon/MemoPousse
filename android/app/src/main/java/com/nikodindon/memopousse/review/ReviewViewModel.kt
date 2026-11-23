package com.nikodindon.memopousse.review

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewViewModel(val repository: ReviewRepository, private val saved: SavedStateHandle) : ViewModel() {
    private val dao = repository.dao
    val route = saved.getStateFlow("reviewRoute", "list")
    val cardId = saved.getStateFlow("reviewCard", "")
    val sourceId = saved.getStateFlow("reviewSource", "")
    val question = saved.getStateFlow("reviewQuestion", "")
    val answer = saved.getStateFlow("reviewAnswer", "")
    val search = saved.getStateFlow("reviewSearch", "")
    private val limit = MutableStateFlow(50)
    val sessionId = saved.getStateFlow("reviewSession", "")
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow(false)
    val error = _error.asStateFlow()
    private val sharing = SharingStarted.WhileSubscribed(5000)
    val cards = combine(search, limit) { query, size -> query to size }.flatMapLatest { (query, size) -> dao.cards(query, size) }
        .catch { _error.value = true }.stateIn(viewModelScope, sharing, emptyList())
    val count = search.flatMapLatest { dao.count(it) }.catch { _error.value = true }.stateIn(viewModelScope, sharing, 0)
    val provenance = cardId.flatMapLatest { repository.database.proposals().observeProvenance(it) }.stateIn(viewModelScope, sharing, null)
    val card = cardId.flatMapLatest { dao.observeCard(it) }.catch { _error.value = true }.stateIn(viewModelScope, sharing, null)
    val history = cardId.combine(limit) { id, size -> id to size }.flatMapLatest { (id, size) -> dao.history(id, size + 1).map { ReviewHistoryPage.from(it, size) } }
        .catch { _error.value = true }.stateIn(viewModelScope, sharing, ReviewHistoryPage(emptyList(), false))
    val active = repository.active.catch { _error.value = true }.stateIn(viewModelScope, sharing, null)
    val session = sessionId.flatMapLatest { dao.observeSession(it) }.catch { _error.value = true }.stateIn(viewModelScope, sharing, null)
    val current = sessionId.flatMapLatest { dao.question(it) }.catch { _error.value = true }.stateIn(viewModelScope, sharing, null)
    val progress = sessionId.flatMapLatest { dao.progress(it) }.catch { _error.value = true }.stateIn(viewModelScope, sharing, SessionProgress())
    // Refresh local-day boundaries while this screen is observed (also handles midnight/timezone changes).
    val statistics = flow {
        while (true) {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            emit(today.atStartOfDay(zone).toInstant().toEpochMilli() to today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            kotlinx.coroutines.delay(60000)
        }
    }.distinctUntilChanged().flatMapLatest { (start, end) -> dao.statistics(start, end) }
        .catch { _error.value = true }.stateIn(viewModelScope, sharing, ReviewStatistics())

    init {
        viewModelScope.launch {
            sourceId.flatMapLatest { id ->
                if (id.isEmpty()) flowOf(id to null) else dao.source(id).map { id to it }
            }.catch { _error.value = true }.collect { (id, source) ->
                if (id.isNotEmpty() && sourceId.value == id && source == null) {
                    saved["reviewQuestion"] = ""
                    saved["reviewAnswer"] = ""
                    saved["reviewSource"] = ""
                    if (route.value == "editor") { saved["reviewRoute"] = "list"; _error.value = true }
                }
            }
        }
    }

    private fun work(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        _error.value = false
        viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { _error.value = true }
            finally { _busy.value = false }
        }
    }
    fun query(value: String) { saved["reviewSearch"] = value.take(ReviewRules.MAX_QUESTION); limit.value = 50 }
    fun more() { limit.value += 50 }
    fun open(id: String) { saved["reviewCard"] = id; saved["reviewRoute"] = "detail"; limit.value = 50 }
    fun statistics() { saved["reviewRoute"] = "statistics" }
    fun daily() { saved["reviewRoute"] = "daily"; saved["reviewReturn"] = "daily"; _error.value = false }
    fun free() { saved["reviewRoute"]="free"; saved["reviewReturn"]="free"; _error.value=false }
    fun pause() { when(saved.get<String>("reviewReturn")) { "daily"->daily();"free"->free();else->list() } }
    fun list() { saved["reviewReturn"] = "list"; saved["reviewRoute"] = "list"; _error.value = false }
    fun beginEditor(source: String) {
        saved["reviewSource"] = source
        saved["reviewEditId"] = UUID.randomUUID().toString()
        saved["reviewEditRevision"] = 0L
        saved["reviewQuestion"] = ""
        saved["reviewAnswer"] = ""
        saved["reviewRoute"] = "editor"
    }
    fun edit(card: ReviewCard) {
        saved["reviewSource"] = card.captureId
        saved["reviewEditId"] = card.id
        saved["reviewEditRevision"] = card.revision
        saved["reviewQuestion"] = card.question
        saved["reviewAnswer"] = card.answer
        saved["reviewRoute"] = "editor"
    }
    fun question(value: String) { saved["reviewQuestion"] = value }
    fun answer(value: String) { saved["reviewAnswer"] = value }
    fun save() {
        if (route.value != "editor" || !ReviewRules.valid(question.value, answer.value)) return
        val id = saved.get<String>("reviewEditId") ?: return
        val revision = saved.get<Long>("reviewEditRevision") ?: return
        val q = question.value
        val a = answer.value
        val source = sourceId.value
        work {
            if (revision == 0L) repository.create(id, source, q, a) else repository.edit(id, revision, q, a)
            open(id)
            saved["reviewQuestion"] = ""
            saved["reviewAnswer"] = ""
        }
    }
    fun delete(id: String) = work { repository.delete(id); list() }
    fun startDue() = work {
        val id=repository.startDueReview()
        if(id==null) daily() else { saved["reviewSession"]=id; saved["reviewReturn"]="daily"; saved["reviewRoute"]="session" }
    }
    fun discover() = work {
        val id=repository.startNewCards()
        if(id==null) daily() else { saved["reviewSession"]=id; saved["reviewReturn"]="daily"; saved["reviewRoute"]="session" }
    }
    fun start(difficult: Boolean) = work {
        saved["reviewReturn"] = if(route.value=="free") "free" else "list"
        saved["reviewSession"] = repository.start(difficult)
        saved["reviewRoute"] = "session"
    }
    fun resume(id: String) { saved["reviewSession"] = id; saved["reviewRoute"] = "session" }
    fun reveal(id: String) = work { repository.reveal(id) }
    fun grade(id: String, rating: Int) = work { repository.grade(id, rating) }
    fun finish() = work { repository.finish(sessionId.value); pause() }
}
