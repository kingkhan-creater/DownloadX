package com.example.resolver

import com.example.download.FilenameSanitizer
import com.example.security.Redaction
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

/**
 * Passively extracts publicly exposed downloadable file and non-DRM media links
 * from ordinary HTML responses (OpenGraph meta tags, HTML5 video/audio/source tags,
 * JSON-LD contentUrl fields, and direct file anchors).
 *
 * Strictly does NOT execute JS, bypass logins/paywalls/DRM, or call private APIs.
 */
object PageMediaExtractor {
    private val mediaExtensions = setOf(
        "mp4", "m4v", "webm", "mkv", "mov", "avi", "flv", "3gp",
        "mp3", "m4a", "aac", "ogg", "opus", "flac", "wav",
        "m3u8", "mpd"
    )
    private val fileExtensions = setOf(
        "pdf", "zip", "rar", "7z", "tar", "gz", "apk", "epub", "docx", "xlsx", "pptx"
    )
    private val allDirectExtensions = mediaExtensions + fileExtensions

    private val metaRegex = Regex(
        """<meta[^>]+(?:property|name)=["'](og:video(?::url|:secure_url)?|og:audio(?::url|:secure_url)?|twitter:player:stream)["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val metaReversedRegex = Regex(
        """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["'](og:video(?::url|:secure_url)?|og:audio(?::url|:secure_url)?|twitter:player:stream)["']""",
        RegexOption.IGNORE_CASE
    )
    private val htmlMediaTagRegex = Regex(
        """<(?:video|audio|source)[^>]+src=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val jsonLdUrlRegex = Regex(
        """"contentUrl"\s*:\s*"([^"]+)"""",
        RegexOption.IGNORE_CASE
    )
    private val anchorHrefRegex = Regex(
        """<a[^>]+href=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )

    fun extract(
        pageUrl: String,
        html: String?,
        urlValidator: UrlValidator = UrlValidator()
    ): List<MediaRendition> {
        if (html.isNullOrBlank()) return emptyList()
        val baseUrl = pageUrl.toHttpUrlOrNull()
        val seen = linkedSetOf<String>()
        val results = mutableListOf<MediaRendition>()

        fun addCandidate(raw: String, sourceLabel: String, requireKnownExt: Boolean) {
            val cleaned = raw
                .replace("&amp;", "&")
                .replace("\\/", "/")
                .trim()
            if (cleaned.isEmpty() ||
                cleaned.startsWith("javascript:", true) ||
                cleaned.startsWith("data:", true) ||
                cleaned.startsWith("blob:", true) ||
                cleaned.startsWith("#")
            ) return

            val resolved = if (cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true)) {
                cleaned
            } else {
                baseUrl?.resolve(cleaned)?.toString() ?: return
            }

            if (urlValidator.validate(resolved) !is ValidationResult.ValidHttp) return

            val pathExt = resolved.substringBefore('?').substringBefore('#')
                .substringAfterLast('.', "")
                .lowercase(Locale.US)
            val hasKnownExt = pathExt in allDirectExtensions
            if (requireKnownExt && !hasKnownExt) return

            val dedupeKey = Redaction.stripQuery(resolved)
            if (!seen.add(dedupeKey)) return

            val guessedName = FilenameSanitizer.extractFilenameFromUrl(resolved) ?: "media.$pathExt"
            val isAudio = pathExt in setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav")
            val mime = guessMimeFromExt(pathExt)
            val badge = when {
                pathExt == "m3u8" -> "HLS Stream"
                pathExt == "mpd" -> "DASH Stream"
                isAudio -> "Audio"
                pathExt in mediaExtensions -> "Video"
                pathExt in fileExtensions -> pathExt.uppercase(Locale.US)
                else -> sourceLabel
            }

            results.add(
                MediaRendition(
                    id = "html_${results.size}",
                    label = "$guessedName ($badge)",
                    url = resolved,
                    mimeType = mime,
                    isAudioOnly = isAudio,
                    isDrmProtected = false
                )
            )
        }

        metaRegex.findAll(html).forEach { m ->
            addCandidate(m.groupValues[2], m.groupValues[1], requireKnownExt = false)
        }
        metaReversedRegex.findAll(html).forEach { m ->
            addCandidate(m.groupValues[1], m.groupValues[2], requireKnownExt = false)
        }
        htmlMediaTagRegex.findAll(html).forEach { m ->
            addCandidate(m.groupValues[1], "HTML5 Media", requireKnownExt = false)
        }
        jsonLdUrlRegex.findAll(html).forEach { m ->
            addCandidate(m.groupValues[1], "JSON-LD Media", requireKnownExt = true)
        }
        anchorHrefRegex.findAll(html).forEach { m ->
            addCandidate(m.groupValues[1], "Direct File", requireKnownExt = true)
        }

        return results.take(25)
    }

    private fun guessMimeFromExt(ext: String): String? = when (ext) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "avi" -> "video/x-msvideo"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "ogg", "opus" -> "audio/ogg"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "m3u8" -> "application/vnd.apple.mpegurl"
        "mpd" -> "application/dash+xml"
        "pdf" -> "application/pdf"
        "zip" -> "application/zip"
        "rar" -> "application/x-rar-compressed"
        "7z" -> "application/x-7z-compressed"
        "apk" -> "application/vnd.android.package-archive"
        else -> null
    }
}
