package com.nikodindon.memopousse.reminders

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.MainActivity
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.domain.reminders.ReminderPermission
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.util.concurrent.TimeUnit

class AndroidReminderEffects(private val context: Context, private val workName: String = WORK,
    private val request: (Data) -> OneTimeWorkRequest.Builder = { OneTimeWorkRequestBuilder<ReminderWorker>().setInputData(it) },
    private val clock: () -> Instant = Instant::now) : ReminderEffects {
    companion object {
        const val WORK = "memopousse-pedagogical-reminder"
        const val CHANNEL = "memopousse-reviews"
        const val NOTIFICATION = 606
        const val OPEN_REVIEWS = "com.nikodindon.memopousse.OPEN_REVIEWS"
        // All in-process schedulers share the read/choose/enqueue lock, including cold-start recovery.
        private val scheduling = Mutex()
    }
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    override fun permission(): ReminderPermission = try {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            ReminderPermission.DENIED
        else if (!NotificationManagerCompat.from(context).areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE)
            ReminderPermission.DENIED
        else if (manager.getNotificationChannel(CHANNEL) == null) ReminderPermission.UNKNOWN
        else if (Build.VERSION.SDK_INT < 33) ReminderPermission.NOT_REQUIRED else ReminderPermission.GRANTED
    } catch (_: Exception) { ReminderPermission.UNKNOWN }
    override fun prepareChannel() {
        manager.createNotificationChannel(NotificationChannel(CHANNEL,context.getString(R.string.reminder_channel),NotificationManager.IMPORTANCE_LOW).apply {
            lockscreenVisibility = Notification.VISIBILITY_SECRET
            setShowBadge(false)
        })
    }
    override suspend fun schedule(at: Instant, generation: Long, configuration: String, successor: Boolean) = withContext(Dispatchers.IO) {
        scheduling.withLock {
            val wm = WorkManager.getInstance(context)
            val tags = setOf("generation:$generation", "configuration:$configuration")
            fun candidate(info: WorkInfo) = info.tags.firstOrNull { it.startsWith("candidate:") }?.substringAfter(':')?.toLongOrNull()
            fun builder(delay: Long) = request(workDataOf("generation" to generation,"configuration" to configuration))
                .setInitialDelay(maxOf(0,delay),TimeUnit.MILLISECONDS).addTag("candidate:${at.toEpochMilli()}")
                .also { b -> tags.forEach(b::addTag) }
            // Two bounded passes handle a terminal transition during updateWork, without polling.
            repeat(2) {
                val active = wm.getWorkInfosForUniqueWork(workName).get().filter { !it.state.isFinished }
                val compatible = active.filter { it.tags.containsAll(tags) }
                val running = compatible.any { it.state == WorkInfo.State.RUNNING }
                // Application recovery can win the runtime mutex before a started Worker reaches execute.
                // Its next-day forecast must NOT cancel that valid execution, regardless of candidate time.
                if (running && !successor) return@withLock
                val pending = compatible.filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
                    .minByOrNull { candidate(it) ?: Long.MAX_VALUE }
                if (pending != null) {
                    val previous = candidate(pending)
                    if (previous != null && previous <= at.toEpochMilli()) return@withLock
                    // updateWork preserves enqueue time. Advance its existing delay by the UTC delta,
                    // not by a fresh delay anchored to now. If ENQUEUED became RUNNING meanwhile,
                    // WorkManager applies this for a later run without interrupting the current one.
                    val delay = if (previous != null) pending.initialDelayMillis - (previous-at.toEpochMilli())
                        else at.toEpochMilli()-clock().toEpochMilli()
                    val updated = wm.updateWork(builder(delay).setId(pending.id).build()).get()
                    if (updated != WorkManager.UpdateResult.NOT_APPLIED) return@withLock
                } else {
                    val policy = when {
                        // Cancellation here is intentional: old consent/configuration cannot authorize delivery.
                        active.any { !it.tags.containsAll(tags) } -> ExistingWorkPolicy.REPLACE
                        running && successor -> ExistingWorkPolicy.APPEND_OR_REPLACE
                        // Atomic KEEP protects a newly started compatible job even after an empty snapshot.
                        else -> ExistingWorkPolicy.KEEP
                    }
                    wm.enqueueUniqueWork(workName,policy,builder(at.toEpochMilli()-clock().toEpochMilli()).build()).result.get()
                    return@withLock
                }
            }
            // A job finished during both updates. Its own successor/recovery will re-evaluate;
            // prefer a missed reminder over replacing an unknown live execution.
        }
    }
    override fun cancelWork() { WorkManager.getInstance(context).cancelUniqueWork(workName) }
    override fun cancelNotification() { manager.cancel(NOTIFICATION) }
    fun notification(): Notification {
        val intent = Intent(context,MainActivity::class.java).setAction(OPEN_REVIEWS)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(context,606,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(context,CHANNEL).setSmallIcon(R.drawable.ic_sprout)
            .setContentTitle(context.getString(R.string.app_name)).setContentText(context.getString(R.string.reminder_notification_text))
            .setVisibility(NotificationCompat.VISIBILITY_SECRET).setOnlyAlertOnce(true).setAutoCancel(true)
            .setContentIntent(pending).build()
    }
    override fun publish(): Boolean {
        if (permission() !in setOf(ReminderPermission.GRANTED,ReminderPermission.NOT_REQUIRED)) return false
        return try { manager.notify(NOTIFICATION,notification()); true } catch (_: Exception) { false }
    }
}

class ReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context,parameters) {
    override suspend fun doWork(): Result {
        (applicationContext as MemoPousseApplication).reminderDelivery.execute(inputData.getLong("generation",-1),inputData.getString("configuration").orEmpty())
        // Failure is fail-closed. No automatic retry may bypass a consumed attempt.
        return Result.success()
    }
}

class ReminderTimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,Intent.ACTION_DATE_CHANGED)) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob()+Dispatchers.IO).launch {
            try { (context.applicationContext as MemoPousseApplication).reminderDelivery.reconcile() }
            finally { pending.finish() }
        }
    }
}
