package com.nikodindon.memopousse.audio

import androidx.room.withTransaction
import com.nikodindon.memopousse.data.CaptureRepository
import com.nikodindon.memopousse.domain.CaptureRules
import java.io.File
import java.util.UUID

class AudioRepository(val captures: CaptureRepository, val root: File, private val schedule: () -> Unit = {}) {
    val database = captures.database
    val dao = database.audios()
    val all = dao.observeAll()
    fun file(draft: AudioDraft): File {
        require(draft.fileName.matches(Regex("[a-f0-9-]+(?:\\.pending)?\\.(?:m4a|wav)")))
        return File(root, draft.fileName)
    }
    fun wake() { runCatching(schedule) }
    suspend fun create(language: String): AudioDraft {
        root.mkdirs()
        val id = UUID.randomUUID().toString()
        val draft = AudioDraft(id, "$id.pending.m4a", System.currentTimeMillis(), language, UUID.randomUUID().toString())
        dao.insert(draft)
        return draft
    }
    suspend fun edit(id: String, text: String) {
        require(text.length <= CaptureRules.MAX_LENGTH)
        database.withTransaction {
            val draft = dao.find(id) ?: return@withTransaction
            if (draft.state == "TRANSCRIBED" && !draft.deleted)
                dao.update(draft.copy(editedText = text, editRevision = draft.editRevision + 1))
        }
    }
    suspend fun selectLanguage(id: String, value: String) {
        require(value in listOf("", "fr", "ja"))
        database.withTransaction {
            val draft = dao.find(id) ?: error("MISSING")
            require(!draft.deleted)
            when {
                draft.state == "LOCAL" && draft.serverUrl.isEmpty() ->
                    dao.update(draft.copy(requestedLanguage = value))
                draft.state == "TRANSCRIBED" && value.isNotEmpty() ->
                    dao.update(draft.copy(language = value, languageCorrected = true))
                else -> error("LANGUAGE_LOCKED")
            }
        }
    }
    suspend fun authorize(id: String, config: SttConfiguration, cloud: Boolean) {
        require(config.available && (config.kind != "cloud" || cloud))
        database.withTransaction {
            val server = captures.dao.config() ?: error("SERVER")
            require(server.enabled && server.url.isNotEmpty() && config.serverUrl == server.url && config.serverEpoch == server.epoch)
            val draft = dao.find(id) ?: error("MISSING")
            require(!draft.deleted && draft.state in listOf("LOCAL", "ERROR", "AUTH_REQUIRED", "ACTION_REQUIRED", "RETRY_WAIT"))
            require(draft.sha256.isNotEmpty() && (draft.serverUrl.isEmpty() || draft.serverUrl == server.url))
            // Successful transcripts are never regenerated or replaced by a new destination.
            dao.update(draft.copy(serverUrl = server.url, providerFingerprint = config.fingerprint,
                consentHistory = (draft.consentHistory.split(',') + draft.providerFingerprint + config.fingerprint)
                    .filter { it.isNotEmpty() }.distinct().joinToString(","),
                providerKind = config.kind, providerModel = config.model, providerUrl = config.providerUrl,
                cloudConsent = cloud, retryRequested = draft.remoteState == "ACTION_REQUIRED" || (draft.providerFingerprint.isNotEmpty() && draft.providerFingerprint != config.fingerprint), state = "QUEUED", nextAttemptAt = 0, errorCode = ""))
        }
        wake()
    }
    suspend fun approve(id: String, text: String): String = database.withTransaction {
        val draft = dao.find(id) ?: error("MISSING")
        require(!draft.deleted)
        if (draft.state == "APPROVED") return@withTransaction draft.captureId
        require(draft.state == "TRANSCRIBED" && CaptureRules.isValid(text))
        captures.saveWithId(draft.captureId, text, draft.language)
        dao.update(draft.copy(state = "APPROVED", editedText = text, editRevision = draft.editRevision + 1))
        draft.captureId
    }
    suspend fun delete(id: String) {
        database.withTransaction {
            val draft = dao.find(id) ?: return@withTransaction
            dao.update(draft.copy(deleted = true, state = "DELETE_PENDING", nextAttemptAt = 0))
        }
        val draft = dao.find(id) ?: return
        val file = file(draft)
        val removed = !file.exists() || file.delete()
        if (draft.serverUrl.isEmpty() && removed) dao.remove(id)
        wake()
    }
    suspend fun applyReply(id: String, reply: SttReply) {
        database.withTransaction {
            val draft = dao.find(id) ?: return@withTransaction
            if (draft.deleted || draft.state == "APPROVED") return@withTransaction
            require(reply.id == draft.id && reply.sha256 == draft.sha256 &&
                (reply.fingerprint == draft.providerFingerprint || reply.fingerprint in draft.consentHistory.split(',')))
            val text = reply.text
            val local = when (reply.state) {
                "READY" -> "TRANSCRIBED"
                "NO_SPEECH" -> "ACTION_REQUIRED"
                "ACTION_REQUIRED" -> "ACTION_REQUIRED"
                else -> "REMOTE_WAIT"
            }
            dao.update(draft.copy(state = local, remoteState = reply.state,
                language = if (!draft.languageCorrected && reply.state == "READY" && reply.detectedLanguage.matches(Regex("[a-z]{2,3}"))) reply.detectedLanguage else draft.language,
                detectedLanguage = if (draft.detectedLanguage.isEmpty()) reply.detectedLanguage else draft.detectedLanguage,
                retryRequested = if (reply.state == "READY") false else draft.retryRequested,
                providerFingerprint = if (reply.state == "READY") reply.fingerprint else draft.providerFingerprint,
                providerModel = if (reply.state == "READY") reply.model else draft.providerModel,
                providerKind = if (reply.state == "READY") reply.kind else draft.providerKind,
                providerUrl = if (reply.state == "READY") reply.providerUrl else draft.providerUrl,
                receivedText = if (draft.receivedText.isEmpty()) text else draft.receivedText,
                editedText = if (draft.editRevision == 0) text else draft.editedText,
                errorCode = if (reply.state == "NO_SPEECH") "NO_SPEECH" else reply.error,
                nextAttemptAt = System.currentTimeMillis() + 30_000))
        }
    }
}
