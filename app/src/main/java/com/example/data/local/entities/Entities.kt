package com.example.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTaskModel
import com.example.domain.model.FileCategory
import com.example.domain.model.ResourceType

@Entity(tableName = "download_tasks")
data class DownloadTaskEntity(
    @PrimaryKey val id: String,
    val sourceUrl: String,
    val finalUrlHost: String?,
    val fileName: String,
    val mimeType: String?,
    val category: String,
    val totalBytes: Long?,
    val downloadedBytes: Long,
    val status: String,
    val resourceType: String,
    val saveUri: String?,
    val tempPath: String?,
    val etag: String?,
    val lastModified: String?,
    val supportsRange: Boolean,
    val downloadSpeedBytesPerSec: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val completedAt: Long?,
    val errorCode: String?,
    val errorMessageSafe: String?,
    val retryCount: Int,
    val isUserPaused: Boolean
) {
    fun toDomain(): DownloadTaskModel = DownloadTaskModel(
        id = id,
        sourceUrl = sourceUrl,
        finalUrlHost = finalUrlHost,
        fileName = fileName,
        mimeType = mimeType,
        category = runCatching { FileCategory.valueOf(category) }.getOrDefault(FileCategory.OTHER),
        totalBytes = totalBytes,
        downloadedBytes = downloadedBytes,
        status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.FAILED),
        resourceType = runCatching { ResourceType.valueOf(resourceType) }.getOrDefault(ResourceType.UNKNOWN),
        saveUri = saveUri,
        tempPath = tempPath,
        etag = etag,
        lastModified = lastModified,
        supportsRange = supportsRange,
        downloadSpeedBytesPerSec = downloadSpeedBytesPerSec,
        createdAt = createdAt,
        updatedAt = updatedAt,
        completedAt = completedAt,
        errorCode = errorCode,
        errorMessageSafe = errorMessageSafe,
        retryCount = retryCount,
        isUserPaused = isUserPaused
    )
}

@Entity(tableName = "torrent_tasks")
data class TorrentTaskEntity(
    @PrimaryKey val id: String,
    val name: String,
    val infoHash: String,
    val sourceRef: String,
    val isMagnet: Boolean,
    val totalSizeBytes: Long?,
    val trackersJoined: String,
    val webSeedsJoined: String,
    val filesJson: String,
    val seedingEnabled: Boolean,
    val uploadLimitBytesPerSec: Long,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "browser_history")
data class BrowserHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val visitedAt: Long
)

@Entity(tableName = "speed_samples")
data class SpeedSampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: String,
    val timestamp: Long,
    val bytesPerSec: Long
)
