package com.nikodindon.memopousse.reminders

import android.util.AtomicFile
import com.nikodindon.memopousse.domain.reminders.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

sealed interface ReminderStorageState {
    data object Loading : ReminderStorageState
    data class Ready(val preferences: ReminderPreferences) : ReminderStorageState
    data object Error : ReminderStorageState
}

/** One application-scoped instance. IO + mutex are required: AtomicFile itself is not a lock.
 * Stored under noBackupFilesDir, independently of Room and every export. */
class ReminderStore(private val destination: () -> File) {
    constructor(file: File) : this({ file })
    // Resolve the app directory inside the IO operation, not during Compose construction.
    private val file by lazy { AtomicFile(destination()) }
    private val mutex = Mutex()
    private val revocation = java.util.concurrent.atomic.AtomicLong(0)
    private val persistedRevocation = java.util.concurrent.atomic.AtomicLong(0)
    val revocationVersion: Long get() = revocation.get()
    val isRevocationPending: Boolean get() = persistedRevocation.get() != revocation.get()
    /** Each request owns a ticket: an earlier write cannot acknowledge a later revocation. */
    fun requestRevocation(): Long = revocation.incrementAndGet()
    private val mutable = MutableStateFlow<ReminderStorageState>(ReminderStorageState.Loading)
    val state = mutable.asStateFlow()
    private fun bounded(input: java.io.InputStream): ByteArray = java.io.ByteArrayOutputStream().also { out ->
        repeat(ReminderCodec.MAX_BYTES + 1) { val value = input.read(); if (value != -1) out.write(value) }
    }.toByteArray()
    suspend fun load() = withContext(Dispatchers.IO) { mutex.withLock {
        mutable.value = ReminderStorageState.Loading
        try {
            val p = try { file.openRead().use { input ->
                val bytes = bounded(input)
                ReminderCodec.decode(bytes)
            } } catch (e: java.io.FileNotFoundException) {
                if (file.baseFile.exists()) throw e
                ReminderPreferences()
            }
            mutable.value = ReminderStorageState.Ready(p)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { mutable.value = ReminderStorageState.Error }
    } }
    /** No caller can save an arbitrary stale snapshot. Transform the latest committed preferences. */
    suspend fun update(revocationTicket: Long? = null, change: (ReminderPreferences) -> ReminderPreferences): Boolean = withContext(Dispatchers.IO) { mutex.withLock {
        val old = (mutable.value as? ReminderStorageState.Ready)?.preferences ?: return@withLock false
        val next = change(old)
        mutable.value = ReminderStorageState.Loading // fail closed, including revocation in progress
        var stream: java.io.FileOutputStream? = null
        try {
            stream = file.startWrite()
            stream.write(ReminderCodec.encode(next)); stream.flush(); stream.fd.sync()
            file.finishWrite(stream)
            check(file.openRead().use { bounded(it).contentEquals(ReminderCodec.encode(next)) })
            if (!next.enabled && revocationTicket != null) persistedRevocation.accumulateAndGet(revocationTicket, ::maxOf)
            mutable.value = ReminderStorageState.Ready(next)
            true
        } catch (e: Exception) {
            file.failWrite(stream)
            mutable.value = ReminderStorageState.Error
            if (e is CancellationException) throw e
            false
        }
    } }
    /** Corrupt/future files can only be replaced with an explicitly DISABLED configuration. */
    suspend fun resetDisabled(): Boolean {
        val ticket = requestRevocation()
        return withContext(Dispatchers.IO) { mutex.withLock {
        mutable.value = ReminderStorageState.Loading
        var stream: java.io.FileOutputStream? = null
        try {
            stream = file.startWrite(); stream.write(ReminderCodec.encode(ReminderPreferences())); stream.flush(); stream.fd.sync()
            file.finishWrite(stream)
            check(file.openRead().use { bounded(it).contentEquals(ReminderCodec.encode(ReminderPreferences())) })
            persistedRevocation.accumulateAndGet(ticket, ::maxOf)
            mutable.value = ReminderStorageState.Ready(ReminderPreferences()); true
        } catch (e: Exception) {
            file.failWrite(stream); mutable.value = ReminderStorageState.Error
            if (e is CancellationException) throw e
            false
        }
    } }
    }
}
