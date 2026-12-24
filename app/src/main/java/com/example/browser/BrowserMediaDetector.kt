package com.example.browser

import com.example.download.FilenameSanitizer
import com.example.resolver.UrlValidator
import com.example.resolver.ValidationResult
import com.example.security.Redaction
import java.util.Locale

data class DetectedBrowserMedia(
    val url: String,
    val fileName: String,
    val host: String,
    val mimeType: String?,
    val kindLabel: String,
    val isStream: Boolean,
    val detectedAt: Long = System.currentTimeMillis()
)

/**
 * Passive URL detector for the built-in browser.
 * Inspects ordinary HTTP/HTTPS requests made by the page the user is viewing
 * (similar to 1DM/ADM browser download detection) without blocking, modifying,
 * injecting scripts, or extracting protected DRM keys.
 *
 * Skips individual segment chunks (.ts, .m4s, .cmfv) so users see clean
 * master/media playlists (.m3u8, .mpd) or full downloadable files instead of spam.
 */
object BrowserMediaDetector {
    private val streamExtensions = setOf("m3u8", "mpd")
    private val videoExtensions = setOf("mp4", "m4v", "webm", "mkv", "mov", "avi", "flv", "3gp")
    private val audioExtensions = setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav")
    private val fileExtensions = setOf("pdf", "zip", "rar", "7z", "tar", "gz", "apk", "epub", "torrent")
    private val ignoredChunkExtensions = setOf("ts", "m4s", "cmfv", "cmfa", "key", "vtt", "srt", "js", "css", "png", "jpg", "jpeg", "webp", "gif", "svg", "woff", "woff2", "ico", "json")

    private val adOrNoiseHostHints = listOf(
        "doubleclick.net", "googlesyndication.com", "google-analytics.com",
        "googletagmanager.com", "facebook.com/tr", "ads."
    )

    fun inspectRequestUrl(
        rawUrl: String?,
        acceptHeader: String? = null,
        urlValidator: UrlValidator = UrlValidator()
    ): DetectedBrowserMedia? {
        if (rawUrl.isNullOrBlank()) return null
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)) return null
        if (urlValidator.validate(trimmed) !is ValidationResult.ValidHttp) return null

        val lowerNoQuery = Redaction.stripQuery(trimmed).lowercase(Locale.US)
        if (adOrNoiseHostHints.any { lowerNoQuery.contains(it) }) return null

        val ext = lowerNoQuery.substringAfterLast('/', "")
            .substringAfterLast('.', "")
            .takeIf { lowerNoQuery.substringAfterLast('/', "").contains('.') }
            .orEmpty()

        if (ext in ignoredChunkExtensions) return null

        val acceptLower = acceptHeader?.lowercase(Locale.US).orEmpty()
        val lowerQuery = trimmed.lowercase(Locale.US)
        val hasQueryHint = lowerQuery.contains("mime=video") || lowerQuery.contains("mime=audio")

        val match = when {
            ext in streamExtensions -> Pair(
                if (ext == "m3u8") "application/vnd.apple.mpegurl" else "application/dash+xml",
                if (ext == "m3u8") "HLS Stream" else "DASH Stream"
            )
            ext in videoExtensions -> Pair(videoMime(ext), "Video")
            ext in audioExtensions -> Pair(audioMime(ext), "Audio")
            ext in fileExtensions -> Pair(fileMime(ext), ext.uppercase(Locale.US))
            acceptLower.startsWith("video/") -> Pair(acceptLower.substringBefore(';'), "Video")
            acceptLower.startsWith("audio/") -> Pair(acceptLower.substringBefore(';'), "Audio")
            hasQueryHint -> Pair(if (lowerQuery.contains("mime=audio")) "audio/mp4" else "video/mp4", if (lowerQuery.contains("mime=audio")) "Audio" else "Video")
            else -> return null
        }

        val host = Redaction.extractSafeHost(trimmed) ?: "unknown"
        val fallbackExt = when (match.second) {
            "HLS Stream" -> "m3u8"
            "DASH Stream" -> "mpd"
            "Audio" -> "mp3"
            "Video" -> "mp4"
            else -> "bin"
        }
        val fileName = FilenameSanitizer.extractFilenameFromUrl(trimmed)
            ?.takeIf { it.contains('.') }
            ?: "detected_${host.substringBefore('.')}_${trimmed.hashCode().ushr(1).toString(16).take(5)}.$fallbackExt"

        return DetectedBrowserMedia(
            url = trimmed,
            fileName = fileName,
            host = host,
            mimeType = match.first,
            kindLabel = match.second,
            isStream = ext in streamExtensions
        )
    }

    private fun videoMime(ext: String): String = when (ext) {
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        else -> "video/mp4"
    }

    private fun audioMime(ext: String): String = when (ext) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "ogg", "opus" -> "audio/ogg"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        else -> "audio/*"
    }

    private fun fileMime(ext: String): String = when (ext) {
        "pdf" -> "application/pdf"
        "zip" -> "application/zip"
        "rar" -> "application/x-rar-compressed"
        "7z" -> "application/x-7z-compressed"
        "apk" -> "application/vnd.android.package-archive"
        "torrent" -> "application/x-bittorrent"
        else -> "application/octet-stream"
    }
}
