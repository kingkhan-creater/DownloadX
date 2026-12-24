package com.example.domain.model

enum class DownloadStatus {
    QUEUED,
    ANALYZING,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELED
}

enum class ResourceType {
    DIRECT_FILE,
    HLS,
    DASH,
    TORRENT,
    CLOUD_FILE,
    WEBPAGE,
    UNKNOWN
}

enum class FileCategory(val label: String) {
    ALL("All"),
    VIDEO("Video"),
    AUDIO("Audio"),
    IMAGES("Images"),
    DOCUMENTS("Documents"),
    APK("APK"),
    ARCHIVES("Archives"),
    TORRENTS("Torrents"),
    OTHER("Other")
}

enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK
}

enum class LanguagePreference {
    SYSTEM,
    ENGLISH,
    ROMAN_URDU
}

enum class SortOrder {
    NEWEST,
    NAME,
    SIZE,
    STATUS
}

data class DownloadTaskModel(
    val id: String,
    val sourceUrl: String,
    val finalUrlHost: String?,
    val fileName: String,
    val mimeType: String?,
    val category: FileCategory,
    val totalBytes: Long?,
    val downloadedBytes: Long,
    val status: DownloadStatus,
    val resourceType: ResourceType,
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
    val progressFraction: Float?
        get() = if (totalBytes != null && totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else null

    val remainingBytes: Long?
        get() = totalBytes?.let { (it - downloadedBytes).coerceAtLeast(0L) }
}
