package com.nikodindon.memopousse.backup

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class BackupUiState(
    val busy: Boolean = false, val counts: BackupCounts? = null, val createdAt: Long = 0,
    val size: Long = 0, val hash: String = "", val payloadHash: Boolean = false, val preview: BackupPlan? = null,
    val result: String = "", val applied: BackupPlan? = null, val error: String = "", val location: String = "", val documentUri: String = "",
)

class BackupViewModel(private val repository: BackupRepository, private val cache: File, private val dispose: (File) -> Unit) : ViewModel() {
    private val _state = MutableStateFlow(BackupUiState())
    val state = _state.asStateFlow()
    private var prepared: File? = null
    private var archive: BackupArchive? = null
    private fun work(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, result = "", error = "") }
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { block() } }
            catch (e: CancellationException) { throw e }
            catch (e: BackupFailure) { _state.update { it.copy(error = e.code) } }
            catch (_: SecurityException) { _state.update { it.copy(error = "ACCESS") } }
            catch (e: IOException) {
                val noSpace = generateSequence<Throwable>(e) { it.cause }.any {
                    it is android.system.ErrnoException && it.errno == android.system.OsConstants.ENOSPC
                }
                _state.update { it.copy(error = if (noSpace) "SPACE" else "ACCESS") }
            }
            catch (_: Exception) { _state.update { it.copy(error = "INVALID") } }
            finally { _state.update { it.copy(busy = false) } }
        }
    }
    private fun discard() { prepared?.delete(); prepared = null; archive = null }
    fun cancel() {
        if (_state.value.busy) return
        archive = null
        val file = prepared; prepared = null
        if (file != null) dispose(file)
        _state.value = BackupUiState(result = "CANCELLED")
    }
    fun prepareExport() = work {
        discard()
        cache.listFiles()?.filter { it.name.matches(Regex("""backup-[0-9a-f-]{36}\.json""")) && it.lastModified() < System.currentTimeMillis() - 86400000 }?.forEach { it.delete() }
        val snapshot = repository.snapshot() // Transaction ends before any file/document write.
        val date = System.currentTimeMillis()
        val file = File(cache, "backup-${UUID.randomUUID()}.json")
        try {
            file.outputStream().buffered().use { BackupFormat.write(snapshot, date, it) }
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input -> val buffer = ByteArray(8192); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
            prepared = file
            _state.value = BackupUiState(busy = true, counts = snapshot.counts, createdAt = date, size = file.length(), hash = digest.digest().joinToString("") { "%02x".format(it) })
        } catch (e: Exception) { file.delete(); throw e }
    }
    fun export(resolver: ContentResolver, uri: Uri) {
        if (prepared == null || _state.value.preview != null) return
        work {
            val file = prepared ?: throw BackupFailure("INVALID")
            // A success is published only after output.close() and input.close() succeeded.
            BackupStreams.write(file.inputStream()) { resolver.openOutputStream(uri, "wt") ?: throw IOException() }
            _state.update { it.copy(result = "EXPORTED", location = uri.lastPathSegment.orEmpty().take(200), documentUri = uri.toString()) }
            discard()
        }
    }
    fun analyze(resolver: ContentResolver, uri: Uri) = work {
        discard(); _state.value = BackupUiState(busy = true)
        val parsed = (resolver.openInputStream(uri) ?: throw IOException()).use(BackupFormat::read)
        val plan = repository.preview(parsed.payload)
        archive = parsed // Immutable validated snapshot; never reread a mutable external document at confirmation.
        _state.value = BackupUiState(busy = true, counts = parsed.payload.counts, createdAt = parsed.createdAt,
            hash = parsed.payloadHash, payloadHash = true, preview = plan)
    }
    fun confirm() {
        val selected = archive ?: return
        if (_state.value.preview?.conflicts != 0) return
        work {
            val result = repository.restore(selected.payload)
            archive = null
            _state.update { it.copy(preview = null, result = "RESTORED", counts = result.counts, applied = result) }
        }
    }
    override fun onCleared() { prepared?.let(dispose); prepared = null; archive = null }
}
