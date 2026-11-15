package com.nikodindon.memopousse.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nikodindon.memopousse.data.Captures
import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.domain.CaptureRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CaptureViewModel(
    private val repository: Captures,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    val draft: StateFlow<String> = savedState.getStateFlow("draft", "")
    private val _saving = MutableStateFlow(false)
    val saving = _saving.asStateFlow()
    private val _error = MutableStateFlow(false)
    val error = _error.asStateFlow()
    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()
    private val _loadFailed = MutableStateFlow(false)
    val loadFailed = _loadFailed.asStateFlow()
    val notes: StateFlow<List<RawCapture>> = repository.all
        .onEach { _loading.value = false }
        .catch { _loading.value = false; _loadFailed.value = true; _error.value = true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _savedId = MutableStateFlow<String?>(null)
    val savedId = _savedId.asStateFlow()

    fun updateDraft(text: String) { savedState["draft"] = text }
    fun clearError() { _error.value = false }
    fun consumeSaved() { _savedId.value = null }

    fun save(language: String) {
        if (_saving.value || !CaptureRules.isValid(draft.value)) return
        val text = draft.value
        _saving.value = true
        _error.value = false
        viewModelScope.launch {
            try {
                val id = repository.save(text, language)
                savedState["draft"] = ""
                _savedId.value = id
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _error.value = true
            } finally {
                _saving.value = false
            }
        }
    }

    fun delete(id: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            try {
                repository.delete(id)
                onDeleted()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _error.value = true
            }
        }
    }
}
