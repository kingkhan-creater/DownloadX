package com.example.resolver

import com.example.domain.model.FileCategory
import com.example.domain.model.ResourceType

enum class SupportStatus {
    SUPPORTED_DIRECT,
    SUPPORTED_STREAM,
    SUPPORTED_TORRENT_METADATA,
    CLOUD_REQUIRES_AUTH,
    WEBPAGE_ONLY,
    DRM_UNSUPPORTED,
    UNSUPPORTED,
    ERROR
}

data class MediaRendition(
    val id: String,
    val label: String,
    val url: String,
    val bandwidthBps: Long? = null,
    val resolution: String? = null,
    val codecs: String? = null,
    val mimeType: String? = null,
    val isAudioOnly: Boolean = false,
    val isDrmProtected: Boolean = false,
    val segmentCount: Int? = null,
    val durationSeconds: Double? = null,
    val companionAudioUrl: String? = null
)

data class AnalysisResult(
    val originalUrl: String,
    val finalUrl: String,
    val finalHost: String?,
    val resourceType: ResourceType,
    val supportStatus: SupportStatus,
    val fileName: String,
    val extension: String?,
    val mimeType: String?,
    val category: FileCategory,
    val contentLengthBytes: Long?,
    val supportsRange: Boolean,
    val etag: String?,
    val lastModified: String?,
    val durationSeconds: Double? = null,
    val resolution: String? = null,
    val providerName: String? = null,
    val statusReason: String,
    val statusReasonUr: String,
    val renditions: List<MediaRendition> = emptyList(),
    val redirectCount: Int = 0,
    val httpStatusCode: Int? = null,
    val usedGetFallback: Boolean = false,
    val pageTitle: String? = null,
    val errorCode: String? = null
) {
    val canDownloadDirectly: Boolean
        get() = supportStatus == SupportStatus.SUPPORTED_DIRECT ||
            supportStatus == SupportStatus.SUPPORTED_STREAM
}
