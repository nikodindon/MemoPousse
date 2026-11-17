package com.nikodindon.memopousse.data

import androidx.room.withTransaction
import com.nikodindon.memopousse.domain.CaptureRules
import java.util.UUID
import kotlinx.coroutines.flow.Flow

interface Captures {
    val all: Flow<List<RawCapture>>
    suspend fun save(text: String, language: String): String
    suspend fun delete(id: String)
}

class CaptureRepository(val database: CaptureDatabase, private val schedule: () -> Unit = {}) : Captures {
    val dao = database.captures()
    override val all = dao.observeAll()
    val config = dao.observeConfig()
    val outbox = dao.observeOutbox()

    private fun wake() {
        // A scheduler failure must never turn a committed save into an apparent failure.
        // The durable outbox is also recovered at foreground entry and periodically.
        runCatching { schedule() }
    }

    override suspend fun save(text: String, language: String): String {
        return saveWithId(UUID.randomUUID().toString(), text, language)
    }

    suspend fun saveWithId(id: String, text: String, language: String): String {
        require(CaptureRules.isValid(text))
        UUID.fromString(id)
        database.withTransaction {
            val existing = dao.find(id)
            if (existing != null) {
                require(!existing.deleted && existing.originalText == text && existing.language == language)
                return@withTransaction
            }
            val config = dao.config()
            val destination = config?.takeIf { it.enabled }?.url.orEmpty()
            val capture = RawCapture(id, text, System.currentTimeMillis(), language,
                syncState = if (destination.isEmpty()) "LOCAL_ONLY" else "PENDING", serverUrl = destination)
            dao.insert(capture)
            if (destination.isNotEmpty()) dao.enqueue(operation(capture, "CREATE"))
        }
        wake()
        return id
    }

    override suspend fun delete(id: String) {
        database.withTransaction {
            val capture = dao.find(id) ?: return@withTransaction
            if (capture.serverUrl.isEmpty()) dao.delete(id) else {
                dao.update(capture.copy(deleted = true, syncState = "PENDING"))
                // Replace the operation identity: stale CREATE confirmations cannot clear DELETE.
                dao.enqueue(operation(capture, "DELETE"))
            }
        }
        wake()
    }

    suspend fun configure(config: SyncConfig, includeExisting: Boolean) {
        require(!config.enabled || (config.url.isNotEmpty() && config.encryptedToken.isNotEmpty()))
        database.withTransaction {
            val old = dao.config()
            dao.configure(config.copy(epoch = UUID.randomUUID().toString(),
                lastSuccess = if (old?.url == config.url) old.lastSuccess else 0, lastError = ""))
            for (op in dao.operations().filter { it.serverUrl == config.url }) {
                val capture = dao.find(op.captureId) ?: continue
                if (capture.syncState != "CONFLICT") {
                    dao.update(capture.copy(syncState = "PENDING"))
                    dao.enqueue(op.copy(nextAttemptAt = 0, lastError = "", attempts = 0))
                }
            }
            if (includeExisting && config.enabled) {
                for (capture in dao.localOnly()) {
                    val enrolled = capture.copy(serverUrl = config.url, syncState = "PENDING")
                    dao.update(enrolled)
                    dao.enqueue(operation(enrolled, "CREATE"))
                }
            }
        }
        wake()
    }

    suspend fun retryNow() {
        database.withTransaction {
            val config = dao.config() ?: return@withTransaction
            for (op in dao.operations().filter { it.serverUrl == config.url }) {
                val capture = dao.find(op.captureId) ?: continue
                // Explicit user retry may recheck a conflict, but never changes its
                // UUID, original source or expected revision and cannot overwrite it.
                dao.update(capture.copy(syncState = "PENDING"))
                dao.enqueue(op.copy(operationId = UUID.randomUUID().toString(), nextAttemptAt = 0, lastError = ""))
            }
        }
        wake()
    }

    private fun operation(capture: RawCapture, kind: String) = OutboxOperation(
        capture.id, UUID.randomUUID().toString(), kind, capture.serverUrl, System.currentTimeMillis(),
    )
}
