package com.nikodindon.memopousse.sync

import androidx.room.withTransaction
import com.nikodindon.memopousse.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class SyncEngine(
    private val repository: CaptureRepository,
    private val api: SyncApi,
    private val credentials: (SyncConfig) -> Credentials,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private val dao = repository.dao
    private val blocked = setOf("AUTH_REQUIRED", "CONFLICT", "ERROR")

    // True requests deferred retry. A process interruption leaves operations in Room.
    suspend fun run(): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val config = dao.config()?.takeIf { it.enabled } ?: return@withContext false
            val operations = dao.operations().filter { it.serverUrl == config.url }
            val due = operations.filter { op ->
                op.nextAttemptAt <= clock() && dao.find(op.captureId)?.syncState !in blocked
            }.take(100)
            if (due.isEmpty()) return@withContext hasPending(config)
            val auth = try { credentials(config) } catch (_: Exception) {
                due.forEach { fail(it, SyncFailure.KEY, config) }
                return@withContext false
            }
            val readiness = api.ready(auth)
            if (readiness != null) {
                due.forEach { fail(it, readiness, config) }
                return@withContext hasPending(config)
            }
            for (operation in due) {
                val currentConfig = dao.config()
                if (currentConfig?.enabled != true || currentConfig.epoch != config.epoch) break
                val capture = repository.database.withTransaction {
                    val current = dao.operation(operation.captureId)
                    if (current?.operationId != operation.operationId) return@withTransaction null
                    val note = dao.find(operation.captureId) ?: return@withTransaction null
                    // Reserve a retry before transmission: cancellation/crash cannot lose work.
                    dao.enqueue(current.copy(attempts = current.attempts + 1,
                        nextAttemptAt = clock() + SyncPolicy.backoff(current.attempts)))
                    dao.update(note.copy(syncState = "RETRY_WAIT"))
                    note
                } ?: continue
                val failure = api.send(auth, capture, operation.kind)
                if (failure != null) {
                    fail(operation, failure, config)
                    if (failure == SyncFailure.AUTH) break
                } else repository.database.withTransaction {
                    if (dao.operation(operation.captureId)?.operationId != operation.operationId) return@withTransaction
                    val current = dao.find(operation.captureId) ?: return@withTransaction
                    if (operation.kind == "DELETE") dao.delete(current.id) else {
                        dao.update(current.copy(syncState = "SYNCED", remoteRevision = 1))
                        dao.acknowledge(current.id)
                    }
                    val latest = dao.config()
                    if (latest?.epoch == config.epoch) dao.configure(latest.copy(lastSuccess = clock()))
                }
            }
            // Clear the summary error only when every operation for this origin is confirmed.
            if (dao.operations().none { it.serverUrl == config.url }) {
                repository.database.withTransaction {
                    val latest = dao.config()
                    if (latest?.epoch == config.epoch) dao.configure(latest.copy(lastError = ""))
                }
            }
            hasPending(config)
        }
    }

    private suspend fun hasPending(config: SyncConfig): Boolean {
        val active = dao.config()
        if (active?.epoch != config.epoch || !active.enabled) return false
        return dao.operations().any {
            it.serverUrl == config.url && dao.find(it.captureId)?.syncState !in blocked
        }
    }

    private suspend fun fail(op: OutboxOperation, error: SyncFailure, config: SyncConfig) {
        repository.database.withTransaction {
            val current = dao.operation(op.captureId) ?: return@withTransaction
            if (current.operationId != op.operationId) return@withTransaction
            val latest = dao.config()
            // A late failure with old credentials must not block a repaired config.
            if (latest?.epoch != config.epoch || !latest.enabled) return@withTransaction
            val capture = dao.find(op.captureId) ?: return@withTransaction
            dao.enqueue(current.copy(attempts = maxOf(current.attempts, op.attempts + 1),
                lastError = error.name, nextAttemptAt = clock() + SyncPolicy.backoff(op.attempts)))
            dao.update(capture.copy(syncState = error.state))
            dao.configure(latest.copy(lastError = error.name))
        }
    }
}
