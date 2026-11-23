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
import java.time.Instant
import java.util.concurrent.TimeUnit

class AndroidReminderEffects(private val context: Context, private val workName: String = WORK) : ReminderEffects {
    companion object {
        const val WORK = "memopousse-pedagogical-reminder"
        const val CHANNEL = "memopousse-reviews"
        const val NOTIFICATION = 606
        const val OPEN_REVIEWS = "com.nikodindon.memopousse.OPEN_REVIEWS"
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
        val wm = WorkManager.getInstance(context)
        val tags = setOf("generation:$generation", "configuration:$configuration")
        run {
            val existing = wm.getWorkInfosForUniqueWork(workName).get().filter {
                it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED
            }
            if (existing.any { it.tags.containsAll(tags) && it.tags.any { tag -> tag.startsWith("candidate:") &&
                    tag.substringAfter(':').toLongOrNull()?.let { ms -> ms <= at.toEpochMilli() } == true } }) return@withContext
        }
        val delay = maxOf(0, at.toEpochMilli()-Instant.now().toEpochMilli())
        val builder = OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(delay,TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("generation" to generation,"configuration" to configuration))
            .addTag("candidate:${at.toEpochMilli()}")
        tags.forEach(builder::addTag)
        wm.enqueueUniqueWork(workName,if (successor) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE,builder.build()).result.get()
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
