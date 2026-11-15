package com.nikodindon.memopousse

import android.app.Application
import com.nikodindon.memopousse.sync.*
import androidx.room.Room
import com.nikodindon.memopousse.data.CaptureDatabase
import com.nikodindon.memopousse.data.CaptureRepository

class MemoPousseApplication : Application() {
    val database by lazy {
        Room.databaseBuilder(this, CaptureDatabase::class.java, "memopousse.db").addMigrations(CaptureDatabase.MIGRATION_1_2).build()
    }
    val tokenCipher by lazy { TokenCipher() }
    val captures by lazy { CaptureRepository(database) { SyncScheduler.enqueue(this) } }
    val syncEngine by lazy { SyncEngine(captures, HttpSyncApi(BuildConfig.DEBUG),
        { config -> Credentials(config.url, tokenCipher.decrypt(config.encryptedToken, config.url)) }) }
    override fun onCreate() {
        super.onCreate()
        SyncScheduler.recover(this)
    }
}
