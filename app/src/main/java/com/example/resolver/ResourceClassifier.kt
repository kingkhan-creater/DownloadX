package com.example.resolver

import com.example.domain.model.FileCategory
import com.example.domain.model.ResourceType
import com.example.download.FilenameSanitizer
import java.util.Locale

object ResourceClassifier {
    private val videoExtensions = setOf("mp4", "mkv", "webm", "avi", "mov", "flv", "3gp", "ts", "m4v")
    private val audioExtensions = setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "wma")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic")
    private val docExtensions = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "epub", "rtf")
    private val archiveExtensions = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")

    fun classifyMimeAndExtension(
        finalUrl: String,
        contentType: String?,
        contentDisposition: String?,
        bodyPreview: String? = null
    ): Triple<ResourceType, String, FileCategory> {
        val cleanMime = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        val headerName = FilenameSanitizer.parseContentDispositionFilename(contentDisposition)
        val urlName = FilenameSanitizer.extractFilenameFromUrl(finalUrl)
        val candidateName = headerName ?: urlName ?: inferFallbackName(cleanMime)
        val ext = candidateName.substringAfterLast('.', "").lowercase(Locale.US).takeIf {
            it.isNotEmpty() && candidateName.contains('.')
        }

        val isAttachment = contentDisposition?.contains("attachment", ignoreCase = true) == true
        val looksLikeHls = cleanMime in setOf("application/vnd.apple.mpegurl", "application/x-mpegurl", "audio/mpegurl") ||
            ext == "m3u8" ||
            (bodyPreview?.trimStart()?.startsWith("#EXTM3U") == true)
        val looksLikeDash = cleanMime == "application/dash+xml" ||
            ext == "mpd" ||
            (bodyPreview?.contains("<MPD", ignoreCase = true) == true)
        val looksLikeTorrent = cleanMime == "application/x-bittorrent" || ext == "torrent"

        val type = when {
            finalUrl.startsWith("magnet:", ignoreCase = true) -> ResourceType.TORRENT
            looksLikeTorrent -> ResourceType.DIRECT_FILE // .torrent file itself downloads cleanly as a file
            looksLikeHls -> ResourceType.HLS
            looksLikeDash -> ResourceType.DASH
            isAttachment -> ResourceType.DIRECT_FILE
            cleanMime.startsWith("text/html") || cleanMime == "application/xhtml+xml" -> ResourceType.WEBPAGE
            cleanMime.startsWith("video/") || cleanMime.startsWith("audio/") ||
                cleanMime.startsWith("image/") || cleanMime == "application/pdf" ||
                cleanMime == "application/vnd.android.package-archive" ||
                cleanMime == "application/octet-stream" ||
                cleanMime.startsWith("application/zip") ||
                cleanMime.startsWith("application/x-") ||
                cleanMime.startsWith("text/plain") && ext != null -> ResourceType.DIRECT_FILE
            ext != null && (ext in videoExtensions || ext in audioExtensions || ext in imageExtensions ||
                ext in docExtensions || ext in archiveExtensions || ext == "apk" || ext == "bin") ->
                ResourceType.DIRECT_FILE
            bodyPreview?.trimStart()?.startsWith("<!DOCTYPE html", ignoreCase = true) == true ||
                bodyPreview?.trimStart()?.startsWith("<html", ignoreCase = true) == true -> ResourceType.WEBPAGE
            else -> ResourceType.UNKNOWN
        }

        val finalName = if (type == ResourceType.HLS && ext == null) {
            FilenameSanitizer.sanitize("${candidateName.substringBeforeLast('.')}.m3u8")
        } else if (type == ResourceType.DASH && ext == null) {
            FilenameSanitizer.sanitize("${candidateName.substringBeforeLast('.')}.mpd")
        } else {
            FilenameSanitizer.sanitize(candidateName)
        }

        val category = categorize(finalName, cleanMime, type)
        return Triple(type, finalName, category)
    }

    fun categorize(fileName: String, mimeType: String?, resourceType: ResourceType = ResourceType.UNKNOWN): FileCategory {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        return when {
            resourceType == ResourceType.TORRENT || ext == "torrent" || mime == "application/x-bittorrent" -> FileCategory.TORRENTS
            ext == "apk" || mime == "application/vnd.android.package-archive" -> FileCategory.APK
            resourceType == ResourceType.HLS || resourceType == ResourceType.DASH ||
                ext in videoExtensions || mime.startsWith("video/") -> FileCategory.VIDEO
            ext in audioExtensions || mime.startsWith("audio/") -> FileCategory.AUDIO
            ext in imageExtensions || mime.startsWith("image/") -> FileCategory.IMAGES
            ext in docExtensions || mime == "application/pdf" || mime.startsWith("text/") -> FileCategory.DOCUMENTS
            ext in archiveExtensions || mime.contains("zip") || mime.contains("tar") || mime.contains("rar") -> FileCategory.ARCHIVES
            else -> FileCategory.OTHER
        }
    }

    private fun inferFallbackName(mime: String): String = when {
        mime == "application/pdf" -> "document.pdf"
        mime == "application/vnd.android.package-archive" -> "app.apk"
        mime == "video/mp4" -> "video.mp4"
        mime == "video/webm" -> "video.webm"
        mime == "audio/mpeg" -> "audio.mp3"
        mime == "audio/mp4" -> "audio.m4a"
        mime == "image/jpeg" -> "image.jpg"
        mime == "image/png" -> "image.png"
        mime == "application/zip" -> "archive.zip"
        mime == "application/x-bittorrent" -> "file.torrent"
        mime == "application/vnd.apple.mpegurl" || mime == "application/x-mpegurl" -> "stream.m3u8"
        mime == "application/dash+xml" -> "stream.mpd"
        else -> "download.bin"
    }
}
