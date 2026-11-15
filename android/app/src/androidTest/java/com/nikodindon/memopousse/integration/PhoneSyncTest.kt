package com.nikodindon.memopousse.integration

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.ui.ServerViewModel
import com.nikodindon.memopousse.knowledge.*
import com.nikodindon.memopousse.sync.*
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real device + real isolated backend. Provisioned only by scripts/test-sync-adb.py. */
@RunWith(AndroidJUnit4::class)
class PhoneSyncTest {
    @Test fun isolatedBackendScenario() = runBlocking {
        val phase = InstrumentationRegistry.getArguments().getString("sync_phase")
        assumeTrue("Requires the isolated backend harness", phase != null)
        val app = ApplicationProvider.getApplicationContext<MemoPousseApplication>()
        val fixtureFile = java.io.File(app.filesDir, "sync-test-fixture.json")
        assertTrue("Harness fixture missing", fixtureFile.exists())
        val fixture = JSONObject(fixtureFile.readText())
        val origin = SyncPolicy.normalizeUrl(fixture.getString("url"), true)
        assertTrue("Harness is loopback only", origin.startsWith("http://127.0.0.1:"))
        val auth = Credentials(origin, fixture.getString("token"))
        val marker = fixture.getString("marker")
        val stateFile = java.io.File(app.filesDir, "sync-test-state.json")
        val state = if (stateFile.exists()) JSONObject(stateFile.readText()) else JSONObject()
        val repo = app.captures
        val dao = repo.dao
        fun store() {
            state.put("last_pid", android.os.Process.myPid())
            stateFile.writeText(state.toString())
        }
        suspend fun await(condition: suspend () -> Boolean) = withTimeout(90_000) {
            while (!condition()) delay(200)
        }
        fun get(path: String): Pair<Int, String> {
            val connection = URL(origin + path).openConnection() as HttpURLConnection
            return try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 5000; connection.readTimeout = 5000
                connection.setRequestProperty("Authorization", "Bearer ${auth.token}")
                val code = connection.responseCode
                code to if (code == 200) connection.inputStream.bufferedReader().use { it.readText() } else ""
            } finally { connection.disconnect() }
        }
        if (phase == "cleanup" && !state.has("baseline")) {
            fixtureFile.delete()
            return@runBlocking
        }
        when (phase) {
            "online" -> {
                assertTrue("Refuse to replace an existing personal server", dao.config()?.url.isNullOrEmpty())
                val baseline = org.json.JSONArray()
                dao.observeAll().first().forEach { baseline.put(it.id) }
                state.put("baseline", baseline); store()
                val legacy = repo.save("$marker-local-only", "fr")
                state.put("legacy", legacy); store()
                val settings = ServerViewModel(app)
                settings.apply("http://192.0.2.1", auth.token, true, false) { }
                await { !settings.busy.value }
                assertEquals("URL", settings.message.value)
                assertTrue(dao.config()?.url.isNullOrEmpty())
                settings.apply(origin, auth.token, true, false) { }
                await { !settings.busy.value }
                assertEquals("SAVED", settings.message.value)
                assertFalse(dao.config()!!.encryptedToken.contains(auth.token))
                settings.test(origin, "") // Reuse only the Keystore-protected token for this origin.
                await { !settings.busy.value }
                assertEquals("CONNECTED", settings.message.value)
                val id = repo.save("$marker-online", "fr")
                state.put("online", id); store()
                await { dao.find(id)?.syncState == "SYNCED" }
                val capture = dao.find(id)!!
                val remote = get("/api/v1/ingestions/$id")
                assertEquals(200, remote.first)
                assertEquals(capture.originalText, JSONObject(remote.second).getString("original_text"))
                // Actually replay POST from Android: expect validated HTTP 200, no new UUID.
                assertNull(HttpSyncApi(true).send(auth, capture, "CREATE"))
                repo.retryNow(); SyncScheduler.enqueue(app, manual = true)
                assertEquals(1, org.json.JSONArray(get("/api/v1/ingestions").second).length())
                assertEquals("LOCAL_ONLY", dao.find(legacy)!!.syncState)
                assertEquals(404, get("/api/v1/ingestions/$legacy").first)
                assertFalse(dao.config()!!.encryptedToken.contains(auth.token))
            }
            "ai" -> {
                val api = HttpKnowledgeApi(true)
                val config = api.configuration(auth)
                assertTrue(config.available)
                assertFalse(config.enabled)
                assertEquals("self_hosted", config.kind)
                api.authorize(auth, config.fingerprint, true, false, false)
                assertFalse(api.configuration(auth).automaticNew)
                val text = "$marker-ai. Le Japon compte 47 préfectures. J’aimerais comprendre la restauration de Meiji. Je préfère étudier le matin."
                val id = repo.save(text, "fr")
                state.put("ai", id); store()
                await { dao.find(id)?.syncState == "SYNCED" }
                val source = dao.find(id)!!
                assertEquals("UNANALYSED", api.analysis(auth, source).state)
                assertEquals("QUEUED", api.request(auth, source, config.fingerprint, false).state)
                await { api.analysis(auth, source).state == "SUCCEEDED" }
                val result = api.analysis(auth, source)
                assertEquals(setOf("knowledge", "explore_topic", "personal_reflection"), result.results.map { it.kind }.toSet())
                assertTrue(result.results.all { it.verification == "unverified" })
                val knowledge = result.results.single { it.kind == "knowledge" }
                assertEquals("Le Japon compte 47 préfectures.", knowledge.content)
                assertEquals(text, dao.find(id)!!.originalText)
                // Idempotent repeat, and a real human correction without touching the source.
                api.request(auth, source, config.fingerprint, false)
                api.review(auth, knowledge, "correct", "Le Japon compte 47 préfectures — formulation revue par moi.")
                val corrected = api.analysis(auth, source).results.single { it.id == knowledge.id }
                assertEquals("corrected", corrected.status)
                assertEquals("unverified", corrected.verification)
                api.request(auth, source, config.fingerprint, false)
                assertEquals(corrected.content, api.analysis(auth, source).results.single { it.id == knowledge.id }.content)
                assertEquals(text, dao.find(id)!!.originalText)
                assertEquals("LOCAL_ONLY", dao.find(state.getString("legacy"))!!.syncState)
            }
            "ai_offline" -> {
                val source = dao.find(state.getString("ai"))!!
                val model = KnowledgeViewModel(ServerKnowledgeRemote(app, source), true)
                model.load()
                await { !model.state.value.busy }
                assertNull(model.state.value.analysis)
                assertEquals(AiFailure.UNREACHABLE, model.state.value.error)
                assertTrue(dao.find(source.id)!!.originalText.startsWith(marker))
                model.clear()
            }
            "ai_resume" -> {
                val source = dao.find(state.getString("ai"))!!
                val model = KnowledgeViewModel(ServerKnowledgeRemote(app, source), true)
                model.load()
                await { !model.state.value.busy }
                assertNull(model.state.value.error)
                assertEquals("SUCCEEDED", model.state.value.analysis!!.state)
                assertEquals(3, model.state.value.analysis!!.results.size)
                assertTrue(model.state.value.analysis!!.results.any { it.status == "corrected" })
                model.clear()
                assertNull(model.state.value.analysis) // No persistent AI cache or original-text import.
            }
            "ai_register_visual" -> {
                val notes = dao.observeAll().first().filter { it.originalText.startsWith("$marker-ui") }
                assertEquals(1, notes.size)
                state.put("ai_visual", notes.single().id)
            }
            "offline" -> {
                assertTrue(dao.config()?.url == origin && dao.config()?.enabled == true)
                val id = repo.save("$marker-offline", "fr")
                state.put("offline", id); store()
                await { dao.operation(id)?.lastError == "RETRY" }
                assertEquals("$marker-offline", dao.find(id)!!.originalText)
                assertTrue(dao.operation(id)!!.attempts > 0)
                assertEquals("RETRY_WAIT", dao.find(id)!!.syncState)
            }
            "restart" -> {
                val id = state.getString("offline")
                assertEquals("$marker-offline", dao.find(id)!!.originalText)
                assertEquals(id, dao.operation(id)!!.captureId)
                assertTrue(dao.operation(id)!!.attempts > 0)
                assertTrue(dao.config()!!.enabled)
            }
            "resume" -> {
                val offline = state.getString("offline")
                await { dao.find(offline)?.syncState == "SYNCED" }
                assertNull(dao.operation(offline))
                val online = state.getString("online")
                val source = dao.find(online)!!
                repo.delete(online)
                assertTrue(dao.observeAll().first().none { it.id == online })
                await { dao.find(online) == null }
                assertEquals(404, get("/api/v1/ingestions/$online").first)
                assertEquals(SyncFailure.CONFLICT, HttpSyncApi(true).send(auth, source, "CREATE"))
                repo.retryNow(); SyncScheduler.enqueue(app, manual = true)
                assertEquals(404, get("/api/v1/ingestions/$online").first)
                assertEquals(1, org.json.JSONArray(get("/api/v1/ingestions").second).length())
            }
            "cleanup" -> {
                // Never replace a server configured by the owner during the test.
                assertTrue(dao.config()?.url.isNullOrEmpty() || dao.config()?.url == origin)
                if (fixture.optBoolean("ai")) {
                    val api = HttpKnowledgeApi(true)
                    val config = api.configuration(auth)
                    api.authorize(auth, config.fingerprint, false, false, false)
                }
                // Only captures from this harness's random marker are touched.
                for (key in listOf("online", "offline", "legacy", "ai", "ai_visual")) {
                    if (!state.has(key)) continue
                    val id = state.getString(key)
                    val note = dao.find(id)
                    if (note != null) {
                        assertTrue(note.originalText.startsWith(marker))
                        repo.delete(id)
                        await { dao.find(id) == null }
                    }
                }
                assertEquals(0, org.json.JSONArray(get("/api/v1/ingestions").second).length())
                val baseline = state.optJSONArray("baseline") ?: org.json.JSONArray()
                val ids = (0 until baseline.length()).map { baseline.getString(it) }.toSet()
                assertTrue("Pre-existing discoveries must survive", dao.observeAll().first().map { it.id }.toSet() == ids)
                assertTrue("No work for test origin may remain", dao.operations().none { it.serverUrl == origin })
                val settings = ServerViewModel(app)
                settings.forget { }
                await { !settings.busy.value }
                assertEquals("SAVED", settings.message.value)
                assertFalse(dao.config()!!.enabled)
                assertEquals("", dao.config()!!.encryptedToken)
                stateFile.delete(); fixtureFile.delete()
            }
            else -> fail("Unknown harness phase")
        }
        if (phase != "cleanup") store()
        Unit // JUnit requires a void method, including the file-cleanup branch.
    }
}
