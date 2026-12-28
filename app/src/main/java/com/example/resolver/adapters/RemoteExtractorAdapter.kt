package com.example.resolver.adapters

import com.example.domain.model.FileCategory
import com.example.domain.model.ResourceType
import com.example.download.FilenameSanitizer
import com.example.resolver.AnalysisResult
import com.example.resolver.MediaRendition
import com.example.resolver.SupportStatus
import com.example.security.NetworkSecurityConfig
import com.example.security.Redaction
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Calls the hosted Render yt-dlp extractor service to resolve video/audio URLs
 * from supported webpages (TikTok, Instagram, Facebook, X/Twitter, YouTube fallback, etc.).
 */
class RemoteExtractorAdapter(
    private val baseUrl: String = DEFAULT_EXTRACTOR_BASE_URL,
    private val client: OkHttpClient = NetworkSecurityConfig.createAnalysisClient()
        .newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
) {
    fun shouldAttempt(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        val host = parsed.host.lowercase()
        if (host == "localhost" || host == "127.0.0.1" || host == "::1") return false
        if (host.startsWith("192.168.") || host.startsWith("10.")) return false
        return parsed.scheme == "http" || parsed.scheme == "https"
    }

    fun extract(url: String): AnalysisResult? {
        if (!shouldAttempt(url)) return null
        val endpoint = "$baseUrl/extract".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("url", url)
            ?.build()
            ?: return null

        return runCatching {
            val req = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null
                parseResponse(url, body)
            }
        }.getOrNull()
    }

    private fun parseResponse(originalUrl: String, jsonText: String): AnalysisResult? {
        val root = JSONObject(jsonText)
        val title = root.optString("title", "video").ifBlank { "video" }
        val duration = root.optDouble("duration", -1.0).takeIf { it > 0.0 }
        val extractorName = root.optString("extractor", "Remote Extractor").ifBlank { "Remote Extractor" }
        val formatsArray = root.optJSONArray("formats") ?: return null

        val progressive = mutableListOf<MediaRendition>()
        val videoOnlyMp4 = mutableListOf<MediaRendition>()
        val audioOnly = mutableListOf<MediaRendition>()
        var bestM4aAudioUrl: String? = null
        var bestM4aTbr = -1.0

        for (i in 0 until formatsArray.length()) {
            val obj = formatsArray.optJSONObject(i) ?: continue
            val directUrl = obj.optString("url", "")
            if (directUrl.isBlank()) continue
            val hasVideo = obj.optBoolean("has_video", false)
            val hasAudio = obj.optBoolean("has_audio", false)
            val ext = obj.optString("ext", "mp4").ifBlank { "mp4" }
            val res = obj.optString("resolution", "").takeIf { it.isNotBlank() && it != "null" }
            val formatId = obj.optString("format_id", i.toString())
            val tbr = obj.optDouble("tbr", -1.0)

            if (hasVideo && hasAudio) {
                progressive += MediaRendition(
                    id = "remote_prog_${i}_$formatId",
                    label = "${res ?: "Video"} (${ext.uppercase()})",
                    url = directUrl,
                    resolution = res,
                    mimeType = mimeForExt(ext, isAudio = false),
                    isAudioOnly = false,
                    durationSeconds = duration
                )
            } else if (hasVideo && !hasAudio && ext.equals("mp4", ignoreCase = true)) {
                videoOnlyMp4 += MediaRendition(
                    id = "remote_vonly_${i}_$formatId",
                    label = "${res ?: "HD Video"} (MP4 + Audio)",
                    url = directUrl,
                    resolution = res,
                    mimeType = "video/mp4",
                    isAudioOnly = false,
                    durationSeconds = duration
                )
            } else if (hasAudio && !hasVideo) {
                if (ext.equals("m4a", ignoreCase = true) && tbr > bestM4aTbr) {
                    bestM4aTbr = tbr
                    bestM4aAudioUrl = directUrl
                }
                val tbrInt = tbr.takeIf { it > 0.0 }?.toInt()
                audioOnly += MediaRendition(
                    id = "remote_audio_${i}_$formatId",
                    label = "Audio ${tbrInt?.let { "${it}kbps" } ?: ""} (${ext.uppercase()})".trim(),
                    url = directUrl,
                    mimeType = mimeForExt(ext, isAudio = true),
                    isAudioOnly = true,
                    durationSeconds = duration
                )
            }
        }

        val adaptiveMp4 = if (bestM4aAudioUrl != null) {
            videoOnlyMp4
                .sortedByDescending { it.resolution?.filter(Char::isDigit)?.toIntOrNull() ?: 0 }
                .distinctBy { it.resolution }
                .map { it.copy(companionAudioUrl = bestM4aAudioUrl) }
        } else {
            emptyList()
        }

        val sortedProg = progressive.sortedByDescending {
            it.resolution?.filter(Char::isDigit)?.toIntOrNull() ?: 0
        }
        val allRenditions = (adaptiveMp4 + sortedProg + audioOnly).distinctBy { it.url }
        val primary = adaptiveMp4.firstOrNull() ?: sortedProg.firstOrNull() ?: audioOnly.firstOrNull() ?: return null

        val ext = if (primary.isAudioOnly) "m4a" else "mp4"
        val safeBase = FilenameSanitizer.sanitize(title).substringBeforeLast('.').ifBlank { "video" }

        return AnalysisResult(
            originalUrl = originalUrl,
            finalUrl = primary.url,
            finalHost = Redaction.extractSafeHost(primary.url),
            resourceType = ResourceType.DIRECT_FILE,
            supportStatus = SupportStatus.SUPPORTED_DIRECT,
            fileName = "$safeBase.$ext",
            extension = ext,
            mimeType = primary.mimeType,
            category = if (primary.isAudioOnly) FileCategory.AUDIO else FileCategory.VIDEO,
            contentLengthBytes = null,
            supportsRange = true,
            etag = null,
            lastModified = null,
            durationSeconds = duration,
            resolution = primary.resolution,
            providerName = extractorName,
            renditions = allRenditions,
            pageTitle = title,
            statusReason = "Extracted ${allRenditions.size} stream option(s) via DownloadX Render Extractor.",
            statusReasonUr = "Render Extractor se ${allRenditions.size} quality options mil gayi hain."
        )
    }

    private fun mimeForExt(ext: String, isAudio: Boolean): String = when (ext.lowercase()) {
        "webm" -> if (isAudio) "audio/webm" else "video/webm"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "m3u8" -> "application/vnd.apple.mpegurl"
        else -> if (isAudio) "audio/mp4" else "video/mp4"
    }

    companion object {
        const val DEFAULT_EXTRACTOR_BASE_URL = "https://downloadx-14b1.onrender.com"
    }
}
