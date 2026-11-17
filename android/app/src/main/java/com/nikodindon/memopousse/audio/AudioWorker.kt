package com.nikodindon.memopousse.audio

import android.content.Context
import androidx.room.withTransaction
import androidx.work.*
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.sync.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class AudioWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        lock.withLock {
            val app = applicationContext as MemoPousseApplication
            val repository = app.audios
            val api = AudioApi(com.nikodindon.memopousse.BuildConfig.DEBUG)
            var pending = false
            try {
                for (snapshot in repository.dao.all()) {
                    var d = repository.dao.find(snapshot.id) ?: continue
                    if (d.deleted && d.serverUrl.isEmpty()) {
                        val localFile = repository.file(d)
                        if (!localFile.exists() || localFile.delete()) repository.dao.remove(d.id)
                        else pending = true
                        continue
                    }
                    if (d.serverUrl.isEmpty() || d.state in listOf("LOCAL", "RECORDING", "INTERRUPTED", "APPROVED", "TRANSCRIBED", "ACTION_REQUIRED", "AUTH_REQUIRED", "ERROR")) continue
                    val config = app.captures.dao.config() ?: continue
                    if (!config.enabled || config.url != d.serverUrl) continue
                    if (d.nextAttemptAt > System.currentTimeMillis()) { pending = true; continue }
                    try {
                        val token = try { app.tokenCipher.decrypt(config.encryptedToken, config.url) }
                            catch (_: Exception) { throw ServerRequestFailure(SyncFailure.AUTH) }
                        val credentials = Credentials(config.url, token)
                        if (d.deleted) {
                            api.delete(credentials, d.id)
                            val localFile = repository.file(d)
                            check(!localFile.exists() || localFile.delete())
                            repository.dao.remove(d.id)
                            continue
                        }
                        val remote = try { api.status(credentials, d.id) }
                            catch (failure: AudioHttpFailure) { if (failure.code == 404) null else throw failure }
                        if (remote != null && remote.sha256 != d.sha256) throw AudioHttpFailure(409)
                        val reply = if (remote == null) {
                            val refreshed = repository.database.withTransaction {
                                val row = repository.dao.find(d.id) ?: return@withTransaction null
                                val currentConfig = app.captures.dao.config()
                                if (row.deleted || row.state in listOf("APPROVED", "TRANSCRIBED") ||
                                    currentConfig?.epoch != config.epoch || !currentConfig.enabled ||
                                    row.providerFingerprint != d.providerFingerprint) return@withTransaction null
                                val next = row.copy(state = "UPLOADING", attempts = row.attempts + 1)
                                repository.dao.update(next)
                                next
                            }
                            if (refreshed == null) { pending = true; continue }
                            d = refreshed
                            val file = repository.file(d)
                            if (!file.exists() || file.length() != d.size || VoiceRecorder.sha256(file) != d.sha256)
                                throw AudioHttpFailure(422)
                            api.upload(credentials, d, file)
                        } else if (remote.state in listOf("READY", "NO_SPEECH")) remote
                        else if (remote.state == "ACTION_REQUIRED" && d.retryRequested) {
                            if (remote.attempts >= 4) throw AudioHttpFailure(422)
                            try {
                                val retried = api.retry(credentials, d)
                                repository.database.withTransaction {
                                    repository.dao.find(d.id)?.takeIf {
                                        !it.deleted && it.state != "APPROVED" && it.providerFingerprint == d.providerFingerprint
                                    }?.let { repository.dao.update(it.copy(retryRequested = false)) }
                                }
                                retried
                            } catch (failure: AudioHttpFailure) {
                                if (failure.code == 409) { pending = true; continue } else throw failure
                            }
                        } else remote
                        val current = app.captures.dao.config()
                        if (current?.epoch != config.epoch || current.url != config.url || !current.enabled) { pending = true; continue }
                        repository.applyReply(d.id, reply)
                        if (reply.state !in listOf("READY", "NO_SPEECH", "ACTION_REQUIRED")) pending = true
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (e: Exception) {
                        val terminal = (e is AudioHttpFailure && e.code in listOf(401, 403, 409, 410, 413, 422, 502)) ||
                            (e is ServerRequestFailure && e.failure in listOf(SyncFailure.URL, SyncFailure.TLS, SyncFailure.AUTH, SyncFailure.INCOMPATIBLE)) ||
                            e is IllegalArgumentException || e is org.json.JSONException
                        repository.database.withTransaction {
                            val row = repository.dao.find(d.id) ?: return@withTransaction
                            if (row.deleted) repository.dao.update(row.copy(nextAttemptAt = System.currentTimeMillis() + 30_000))
                            else if (row.state != "APPROVED" && row.state != "TRANSCRIBED") repository.dao.update(row.copy(
                                state = if (terminal) "ACTION_REQUIRED" else "RETRY_WAIT",
                                errorCode = if (terminal) "AUDIO_REJECTED" else "UNAVAILABLE",
                                nextAttemptAt = System.currentTimeMillis() + minOf(3_600_000L, 30_000L * (1L shl minOf(row.attempts, 7)))))
                        }
                        pending = !terminal || pending
                    }
                }
                if (pending) Result.retry() else Result.success()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { Result.retry() }
        }
    }
    companion object { private val lock = Mutex() }
}

object AudioScheduler {
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    fun enqueue(context: Context, manual: Boolean = false) {
        WorkManager.getInstance(context).enqueueUniqueWork("memopousse-audio", if (manual) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<AudioWorker>().setConstraints(network)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
    }
    fun recover(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("memopousse-audio-catchup", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AudioWorker>(15, TimeUnit.MINUTES).setConstraints(network).build())
        WorkManager.getInstance(context).enqueueUniqueWork("memopousse-audio", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<AudioWorker>().setConstraints(network).build())
    }
}
