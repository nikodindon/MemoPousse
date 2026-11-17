package com.nikodindon.memopousse.audio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.BuildConfig
import com.nikodindon.memopousse.sync.Credentials
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AudioViewModel(private val app: MemoPousseApplication) : ViewModel() {
    val repository = app.audios
    val recorder = app.voiceRecorder
    val configuration = MutableStateFlow<SttConfiguration?>(null)
    val error = MutableStateFlow("")
    val busy = MutableStateFlow(true)
    val text = MutableStateFlow("")
    private val editLock = Mutex()
    private val editor = TranscriptEditor()
    init { viewModelScope.launch(Dispatchers.IO) { try { recorder.recover() } finally { busy.value = false } } }
    fun select(draft: AudioDraft) { text.value = editor.select(draft.id, draft.editedText); configuration.value = null; error.value = "" }
    fun updateFromDraft(draft: AudioDraft) { text.value = editor.refresh(draft.id, draft.editedText) }
    fun edit(id: String, value: String) {
        text.value = editor.edit(id, value)
        viewModelScope.launch(Dispatchers.IO) {
            try { editLock.withLock { repository.edit(id, value) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { error.value = "SAVE" }
        }
    }
    fun selectLanguage(id: String, value: String) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try { repository.selectLanguage(id, value); error.value = "" }
            catch (_: Exception) { error.value = "SAVE" }
            finally { busy.value = false }
        }
    }
    fun loadConfiguration() {
        if (busy.value) return
        busy.value = true; configuration.value = null; error.value = ""
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val config = app.captures.dao.config() ?: kotlin.error("SERVER")
                require(config.enabled)
                val reply = AudioApi(BuildConfig.DEBUG).configuration(Credentials(config.url, app.tokenCipher.decrypt(config.encryptedToken, config.url)))
                if (app.captures.dao.config()?.epoch == config.epoch) configuration.value = reply.copy(serverUrl = config.url, serverEpoch = config.epoch)
            } catch (_: Exception) { error.value = "SERVER" }
            finally { busy.value = false }
        }
    }
    fun authorize(id: String, cloud: Boolean) {
        val config = configuration.value ?: return
        if (busy.value) return
        busy.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try { repository.authorize(id, config, cloud); error.value = "" }
            catch (_: Exception) { error.value = "CONSENT" }
            finally { busy.value = false }
        }
    }
    fun approve(id: String, done: (String) -> Unit) {
        if (busy.value) return
        busy.value = true
        val snapshot = text.value
        viewModelScope.launch(Dispatchers.IO) {
            try { val captureId = repository.approve(id, snapshot); withContext(Dispatchers.Main) { done(captureId) } }
            catch (_: Exception) { error.value = "SAVE" }
            finally { busy.value = false }
        }
    }
    fun delete(id: String) {
        recorder.stopPlayback()
        viewModelScope.launch(Dispatchers.IO) { try { repository.delete(id) } catch (_: Exception) { error.value = "SAVE" } }
    }
}
