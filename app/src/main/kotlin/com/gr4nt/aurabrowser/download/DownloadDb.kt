package com.gr4nt.aurabrowser.download

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

enum class DownloadStatus {
    /** Waiting for a free slot. */
    Queued,
    /** Waiting for Wi-Fi, a network, or its scheduled time. */
    Waiting,
    Running,
    Paused,
    Completed,
    Failed,
}

@Entity(tableName = "downloads", indices = [Index("status"), Index("createdAt")])
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    /** URL after redirects; range requests go here. */
    val finalUrl: String? = null,
    val fileName: String,
    /** True when the user typed the name, so the server's name doesn't replace it. */
    val nameFromUser: Boolean = false,
    val mimeType: String? = null,
    val category: String = "Other",
    val totalBytes: Long = -1,
    val downloadedBytes: Long = 0,
    val status: DownloadStatus = DownloadStatus.Queued,
    val error: String? = null,
    val etag: String? = null,
    val lastModified: String? = null,
    val rangesSupported: Boolean = false,
    /** Encoded [com.gr4nt.aurabrowser.download.core.DownloadState] segments; empty before the first byte. */
    val segments: String = "",
    val connections: Int = 8,
    val referer: String? = null,
    val userAgent: String? = null,
    val privateSession: Boolean = false,
    /** content:// (MediaStore) or file path of the output. */
    val contentUri: String? = null,
    val filePath: String? = null,
    val wifiOnly: Boolean = false,
    /** Don't start before this time (ms since epoch); 0 = now. */
    val notBefore: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val sha256: String? = null,
    val expectedSha256: String? = null,
    /** null for a plain file; "hls", "dash" or "blob" for saved media. */
    val kind: String? = null,
    /** For streams: the encoded [StreamSpec]. */
    val stream: String? = null,
) {
    val active: Boolean get() = status == DownloadStatus.Queued || status == DownloadStatus.Waiting || status == DownloadStatus.Running
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun get(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN ('Queued', 'Waiting') ORDER BY createdAt ASC")
    suspend fun pending(): List<DownloadEntity>

    @Query("SELECT url FROM downloads")
    suspend fun allUrls(): List<String>

    @Insert
    suspend fun insert(e: DownloadEntity): Long

    @Update
    suspend fun update(e: DownloadEntity)

    @Query("UPDATE downloads SET status = :status, error = :error WHERE id = :id")
    suspend fun setStatus(id: Long, status: DownloadStatus, error: String? = null)

    @Query("UPDATE downloads SET downloadedBytes = :downloaded, totalBytes = :total, segments = :segments WHERE id = :id")
    suspend fun saveProgress(id: Long, downloaded: Long, total: Long, segments: String)

    @Query("UPDATE downloads SET status = 'Queued' WHERE status = 'Running'")
    suspend fun requeueInterrupted()

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM downloads WHERE status IN ('Completed', 'Failed')")
    suspend fun clearFinished()
}

@Database(entities = [DownloadEntity::class], version = 2, exportSchema = true)
abstract class DownloadDatabase : RoomDatabase() {
    abstract fun downloads(): DownloadDao

    companion object {
        /** 3.0 phase 3 -> 4: saved streams. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN kind TEXT")
                db.execSQL("ALTER TABLE downloads ADD COLUMN stream TEXT")
            }
        }
    }
}
