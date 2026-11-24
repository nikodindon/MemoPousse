package com.nikodindon.memopousse.reminders

import android.content.Context
import androidx.work.*
import java.util.concurrent.ConcurrentHashMap

/** Debug-only execution gate for direct instrumentation with the real WorkManager.
 * No permission/channel/publisher and no production repository access. Unknown fixtures fail closed.
 * The UUID callback exists solely in the instrumenting process and cannot survive process death. */
class ReminderFixtureWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context,parameters) {
    companion object {
        val fixtures = ConcurrentHashMap<String, suspend (ReminderFixtureWorker) -> Result>()
    }
    override suspend fun doWork(): Result {
        val key = inputData.getString("fixture") ?: return Result.failure()
        return fixtures[key]?.invoke(this) ?: Result.failure()
    }
}
