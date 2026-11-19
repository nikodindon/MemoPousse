package com.nikodindon.memopousse

import android.content.Context
import android.os.Debug
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.backup.*
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.review.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BackupBenchmarkTest {
    @Test fun isolatedBoundedBackupBenchmarks() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("backup_benchmark") == "true")
        val context: Context = ApplicationProvider.getApplicationContext()
        fun id(n: Long) = UUID(0, n).toString()
        val metrics = org.json.JSONArray()
        for ((cardCount, eventCount) in listOf(0 to 0, 10 to 0, 1000 to 0, 10000 to 0, 1 to 20000)) {
            val prefix = "backup-bench-${UUID.randomUUID()}"
            val sourceName = "$prefix-source.db"; val targetName = "$prefix-target.db"
            val file = File(context.cacheDir, "$prefix.json")
            val source = Room.databaseBuilder(context, CaptureDatabase::class.java, sourceName).build()
            val target = Room.databaseBuilder(context, CaptureDatabase::class.java, targetName).build()
            try {
                source.withTransaction {
                    source.captures().insert(RawCapture(id(1), "Synthetic benchmark 🌱", 1000))
                    repeat(cardCount) { index -> source.reviews().insertCard(ReviewCard(id(100L + index), id(1), "Question $index 日本", "Réponse $index 🌱", 1000, 1000)) }
                    repeat(eventCount) { index ->
                        val session = ReviewSession(id(100000L + index), 1000, "COMPLETE", 1000)
                        val step = ReviewStep(id(200000L + index), session.id, id(100), 0, 1, true, "GRADED")
                        source.reviews().insertSession(session); source.reviews().insertSteps(listOf(step))
                        source.reviews().insertEvent(ReviewEvent(step.id, id(100), session.id, 1, 1000, index + 1L, 3, "Question 0 日本", "Réponse 0 🌱"))
                    }
                }
                val exportStart = System.nanoTime()
                val snapshot = BackupRepository(source).snapshot()
                file.outputStream().buffered().use { BackupFormat.write(snapshot, 1000, it) }
                val exportedMs = (System.nanoTime() - exportStart) / 1000000
                val readStart = System.nanoTime()
                val parsed = file.inputStream().buffered().use(BackupFormat::read)
                val parsedMs = (System.nanoTime() - readStart) / 1000000
                val importStart = System.nanoTime()
                BackupRepository(target).restore(parsed.payload)
                val importedMs = (System.nanoTime() - importStart) / 1000000
                assertEquals(BackupFormat.payloadHash(snapshot), BackupFormat.payloadHash(BackupRepository(target).snapshot()))
                metrics.put(org.json.JSONObject().put("cards", cardCount).put("events", eventCount).put("bytes", file.length())
                    .put("export_ms", exportedMs).put("parse_ms", parsedMs).put("import_ms", importedMs)
                    .put("java_used_bytes", Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()).put("pss_kib", Debug.getPss()))
            } finally { source.close(); target.close(); context.deleteDatabase(sourceName); context.deleteDatabase(targetName); file.delete() }
        }
        File(context.cacheDir, "backup-benchmark-metrics.json").writeText(metrics.toString(2)) // Numeric synthetic metrics only.
    }
}
