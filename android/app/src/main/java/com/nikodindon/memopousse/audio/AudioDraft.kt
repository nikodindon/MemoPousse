package com.nikodindon.memopousse.audio

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "audio_drafts")
data class AudioDraft(
    @PrimaryKey val id: String,
    val fileName: String,
    val createdAt: Long,
    val language: String,
    val captureId: String,
    val state: String = "RECORDING",
    val durationMs: Long = 0,
    val size: Long = 0,
    val sha256: String = "",
    val mime: String = "audio/mp4",
    val serverUrl: String = "",
    val providerFingerprint: String = "",
    val consentHistory: String = "",
    val providerKind: String = "",
    val providerModel: String = "",
    val providerUrl: String = "",
    val cloudConsent: Boolean = false,
    val retryRequested: Boolean = false,
    val receivedText: String = "",
    val editedText: String = "",
    val editRevision: Int = 0,
    val remoteState: String = "",
    val attempts: Int = 0,
    val nextAttemptAt: Long = 0,
    val errorCode: String = "",
    val deleted: Boolean = false,
    @ColumnInfo(defaultValue = "''") val requestedLanguage: String = "",
    @ColumnInfo(defaultValue = "''") val detectedLanguage: String = "",
    @ColumnInfo(defaultValue = "0") val languageCorrected: Boolean = false,
)

@Dao
interface AudioDao {
    @Query("SELECT * FROM audio_drafts WHERE deleted=0 ORDER BY createdAt DESC,id")
    fun observeAll(): Flow<List<AudioDraft>>
    @Query("SELECT * FROM audio_drafts WHERE id=:id") suspend fun find(id: String): AudioDraft?
    @Query("SELECT * FROM audio_drafts ORDER BY createdAt,id") suspend fun all(): List<AudioDraft>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(draft: AudioDraft)
    @Update suspend fun update(draft: AudioDraft)
    @Query("DELETE FROM audio_drafts WHERE id=:id") suspend fun remove(id: String)
}
