package com.nikodindon.memopousse.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "captures")
data class RawCapture(
    @PrimaryKey val id: String,
    val originalText: String,
    val createdAt: Long,
    val language: String = "fr",
    val processingStatus: String = "saved",
)

@Dao
interface CaptureDao {
    @Query("SELECT * FROM captures ORDER BY createdAt DESC, id")
    fun observeAll(): Flow<List<RawCapture>>

    @Query("SELECT * FROM captures WHERE id = :id")
    suspend fun find(id: String): RawCapture?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(capture: RawCapture)

    @Query("DELETE FROM captures WHERE id = :id")
    suspend fun delete(id: String)
}

@Database(entities = [RawCapture::class], version = 1, exportSchema = true)
abstract class CaptureDatabase : RoomDatabase() {
    abstract fun captures(): CaptureDao
}
