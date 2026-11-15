package com.nikodindon.memopousse

import androidx.lifecycle.SavedStateHandle
import com.nikodindon.memopousse.data.Captures
import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.ui.CaptureViewModel
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CaptureViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private class FakeCaptures : Captures {
        override val all = MutableStateFlow<List<RawCapture>>(emptyList())
        var fail = false
        var writes = 0
        override suspend fun save(text: String, language: String): String {
            if (fail) throw IOException("disk full")
            writes++
            val note = RawCapture("id-$writes", text, 100L, language)
            all.value += note
            return note.id
        }
        override suspend fun delete(id: String) { all.value = all.value.filterNot { it.id == id } }
    }

    @Test fun failedSavePreservesDraftAndCanBeRetried() = runTest(dispatcher) {
        val repository = FakeCaptures()
        val state = SavedStateHandle()
        val model = CaptureViewModel(repository, state)
        model.updateDraft("  Une découverte 🌱\n")
        repository.fail = true
        model.save("fr")
        advanceUntilIdle()
        assertTrue(model.error.value)
        assertEquals("  Une découverte 🌱\n", model.draft.value)
        assertFalse(model.saving.value)
        repository.fail = false
        model.save("fr")
        advanceUntilIdle()
        assertEquals("", model.draft.value)
        assertEquals("  Une découverte 🌱\n", repository.all.value.single().originalText)
        assertEquals("id-1", model.savedId.value)
    }

    @Test fun rapidDoubleTapWritesOnceAndDraftRestores() = runTest(dispatcher) {
        val repository = FakeCaptures()
        val state = SavedStateHandle(mapOf("draft" to "Une note"))
        val model = CaptureViewModel(repository, state)
        assertEquals("Une note", model.draft.value)
        model.save("fr")
        model.save("fr")
        advanceUntilIdle()
        assertEquals(1, repository.writes)
    }

    @Test fun emptyCaptureNeverWrites() = runTest(dispatcher) {
        val repository = FakeCaptures()
        val model = CaptureViewModel(repository, SavedStateHandle())
        model.updateDraft(" \n")
        model.save("fr")
        advanceUntilIdle()
        assertEquals(0, repository.writes)
    }
}
