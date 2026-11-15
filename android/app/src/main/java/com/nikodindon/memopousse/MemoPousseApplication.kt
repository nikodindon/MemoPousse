package com.nikodindon.memopousse

import android.app.Application
import androidx.room.Room
import com.nikodindon.memopousse.data.CaptureDatabase
import com.nikodindon.memopousse.data.CaptureRepository

class MemoPousseApplication : Application() {
    private val database by lazy {
        Room.databaseBuilder(this, CaptureDatabase::class.java, "memopousse.db").build()
    }
    val captures by lazy { CaptureRepository(database.captures()) }
}
