package com.nikodindon.memopousse

import com.nikodindon.memopousse.knowledge.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KnowledgeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }
    private val config = AiConfiguration(true, true, "self_hosted", "http://127.0.0.1:8099/v1", "synthetic", "a".repeat(64), false, false, 2048, 100)
    private val initial = CaptureAnalysis("UNANALYSED", "UNANALYSED", false, "", 0, emptyList())
    private inner class Fake : KnowledgeRemote {
        var settings = config
        var result = initial
        var failure: AiFailure? = null
        var analyses = 0
        var requests = 0
        var writes = 0
        var block: (suspend () -> CaptureAnalysis)? = null
        private fun check() { failure?.let { throw AiProblem(it) } }
        override suspend fun configuration(): AiConfiguration { check(); return settings }
        override suspend fun analysis(): CaptureAnalysis { check(); analyses++; return block?.invoke() ?: result }
        override suspend fun authorize(fingerprint: String, enabled: Boolean, cloud: Boolean, automatic: Boolean): AiConfiguration {
            check(); writes++; settings = settings.copy(enabled = enabled, remoteConsent = cloud, automaticNew = automatic); return settings
        }
        override suspend fun request(fingerprint: String, retry: Boolean, confirmProviderChange: Boolean): CaptureAnalysis {
            check(); requests++; delay(100); result = result.copy(state = "QUEUED", processingState = "QUEUED"); return result
        }
        override suspend fun review(item: KnowledgeResult, action: String, content: String?) { check(); writes++ }
        override suspend fun delete(item: KnowledgeResult) { check(); writes++ }
    }
    @Test fun settingsReadDoesNotFetchCapturesOrTriggerAnalysis() = runTest(dispatcher) {
        val remote = Fake()
        val model = KnowledgeViewModel(remote, false)
        model.load(); advanceUntilIdle()
        assertEquals(config, model.state.value.configuration)
        assertNull(model.state.value.analysis)
        assertEquals(0, remote.analyses); assertEquals(0, remote.requests); assertEquals(0, remote.writes)
    }
    @Test fun captureReadIsExplicitAndNeverRequestsAnAnalysisAutomatically() = runTest(dispatcher) {
        val remote = Fake()
        val model = KnowledgeViewModel(remote, true)
        model.load(); advanceUntilIdle()
        assertEquals(initial, model.state.value.analysis)
        assertEquals(1, remote.analyses); assertEquals(0, remote.requests)
    }
    @Test fun disabledAnalysisCannotBeSubmittedAndEnablingDoesNotEnrollHistory() = runTest(dispatcher) {
        val remote = Fake().apply { settings = config.copy(enabled = false) }
        val model = KnowledgeViewModel(remote, true)
        model.load(); advanceUntilIdle()
        model.request(); advanceUntilIdle()
        assertEquals(0, remote.requests)
        assertEquals(AiFailure.UNAVAILABLE, model.state.value.error)
        model.authorize(true, false, false); advanceUntilIdle()
        assertTrue(model.state.value.configuration!!.enabled)
        assertFalse(model.state.value.configuration!!.automaticNew)
        assertEquals(0, remote.requests)
    }
    @Test fun cloudConsentIsIndependentOfActivation() = runTest(dispatcher) {
        val remote = Fake().apply { settings = config.copy(kind = "cloud", enabled = false, providerUrl = "https://provider.example/v1") }
        val model = KnowledgeViewModel(remote, false)
        model.load(); advanceUntilIdle()
        model.authorize(true, false, false); advanceUntilIdle()
        assertEquals(AiFailure.CONFIGURATION, model.state.value.error)
        assertEquals(0, remote.writes)
        model.authorize(true, true, false); advanceUntilIdle()
        assertEquals(1, remote.writes)
        assertTrue(model.state.value.configuration!!.remoteConsent)
    }
    @Test fun rapidDoubleTapQueuesOnce() = runTest(dispatcher) {
        val remote = Fake()
        val model = KnowledgeViewModel(remote, true)
        model.load(); advanceUntilIdle()
        model.request(); model.request(); advanceUntilIdle()
        assertEquals(1, remote.requests)
        assertEquals("QUEUED", model.state.value.analysis!!.state)
        assertFalse(model.state.value.busy)
    }
    @Test fun offlineReadClearsStaleResultsAndKeepsErrorsTyped() = runTest(dispatcher) {
        val remote = Fake()
        val model = KnowledgeViewModel(remote, true)
        model.load(); advanceUntilIdle()
        remote.failure = AiFailure.UNREACHABLE
        model.refresh(); advanceUntilIdle()
        assertNull(model.state.value.analysis)
        assertEquals(AiFailure.UNREACHABLE, model.state.value.error)
        remote.failure = null
        model.load(); advanceUntilIdle()
        assertEquals(initial, model.state.value.analysis)
    }
    @Test fun leavingScreenDropsResultsAndFencesLateReplies() = runTest(dispatcher) {
        val gate = CompletableDeferred<CaptureAnalysis>()
        val remote = Fake().apply { block = { withContext(NonCancellable) { gate.await() } } }
        val model = KnowledgeViewModel(remote, true)
        model.load(); runCurrent()
        assertTrue(model.state.value.busy)
        model.clear()
        gate.complete(initial.copy(state = "SUCCEEDED")); advanceUntilIdle()
        assertEquals(KnowledgeUiState(), model.state.value)
    }
    @Test fun failedCorrectionDoesNotDismissOrSilentlyReplaceTheHumanDraft() = runTest(dispatcher) {
        val remote = Fake()
        val model = KnowledgeViewModel(remote, true)
        model.load(); advanceUntilIdle()
        val item = KnowledgeResult("id", "knowledge", "AI draft", "", "", "evidence", 0, 8, 0.5, "extracted", "unverified", 1, "model", "prompt", 1, "adapter")
        remote.failure = AiFailure.CONFLICT
        val humanDraft = "Correction humaine 🌱"
        var dismissed = false
        model.review(item, "correct", humanDraft) { dismissed = true }; advanceUntilIdle()
        assertFalse(dismissed)
        assertEquals("Correction humaine 🌱", humanDraft)
        assertEquals(AiFailure.CONFLICT, model.state.value.error)
        assertEquals(0, remote.writes)
    }
}
