package com.nikodindon.memopousse.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class VoiceRecorder(private val context: Context, private val repository: AudioRepository, private val scope: CoroutineScope) {
    private val mutex = Mutex()
    val foreground = AtomicBoolean(false)
    private var recorder: MediaRecorder? = null
    private var current: AudioDraft? = null
    private var player: MediaPlayer? = null
    private val _active = MutableStateFlow<String?>(null)
    val active = _active.asStateFlow()
    private val _started = MutableStateFlow(0L)
    val started = _started.asStateFlow()
    private val _playing = MutableStateFlow(false)
    val playing = _playing.asStateFlow()
    val error = MutableStateFlow("")

    suspend fun recover() = mutex.withLock {
        if (recorder != null) return@withLock
        for (draft in repository.dao.all().filter { it.state == "RECORDING" }) {
            val final = File(repository.root, "${draft.id}.m4a")
            val candidate = if (final.exists()) final else repository.file(draft)
            finalize(draft, candidate)
        }
    }
    fun start(language: String, onCreated: (String) -> Unit) { scope.launch { mutex.withLock {
        if (recorder != null || !foreground.get()) return@withLock
        error.value = ""
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            error.value = "PERMISSION"; return@withLock
        }
        val draft = try { repository.create(language) } catch (_: Exception) {
            error.value = "RECORDING"; return@withLock
        }
        current = draft
        @Suppress("DEPRECATION")
        val instance = try { if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder() }
        catch (_: Exception) {
            current = null; error.value = "RECORDING"
            repository.dao.update(draft.copy(state = "INTERRUPTED", errorCode = "RECORDING"))
            return@withLock
        }
        try {
            instance.setAudioSource(MediaRecorder.AudioSource.MIC)
            instance.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            instance.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            instance.setAudioChannels(1); instance.setAudioSamplingRate(44100); instance.setAudioEncodingBitRate(96000)
            instance.setOutputFile(repository.file(draft).absolutePath)
            instance.setMaxDuration(119_500); instance.setMaxFileSize(8L*1024*1024)
            instance.setOnInfoListener { _, what, _ ->
                if (what in listOf(MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED, MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED)) stop()
            }
            instance.prepare(); check(foreground.get()); instance.start()
            recorder = instance; _active.value = draft.id; _started.value = SystemClock.elapsedRealtime()
            withContext(Dispatchers.Main) { onCreated(draft.id) }
        } catch (_: Exception) {
            instance.release(); current = null
            repository.dao.update(draft.copy(state = "INTERRUPTED", errorCode = "RECORDING"))
            error.value = "RECORDING"
        }
    } } }
    fun stop() { scope.launch { mutex.withLock {
        val instance = recorder ?: return@withLock
        recorder = null
        val draft = current; current = null
        try { instance.stop() } catch (_: RuntimeException) { error.value = "RECORDING" }
        finally { instance.release(); _active.value = null }
        if (draft != null) finalize(draft, repository.file(draft))
    } } }
    fun cancel() { scope.launch { mutex.withLock {
        val instance = recorder ?: return@withLock
        val draft = current
        recorder = null; current = null
        try { instance.stop() } catch (_: RuntimeException) { /* Explicitly discarded. */ }
        finally { instance.release(); _active.value = null }
        if (draft != null) {
            try { repository.delete(draft.id) } catch (_: Exception) { error.value = "RECORDING" }
        }
    } } }
    private suspend fun finalize(draft: AudioDraft, file: File) {
        try {
            val meta = MediaMetadataRetriever()
            val duration = try { meta.setDataSource(file.absolutePath); meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L }
                finally { meta.release() }
            require(duration in 50..120_000 && file.length() in 12..8L*1024*1024)
            val final = File(repository.root, "${draft.id}.m4a")
            require(file == final || file.renameTo(final))
            repository.dao.update(draft.copy(fileName = final.name, durationMs = duration, size = final.length(),
                sha256 = sha256(final), state = "LOCAL", errorCode = ""))
        } catch (_: Exception) {
            repository.dao.update(draft.copy(state = "INTERRUPTED", errorCode = "INCOMPLETE"))
        }
    }
    fun play(draft: AudioDraft) { scope.launch { mutex.withLock {
        stopPlayer()
        try {
            val media = MediaPlayer()
            player = media
            media.setDataSource(repository.file(draft).absolutePath)
            media.setOnCompletionListener { stopPlayback() }
            media.prepare(); media.start(); _playing.value = true
        } catch (_: Exception) { stopPlayer(); error.value = "PLAYBACK" }
    } } }
    private fun stopPlayer() { player?.release(); player = null; _playing.value = false }
    fun stopPlayback() { scope.launch { mutex.withLock { stopPlayer() } } }
    companion object {
        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(65536)
                while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
