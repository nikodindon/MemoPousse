package com.nikodindon.memopousse.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "captures")
data class RawCapture(
    @PrimaryKey val id: String,
    val originalText: String,
    val createdAt: Long,
    val language: String = "fr",
    val processingStatus: String = "saved",
    @ColumnInfo(defaultValue = "'LOCAL_ONLY'") val syncState: String = "LOCAL_ONLY",
    @ColumnInfo(defaultValue = "''") val serverUrl: String = "",
    @ColumnInfo(defaultValue = "1") val remoteRevision: Int = 1,
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
)

@Entity(tableName = "sync_outbox", foreignKeys = [ForeignKey(
    entity = RawCapture::class, parentColumns = ["id"], childColumns = ["captureId"],
    onDelete = ForeignKey.CASCADE,
)])
data class OutboxOperation(
    @PrimaryKey val captureId: String,
    val operationId: String,
    val kind: String,
    val serverUrl: String,
    val createdAt: Long,
    val attempts: Int = 0,
    val nextAttemptAt: Long = 0,
    val lastError: String = "",
)

@Entity(tableName = "sync_config")
data class SyncConfig(
    @PrimaryKey val id: Int = 1,
    val url: String = "",
    val encryptedToken: String = "",
    val enabled: Boolean = false,
    val epoch: String = "",
    val lastSuccess: Long = 0,
    val lastError: String = "",
)

@Dao
interface CaptureDao {
    @Query("SELECT * FROM captures WHERE deleted=0 ORDER BY createdAt DESC, id")
    fun observeAll(): Flow<List<RawCapture>>
    @Query("SELECT * FROM captures WHERE id=:id")
    suspend fun find(id: String): RawCapture?
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(capture: RawCapture)
    @Update suspend fun update(capture: RawCapture)
    @Query("DELETE FROM captures WHERE id=:id")
    suspend fun delete(id: String)
    @Query("SELECT * FROM captures WHERE deleted=0 AND serverUrl=''")
    suspend fun localOnly(): List<RawCapture>
    @Query("SELECT * FROM sync_config WHERE id=1")
    fun observeConfig(): Flow<SyncConfig?>
    @Query("SELECT * FROM sync_config WHERE id=1")
    suspend fun config(): SyncConfig?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun configure(config: SyncConfig)
    @Query("SELECT * FROM sync_outbox ORDER BY createdAt, captureId")
    fun observeOutbox(): Flow<List<OutboxOperation>>
    @Query("SELECT * FROM sync_outbox ORDER BY createdAt, captureId")
    suspend fun operations(): List<OutboxOperation>
    @Query("SELECT * FROM sync_outbox WHERE captureId=:id")
    suspend fun operation(id: String): OutboxOperation?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(operation: OutboxOperation)
    @Query("DELETE FROM sync_outbox WHERE captureId=:id")
    suspend fun acknowledge(id: String)
}

@Database(entities = [RawCapture::class, OutboxOperation::class, SyncConfig::class], version = 2, exportSchema = true)
abstract class CaptureDatabase : RoomDatabase() {
    abstract fun captures(): CaptureDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE captures ADD COLUMN syncState TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE captures ADD COLUMN serverUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE captures ADD COLUMN remoteRevision INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE captures ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("""CREATE TABLE IF NOT EXISTS sync_outbox (
                    captureId TEXT NOT NULL PRIMARY KEY, operationId TEXT NOT NULL,
                    kind TEXT NOT NULL, serverUrl TEXT NOT NULL, createdAt INTEGER NOT NULL,
                    attempts INTEGER NOT NULL, nextAttemptAt INTEGER NOT NULL, lastError TEXT NOT NULL,
                    FOREIGN KEY(captureId) REFERENCES captures(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
                db.execSQL("""CREATE TABLE IF NOT EXISTS sync_config (
                    id INTEGER NOT NULL PRIMARY KEY, url TEXT NOT NULL, encryptedToken TEXT NOT NULL,
                    enabled INTEGER NOT NULL, epoch TEXT NOT NULL, lastSuccess INTEGER NOT NULL,
                    lastError TEXT NOT NULL)""")
            }
        }
    }
}
