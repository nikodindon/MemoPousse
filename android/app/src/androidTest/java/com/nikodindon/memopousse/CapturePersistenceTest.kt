package com.nikodindon.memopousse

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nikodindon.memopousse.data.CaptureDatabase
import com.nikodindon.memopousse.data.CaptureRepository
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CapturePersistenceTest {
    @Test fun sourceSurvivesDatabaseCloseAndReopen() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "test-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, CaptureDatabase::class.java, name).build()
        val original = "  Le Japon possède 47 préfectures. 🌱\n"
        val first = open()
        val id: String
        try {
            id = CaptureRepository(first.captures()).save(original, "fr")
        } finally { first.close() }
        val second = open()
        try {
            assertEquals(original, second.captures().find(id)?.originalText)
            second.captures().delete(id)
            assertNull(second.captures().find(id))
        } finally {
            second.close()
            context.deleteDatabase(name) // Only this test's uniquely named database.
        }
    }
}
