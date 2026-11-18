package com.nikodindon.memopousse.integration

import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.audio.*
import com.nikodindon.memopousse.sync.*
import com.nikodindon.memopousse.ui.ServerViewModel
import java.io.File
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in existing owner test UUID only. Never starts microphone or deletes audio. */
class HumanVoiceE2eTest {
    @Test fun approvedExistingHumanClip() = runBlocking {
        val phase = InstrumentationRegistry.getArguments().getString("human_phase")
        assumeTrue("Requires explicitly approved French corpus", phase != null)
        val app = ApplicationProvider.getApplicationContext<MemoPousseApplication>()
        val fixture = JSONObject(File(app.filesDir, "human-fr2-fixture.json").readText())
        val id = fixture.getString("audio_id")
        val draft = app.audios.dao.find(id)!!
        assertEquals(fixture.getString("sha256"), VoiceRecorder.sha256(app.audios.file(draft)))
        val origin = fixture.getString("url")
        assertTrue(origin.startsWith("http://127.0.0.1:"))
        when (phase) {
            "setup" -> {
                assertTrue(app.captures.dao.config()?.url.isNullOrEmpty())
                assertEquals("LOCAL", draft.state)
                app.audios.selectLanguage(id, "fr")
                val model = ServerViewModel(app)
                model.apply(origin, fixture.getString("token"), true, false) { }
                withTimeout(10_000) { while (model.busy.value) delay(50) }
                assertEquals("SAVED", model.message.value)
                val config = AudioApi(true).configuration(Credentials(origin,fixture.getString("token")))
                assertEquals("self_hosted",config.kind)
                assertEquals(fixture.getString("model"),config.model)
                val saved=app.captures.dao.config()!!
                app.audios.authorize(id,config.copy(serverUrl=origin,serverEpoch=saved.epoch),false)
            }
            "status" -> {
                val result=JSONObject().put("state",draft.state).put("audio_id",id)
                    .put("raw",draft.receivedText).put("edited",draft.editedText)
                    .put("language",draft.language).put("capture_id",draft.captureId)
                fun count(sql: String, args: Array<Any> = emptyArray()): Long =
                    app.database.openHelper.readableDatabase.query(sql,args).use { cursor ->
                        check(cursor.moveToFirst()); cursor.getLong(0)
                    }
                result.put("captures_total",count("SELECT count(*) FROM captures WHERE deleted=0"))
                    .put("audio_drafts_total",count("SELECT count(*) FROM audio_drafts WHERE deleted=0"))
                    .put("capture_row_count",count("SELECT count(*) FROM captures WHERE id=?",arrayOf(draft.captureId)))
                    .put("audio_reference_count",count("SELECT count(*) FROM audio_drafts WHERE captureId=?",arrayOf(draft.captureId)))
                    .put("audio_sha256",draft.sha256)
                    .put("actual_audio_sha256",VoiceRecorder.sha256(app.audios.file(draft)))
                    .put("requested_language",draft.requestedLanguage)
                    .put("detected_language",draft.detectedLanguage)
                    .put("provider_fingerprint",draft.providerFingerprint)
                    .put("provider_model",draft.providerModel)
                    .put("provider_kind",draft.providerKind)
                    .put("provider_url",draft.providerUrl)
                    .put("server_url",draft.serverUrl)
                app.captures.dao.find(draft.captureId)?.let {
                    assertEquals("APPROVED",draft.state)
                    result.put("capture_exists",true).put("sync_state",it.syncState)
                        .put("capture_text",it.originalText).put("capture_language",it.language)
                        .put("remote_revision",it.remoteRevision)
                    assertEquals(draft.captureId,app.audios.approve(id,draft.editedText))
                    assertEquals(draft.receivedText,app.audios.dao.find(id)!!.receivedText)
                    assertEquals(it.originalText,app.captures.dao.find(draft.captureId)!!.originalText)
                    result.put("idempotent_approval",true)
                        .put("outbox_pending",app.captures.dao.operation(draft.captureId)!=null)
                }
                File(app.filesDir,"human-fr2-status.json").writeText(result.toString())
            }
            "forget" -> {
                assertEquals(origin,app.captures.dao.config()!!.url)
                val model=ServerViewModel(app);model.forget {}
                withTimeout(10_000) { while(model.busy.value) delay(50) }
                assertTrue(app.captures.dao.config()?.url.isNullOrEmpty())
            }
            else -> fail("Unknown human phase")
        }
    }
}
