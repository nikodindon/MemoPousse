package com.nikodindon.memopousse.data

import com.nikodindon.memopousse.domain.CaptureRules
import java.util.UUID
import kotlinx.coroutines.flow.Flow

interface Captures {
    val all: Flow<List<RawCapture>>
    suspend fun save(text: String, language: String): String
    suspend fun delete(id: String)
}

class CaptureRepository(private val dao: CaptureDao) : Captures {
    override val all = dao.observeAll()

    override suspend fun save(text: String, language: String): String {
        require(CaptureRules.isValid(text))
        val capture = RawCapture(UUID.randomUUID().toString(), text, System.currentTimeMillis(), language)
        dao.insert(capture)
        return capture.id
    }

    override suspend fun delete(id: String) = dao.delete(id)
}
