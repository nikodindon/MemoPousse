package com.nikodindon.memopousse

import android.app.Application
import com.nikodindon.memopousse.audio.*
import kotlinx.coroutines.*
import com.nikodindon.memopousse.sync.*
import androidx.room.Room
import com.nikodindon.memopousse.data.CaptureDatabase
import com.nikodindon.memopousse.data.CaptureRepository

class MemoPousseApplication : Application() {
    val database by lazy {
        Room.databaseBuilder(this, CaptureDatabase::class.java, "memopousse.db").openHelperFactory(com.nikodindon.memopousse.data.PreservingOpenHelperFactory()).addMigrations(CaptureDatabase.MIGRATION_1_2, CaptureDatabase.MIGRATION_2_3, CaptureDatabase.MIGRATION_3_4, CaptureDatabase.MIGRATION_4_5, CaptureDatabase.MIGRATION_5_6, CaptureDatabase.MIGRATION_6_7, CaptureDatabase.MIGRATION_7_8).build()
    }
    val reminderPreferences by lazy { com.nikodindon.memopousse.reminders.ReminderStore { java.io.File(noBackupFilesDir, "reminder-preferences-v1") } }
    val reminderDelivery by lazy { com.nikodindon.memopousse.reminders.ReminderRuntime(reminderPreferences,
        com.nikodindon.memopousse.review.daily.DailyRepository(database,schedules),
        com.nikodindon.memopousse.reminders.AndroidReminderEffects(this),audioScope) }
    val schedules by lazy { com.nikodindon.memopousse.review.scheduling.ScheduleRepository(database) }
    val backups by lazy { com.nikodindon.memopousse.backup.BackupRepository(database) }
    fun disposeBackup(file: java.io.File) { audioScope.launch { file.delete() } }
    val proposals by lazy { com.nikodindon.memopousse.proposals.ProposalRepository(database) }
    val reviews by lazy { com.nikodindon.memopousse.review.ReviewRepository(database) }
    private val audioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val audios by lazy { AudioRepository(captures, java.io.File(filesDir, "audio")) { AudioScheduler.enqueue(this) } }
    val voiceRecorder by lazy { VoiceRecorder(this, audios, audioScope) }
    val tokenCipher by lazy { TokenCipher() }
    val captures by lazy { CaptureRepository(database) { SyncScheduler.enqueue(this) } }
    val syncEngine by lazy { SyncEngine(captures, HttpSyncApi(BuildConfig.DEBUG),
        { config -> Credentials(config.url, tokenCipher.decrypt(config.encryptedToken, config.url)) }) }
    override fun onCreate() {
        super.onCreate()
        audioScope.launch {
            schedules.pending.collect { schedules.rebuild() }
        }
        audioScope.launch { reminderDelivery.reconcile() }
        audioScope.launch {
            com.nikodindon.memopousse.review.daily.DailyRepository(database,schedules).changes.collect {
                // No subscription to reconstruct READY as a permission to send now.
                reminderDelivery.reconcile()
            }
        }
        SyncScheduler.recover(this)
        AudioScheduler.recover(this)
    }
}
