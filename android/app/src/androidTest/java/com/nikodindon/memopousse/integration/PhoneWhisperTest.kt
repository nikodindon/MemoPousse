package com.nikodindon.memopousse.integration

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.MediaPlayer
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.MainActivity
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.audio.*
import com.nikodindon.memopousse.ui.ServerViewModel
import com.nikodindon.memopousse.sync.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in real speaker/microphone + real isolated Whisper; never run by ordinary CI. */
@RunWith(AndroidJUnit4::class)
class PhoneWhisperTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation get() = instrumentation.uiAutomation
    private fun nodes(n: AccessibilityNodeInfo): List<AccessibilityNodeInfo> = listOf(n) +
        (0 until n.childCount).flatMap { n.getChild(it)?.let(::nodes).orEmpty() }
    private fun visible(): List<AccessibilityNodeInfo> {
        if (android.os.Build.VERSION.SDK_INT >= 33) automation.clearCache()
        return automation.rootInActiveWindow?.let(::nodes).orEmpty()
    }
    private fun find(text: String) = visible().firstOrNull { it.isVisibleToUser && (it.text?.toString()?.contains(text) == true || it.contentDescription?.toString()?.contains(text) == true) }
    private suspend fun await(block: suspend () -> Boolean) = withTimeout(240_000) {
        while (!block()) delay(100)
    }
    private fun click(node: AccessibilityNodeInfo) {
        var target: AccessibilityNodeInfo? = node
        while (target != null && !target.isClickable) target = target.parent
        assertTrue(target?.isEnabled == true && target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }
    private suspend fun seek(text: String): AccessibilityNodeInfo {
        repeat(8) {
            find(text)?.let { return it }
            check(automation.rootInActiveWindow?.packageName == instrumentation.targetContext.packageName) { "Test UI not foreground; no outside-app action" }
            visible().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            delay(250)
        }
        return checkNotNull(find(text)) { "Missing test UI command" }
    }
    private suspend fun openAudio() {
        val service=automation.serviceInfo
        service.flags=service.flags or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        automation.serviceInfo=service
        val start=instrumentation.targetContext.getString(R.string.audio_start)
        if (find(start)==null) {
            val title=instrumentation.targetContext.getString(R.string.audio_title)
            withTimeout(15_000) { while (find(title)==null) delay(100) }
            click(checkNotNull(find(title)))
        }
        withTimeout(15_000) { while (find(start)==null) delay(100) }
    }
    @Test fun realLocalWhisperScenario() = runBlocking {
        val phase = InstrumentationRegistry.getArguments().getString("whisper_phase")
        assumeTrue("Requires isolated real-model harness", phase != null)
        val app = ApplicationProvider.getApplicationContext<MemoPousseApplication>()
        val fixtureFile = File(app.filesDir, "whisper-test-fixture.json")
        val stateFile = File(app.filesDir, "whisper-test-state.json")
        val fixture = JSONObject(fixtureFile.readText())
        val origin = SyncPolicy.normalizeUrl(fixture.getString("url"), true)
        assertTrue(origin.startsWith("http://127.0.0.1:"))
        val auth = Credentials(origin, fixture.getString("token"))
        val marker = fixture.getString("marker")
        val state = if (stateFile.exists()) JSONObject(stateFile.readText()) else JSONObject()
        val repo = app.audios
        val captures = app.captures
        fun store() { state.put("last_pid", android.os.Process.myPid()); stateFile.writeText(state.toString()) }
        when (phase) {
            "setup" -> {
                assertTrue("Never replace a personal server", captures.dao.config()?.url.isNullOrEmpty())
                state.put("baseline", JSONArray(captures.dao.observeAll().first().map { it.id }))
                state.put("baseline_audio", JSONArray(repo.dao.all().map { it.id })); store()
                val settings = ServerViewModel(app)
                settings.apply(origin, auth.token, true, false) { }
                await { !settings.busy.value }; assertEquals("SAVED", settings.message.value)
                val config = AudioApi(true).configuration(auth)
                assertTrue(config.available && config.kind == "self_hosted")
                state.put("fingerprint", config.fingerprint).put("model", config.model).put("provider", config.providerUrl); store()
            }
            "import" -> {
                val source=File(app.filesDir,"whisper-test-speech.wav")
                assertEquals(fixture.getString("source_sha256"),VoiceRecorder.sha256(source))
                val draft=repo.create("fr")
                state.put("audio",draft.id).put("source_mode","imported-local-TTS");store()
                val file=File(repo.root,"${draft.id}.wav");source.copyTo(file)
                val metadata=android.media.MediaMetadataRetriever()
                val duration=try { metadata.setDataSource(file.absolutePath);metadata.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() } finally { metadata.release() }
                repo.dao.update(draft.copy(fileName=file.name,mime="audio/wav",state="LOCAL",durationMs=duration,size=file.length(),sha256=VoiceRecorder.sha256(file)))
                state.put("duration_ms",duration).put("audio_sha256",VoiceRecorder.sha256(file));store()
            }
            "record" -> {
                val source = File(app.filesDir, "whisper-test-speech.wav")
                assertEquals(fixture.getString("source_sha256"), VoiceRecorder.sha256(source))
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    scenario.onActivity { activity -> activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                    openAudio()
                    val manager = app.getSystemService(android.media.AudioManager::class.java)
                    assertTrue("Media playback volume is zero; no microphone started", manager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) > 0)
                    click(checkNotNull(find("Démarrer l'enregistrement")))
                    val deadline = SystemClock.uptimeMillis() + 15_000
                    while (app.voiceRecorder.active.value == null && SystemClock.uptimeMillis() < deadline) {
                        find("Uniquement cette fois-ci")?.let(::click)
                        delay(100)
                    }
                    val id = checkNotNull(app.voiceRecorder.active.value) { "Microphone not started" }
                    state.put("audio", id); store()
                    val player = MediaPlayer()
                    try {
                        player.setDataSource(source.absolutePath); player.prepare()
                        delay(300); player.start()
                        delay(player.duration.toLong() + 500)
                    } finally { player.release() }
                    if (automation.rootInActiveWindow?.packageName == app.packageName) automation.takeScreenshot()?.let { bitmap ->
                        File(app.filesDir,"whisper-test-recording.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
                    }
                    click(seek("Arrêter et conserver"))
                    await { repo.dao.find(id)?.state == "LOCAL" }
                    val audio = repo.dao.find(id)!!
                    assertTrue(audio.durationMs > 1000 && audio.size > 1000)
                    assertEquals("", audio.serverUrl)
                    assertEquals(audio.sha256, VoiceRecorder.sha256(repo.file(audio)))
                    state.put("audio_sha256", audio.sha256).put("duration_ms", audio.durationMs); store()
                }
            }
            "offline" -> {
                val server = captures.dao.config()!!
                repo.authorize(state.getString("audio"), SttConfiguration(true,"self_hosted",state.getString("model"),state.getString("provider"),state.getString("fingerprint"),server.url,server.epoch),false)
                await { repo.dao.find(state.getString("audio"))?.state == "RETRY_WAIT" }
                assertEquals(state.getString("audio_sha256"), VoiceRecorder.sha256(repo.file(repo.dao.find(state.getString("audio"))!!)))
            }
            "restart" -> {
                val audio = repo.dao.find(state.getString("audio"))!!
                assertEquals("RETRY_WAIT", audio.state)
                assertEquals(state.getString("audio_sha256"), audio.sha256)
                assertTrue(repo.file(audio).exists())
            }
            "finish" -> {
                val id = state.getString("audio")
                await { repo.dao.find(id)?.state in listOf("TRANSCRIBED","ACTION_REQUIRED") }
                val draft = repo.dao.find(id)!!
                assertEquals("TRANSCRIBED", draft.state)
                assertTrue(draft.receivedText.isNotBlank())
                val remote = AudioApi(true).status(auth,id)
                assertEquals(state.getString("model"),remote.model)
                state.put("recognized",draft.receivedText).put("detected_language",remote.detectedLanguage); store()
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    openAudio()
                    val corrected = "$marker-corrected. " + fixture.getString("reference")
                    var field: AccessibilityNodeInfo? = null
                    repeat(8) {
                        field = visible().firstOrNull { it.className == "android.widget.EditText" }
                        if (field == null) visible().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                        delay(250)
                    }
                    assertNotNull("Real transcript must be visible",field)
                    assertTrue(field!!.text.toString().contains(draft.editedText.take(10)))
                    val arguments = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,corrected) }
                    assertTrue(field!!.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,arguments))
                    await { repo.dao.find(id)?.editedText == corrected }
                    click(seek("Approuver et créer la découverte"))
                    await { repo.dao.find(id)?.state == "APPROVED" }
                    assertEquals(draft.captureId, repo.approve(id,corrected))
                    await { captures.dao.find(draft.captureId)?.syncState == "SYNCED" }
                    assertEquals(corrected,captures.dao.find(draft.captureId)!!.originalText)
                    assertEquals(draft.receivedText,repo.dao.find(id)!!.receivedText)
                    assertEquals(draft.sha256, VoiceRecorder.sha256(repo.file(repo.dao.find(id)!!)))
                    assertEquals(1,captures.dao.observeAll().first().count { it.originalText.startsWith(marker) })
                    state.put("capture",draft.captureId); store()
                }
            }
            "cleanup" -> {
                if (state.has("audio")) {
                    repo.dao.find(state.getString("audio"))?.let { audio ->
                        captures.dao.find(audio.captureId)?.let { capture ->
                            assertTrue(capture.originalText.startsWith(marker))
                            state.put("capture",capture.id);store()
                        }
                    }
                    repo.delete(state.getString("audio")); AudioScheduler.enqueue(app,manual=true)
                    await { repo.dao.find(state.getString("audio")) == null }
                }
                if (state.has("capture")) {
                    val id=state.getString("capture")
                    assertTrue(captures.dao.find(id)!!.originalText.startsWith(marker))
                    captures.delete(id); SyncScheduler.enqueue(app,manual=true)
                    await { captures.dao.find(id) == null }
                }
                assertEquals((0 until state.getJSONArray("baseline").length()).map { state.getJSONArray("baseline").getString(it) }.toSet(),captures.dao.observeAll().first().map { it.id }.toSet())
                assertEquals((0 until state.getJSONArray("baseline_audio").length()).map { state.getJSONArray("baseline_audio").getString(it) }.toSet(),repo.dao.all().map { it.id }.toSet())
                assertEquals(origin,captures.dao.config()!!.url)
                val settings=ServerViewModel(app);settings.forget {};await { !settings.busy.value }
                for (name in listOf("whisper-test-fixture.json","whisper-test-state.json","whisper-test-speech.wav","whisper-test-recording.png")) File(app.filesDir,name).delete()
            }
            else -> fail("Unknown real Whisper phase")
        }
        Unit
    }
}
