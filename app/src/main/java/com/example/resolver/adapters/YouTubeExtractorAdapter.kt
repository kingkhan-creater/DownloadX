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
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.StreamInfo

/**
 * YouTube stream extractor powered by NewPipeExtractor.
 * Extracts direct progressive (video+audio) and audio-only streams into MediaRendition options.
 */
class YouTubeExtractorAdapter(
    private val client: OkHttpClient = NetworkSecurityConfig.createAnalysisClient()
) {
    fun matches(url: String): Boolean {
        val host = url.toHttpUrlOrNull()?.host?.lowercase() ?: return false
        return host == "youtu.be" ||
            host == "youtube.com" ||
            host == "www.youtube.com" ||
            host == "m.youtube.com" ||
            host == "music.youtube.com"
    }

    fun analyze(url: String): AnalysisResult {
        ensureInitialized()
        return try {
            val info = StreamInfo.getInfo(ServiceList.YouTube, url)
            val duration = info.duration.takeIf { it > 0 }?.toDouble()
            val safeTitle = FilenameSanitizer.sanitize(info.name.ifBlank { "youtube_video" })

            val progressiveRenditions = info.videoStreams
                .filter { it.isUrl && it.content.isNotBlank() }
                .sortedByDescending { it.resolution.filter(Char::isDigit).toIntOrNull() ?: 0 }
                .mapIndexed { idx, stream ->
                    val format = stream.format
                    val ext = format?.suffix ?: "mp4"
                    val res = stream.resolution.ifBlank { "video" }
                    MediaRendition(
                        id = "yt_prog_${idx}_${stream.itag}",
                        label = "$res (${ext.uppercase()})",
                        url = stream.content,
                        resolution = stream.resolution.takeIf { it.isNotBlank() },
                        codecs = stream.codec,
                        mimeType = format?.mimeType ?: "video/mp4",
                        isAudioOnly = false,
                        durationSeconds = duration
                    )
                }

            val audioRenditions = info.audioStreams
                .filter { it.isUrl && it.content.isNotBlank() }
                .sortedByDescending { it.averageBitrate }
                .mapIndexed { idx, stream ->
                    val format = stream.format
                    val ext = format?.suffix ?: "m4a"
                    val kbps = stream.averageBitrate.takeIf { it > 0 }?.let { "${it}kbps" } ?: "audio"
                    MediaRendition(
                        id = "yt_audio_${idx}_${stream.itag}",
                        label = "Audio $kbps (${ext.uppercase()})",
                        url = stream.content,
                        bandwidthBps = stream.averageBitrate.takeIf { it > 0 }?.let { it * 1000L },
                        codecs = stream.codec,
                        mimeType = format?.mimeType ?: "audio/mp4",
                        isAudioOnly = true,
                        durationSeconds = duration
                    )
                }

            val bestM4aAudioUrl = info.audioStreams
                .filter { it.isUrl && it.content.isNotBlank() && it.format?.suffix.equals("m4a", ignoreCase = true) }
                .maxByOrNull { it.averageBitrate }
                ?.content

            val adaptiveMp4Renditions = if (bestM4aAudioUrl != null) {
                info.videoOnlyStreams
                    .filter { it.isUrl && it.content.isNotBlank() && it.format?.suffix.equals("mp4", ignoreCase = true) }
                    .sortedByDescending { it.resolution.filter(Char::isDigit).toIntOrNull() ?: 0 }
                    .distinctBy { it.resolution }
                    .mapIndexed { idx, stream ->
                        val res = stream.resolution.ifBlank { "video" }
                        MediaRendition(
                            id = "yt_hd_${idx}_${stream.itag}",
                            label = "$res (MP4 + Audio)",
                            url = stream.content,
                            resolution = stream.resolution.takeIf { it.isNotBlank() },
                            codecs = stream.codec,
                            mimeType = "video/mp4",
                            isAudioOnly = false,
                            durationSeconds = duration,
                            companionAudioUrl = bestM4aAudioUrl
                        )
                    }
            } else {
                emptyList()
            }

            val allRenditions = (adaptiveMp4Renditions + progressiveRenditions + audioRenditions)
                .distinctBy { it.url }
            val defaultRendition = adaptiveMp4Renditions.firstOrNull()
                ?: progressiveRenditions.firstOrNull()
                ?: audioRenditions.firstOrNull()

            if (defaultRendition == null) {
                AnalysisResult(
                    originalUrl = url,
                    finalUrl = info.url ?: url,
                    finalHost = Redaction.extractSafeHost(url),
                    resourceType = ResourceType.DIRECT_FILE,
                    supportStatus = SupportStatus.UNSUPPORTED,
                    fileName = "$safeTitle.mp4",
                    extension = "mp4",
                    mimeType = "video/mp4",
                    category = FileCategory.VIDEO,
                    contentLengthBytes = null,
                    supportsRange = false,
                    etag = null,
                    lastModified = null,
                    pageTitle = info.name,
                    providerName = "YouTube",
                    statusReason = "No downloadable progressive or audio streams found for this YouTube video.",
                    statusReasonUr = "Is YouTube video ke liye koi direct download stream nahi mili.",
                    errorCode = "YT_NO_STREAMS"
                )
            } else {
                val isAudio = defaultRendition.isAudioOnly
                val ext = if (isAudio) "m4a" else "mp4"
                val baseName = safeTitle.substringBeforeLast('.').ifBlank { "youtube_video" }
                AnalysisResult(
                    originalUrl = url,
                    finalUrl = defaultRendition.url,
                    finalHost = Redaction.extractSafeHost(defaultRendition.url),
                    resourceType = ResourceType.DIRECT_FILE,
                    supportStatus = SupportStatus.SUPPORTED_DIRECT,
                    fileName = "$baseName.$ext",
                    extension = ext,
                    mimeType = defaultRendition.mimeType ?: if (isAudio) "audio/mp4" else "video/mp4",
                    category = if (isAudio) FileCategory.AUDIO else FileCategory.VIDEO,
                    contentLengthBytes = null,
                    supportsRange = true,
                    etag = null,
                    lastModified = null,
                    durationSeconds = duration,
                    resolution = defaultRendition.resolution,
                    providerName = "YouTube",
                    renditions = allRenditions,
                    pageTitle = info.name,
                    statusReason = "Extracted ${allRenditions.size} YouTube stream option(s) via NewPipeExtractor.",
                    statusReasonUr = "NewPipeExtractor se ${allRenditions.size} YouTube quality options mil gayi hain."
                )
            }
        } catch (e: Exception) {
            AnalysisResult(
                originalUrl = url,
                finalUrl = url,
                finalHost = Redaction.extractSafeHost(url),
                resourceType = ResourceType.UNKNOWN,
                supportStatus = SupportStatus.ERROR,
                fileName = "YouTube error",
                extension = null,
                mimeType = null,
                category = FileCategory.VIDEO,
                contentLengthBytes = null,
                supportsRange = false,
                etag = null,
                lastModified = null,
                providerName = "YouTube",
                statusReason = "YouTube extraction failed: ${e.message ?: "Unknown error"}",
                statusReasonUr = "YouTube extraction fail ho gayi: ${e.message ?: "Unknown error"}",
                errorCode = "YT_EXTRACTION_FAILED"
            )
        }
    }

    private fun ensureInitialized() {
        if (initialized) return
        synchronized(initLock) {
            if (!initialized) {
                NewPipe.init(OkHttpDownloader(client), Localization("en", "US"))
                initialized = true
            }
        }
    }

    private class OkHttpDownloader(private val client: OkHttpClient) : Downloader() {
        override fun execute(request: Request): Response {
            val body = request.dataToSend()?.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
            val builder = okhttp3.Request.Builder()
                .url(request.url())
                .method(request.httpMethod(), body)

            request.headers().forEach { (key, values) ->
                values.forEach { value -> builder.addHeader(key, value) }
            }

            client.newCall(builder.build()).execute().use { resp ->
                val responseBody = resp.body?.string().orEmpty()
                return Response(
                    resp.code,
                    resp.message,
                    resp.headers.toMultimap(),
                    responseBody,
                    resp.request.url.toString()
                )
            }
        }
    }

    companion object {
        private val initLock = Any()

        @Volatile
        private var initialized = false
    }
}
