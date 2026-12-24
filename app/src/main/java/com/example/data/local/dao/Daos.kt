package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entities.BrowserHistoryEntity
import com.example.data.local.entities.DownloadTaskEntity
import com.example.data.local.entities.SpeedSampleEntity
import com.example.data.local.entities.TorrentTaskEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadTaskDao {
    @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<DownloadTaskEntity?>

    @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE status = :status ORDER BY createdAt ASC")
    suspend fun getByStatus(status: String): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE status IN ('DOWNLOADING', 'ANALYZING', 'QUEUED')")
    suspend fun getInFlight(): List<DownloadTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: DownloadTaskEntity)

    @Update
    suspend fun update(task: DownloadTaskEntity)

    @Query("UPDATE download_tasks SET status = :status, downloadSpeedBytesPerSec = :speed, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, speed: Long, updatedAt: Long)

    @Query(
        "UPDATE download_tasks SET downloadedBytes = :downloaded, totalBytes = :total, " +
            "downloadSpeedBytesPerSec = :speed, supportsRange = :supportsRange, " +
            "etag = :etag, lastModified = :lastModified, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateProgress(
        id: String,
        downloaded: Long,
        total: Long?,
        speed: Long,
        supportsRange: Boolean,
        etag: String?,
        lastModified: String?,
        updatedAt: Long
    )

    @Query("DELETE FROM download_tasks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM download_tasks WHERE status = 'COMPLETED'")
    suspend fun clearCompleted()
}

@Dao
interface TorrentTaskDao {
    @Query("SELECT * FROM torrent_tasks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TorrentTaskEntity>>

    @Query("SELECT * FROM torrent_tasks WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<TorrentTaskEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: TorrentTaskEntity)

    @Query("UPDATE torrent_tasks SET seedingEnabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateSeeding(id: String, enabled: Boolean, updatedAt: Long)

    @Query("UPDATE torrent_tasks SET uploadLimitBytesPerSec = :limit, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateUploadLimit(id: String, limit: Long, updatedAt: Long)

    @Query("UPDATE torrent_tasks SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, updatedAt: Long)

    @Query("DELETE FROM torrent_tasks WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface BrowserHistoryDao {
    @Query("SELECT * FROM browser_history ORDER BY visitedAt DESC LIMIT 100")
    fun observeRecent(): Flow<List<BrowserHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: BrowserHistoryEntity)

    @Query("DELETE FROM browser_history")
    suspend fun clearAll()
}

@Dao
interface SpeedSampleDao {
    @Query("SELECT * FROM speed_samples WHERE taskId = :taskId ORDER BY timestamp DESC LIMIT 40")
    fun observeForTask(taskId: String): Flow<List<SpeedSampleEntity>>

    @Insert
    suspend fun insert(sample: SpeedSampleEntity)

    @Query("DELETE FROM speed_samples WHERE taskId = :taskId")
    suspend fun deleteForTask(taskId: String)
}
