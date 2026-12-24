package com.example.resolver.stream

import com.example.download.DownloadProgressUpdate
import com.example.download.EngineOutcome
import com.example.download.SpeedLimiter
import com.example.resolver.UrlValidator
import com.example.resolver.ValidationResult
import com.example.security.NetworkSecurityConfig
import com.example.security.RequestSessionHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

/**
 * Downloads authorized, non-DRM HLS (.m3u8) media playlists segment by segment
 * and concatenates them atomically into the destination temp file.
 * Strictly refuses encrypted/DRM playlists.
 */
class StreamDownloadCoordinator(
    private val client: OkHttpClient = NetworkSecurityConfig.createDownloadClient(),
    private val urlValidator: UrlValidator = UrlValidator()
) {
    suspend fun downloadHls(
        playlistUrl: String,
        outputFile: File,
        speedLimiter: SpeedLimiter,
        shouldPause: () -> Boolean,
        shouldCancel: () -> Boolean,
        onProgress: suspend (DownloadProgressUpdate) -> Unit,
        sessionHeaders: RequestSessionHeaders? = null
    ): EngineOutcome {
        return try {
            val playlistText = fetchText(playlistUrl, sessionHeaders)
                ?: return EngineOutcome.Failed("HLS_FETCH_FAILED", "Could not fetch HLS playlist.")
            val parsed = HlsParser.parse(playlistUrl, playlistText)
            if (parsed.isDrmProtected) {
                return EngineOutcome.Failed(
                    "DRM_PROTECTED",
                    parsed.drmReason ?: "This HLS stream is DRM-protected and cannot be downloaded."
                )
            }
            val segments = if (parsed.isMaster) {
                val firstVariant = parsed.renditions.firstOrNull { !it.isDrmProtected }
                    ?: return EngineOutcome.Failed("HLS_NO_RENDITIONS", "No downloadable HLS variant found.")
                val variantText = fetchText(firstVariant.url, sessionHeaders)
                    ?: return EngineOutcome.Failed("HLS_FETCH_FAILED", "Could not fetch HLS variant playlist.")
                val variantParsed = HlsParser.parse(firstVariant.url, variantText)
                if (variantParsed.isDrmProtected) {
                    return EngineOutcome.Failed("DRM_PROTECTED", "This HLS variant is encrypted/DRM-protected.")
                }
                variantParsed.segmentUrls
            } else {
                parsed.segmentUrls
            }

            if (segments.isEmpty()) {
                return EngineOutcome.Failed("HLS_EMPTY", "No media segments found in HLS playlist.")
            }

            outputFile.parentFile?.mkdirs()
            val segmentDir = File(outputFile.parentFile, "${outputFile.name}.segments").apply { mkdirs() }
            var totalBytes = 0L
            val buffer = ByteArray(16 * 1024)
            var lastReport = System.currentTimeMillis()
            var bytesSinceReport = 0L

            FileOutputStream(outputFile, false).use { out ->
                for ((index, segUrl) in segments.withIndex()) {
                    if (!currentCoroutineContext().isActive || shouldPause()) {
                        out.flush()
                        return EngineOutcome.Paused(totalBytes)
                    }
                    if (shouldCancel()) {
                        out.close()
                        outputFile.delete()
                        segmentDir.deleteRecursively()
                        return EngineOutcome.Canceled(deletedPartial = true)
                    }

                    val validation = urlValidator.validate(segUrl)
                    if (validation !is ValidationResult.ValidHttp) {
                        return EngineOutcome.Failed("SSRF_BLOCKED", "Blocked invalid segment URL.")
                    }
                    val dnsCheck = urlValidator.validateResolvedAddresses(validation.host)
                    if (dnsCheck is ValidationResult.Invalid) {
                        return EngineOutcome.Failed(dnsCheck.errorCode, dnsCheck.reason)
                    }

                    val reqBuilder = Request.Builder()
                        .url(validation.normalizedUrl)
                        .header("User-Agent", NetworkSecurityConfig.DEFAULT_USER_AGENT)
                        .header("Accept", "*/*")
                        .header("Accept-Language", NetworkSecurityConfig.DEFAULT_ACCEPT_LANGUAGE)
                        .get()
                    sessionHeaders?.referer?.takeIf { it.isNotBlank() }?.let {
                        reqBuilder.header("Referer", it)
                    }
                    sessionHeaders?.cookie?.takeIf { it.isNotBlank() }?.let {
                        reqBuilder.header("Cookie", it)
                    }
                    val req = reqBuilder.build()

                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            return EngineOutcome.Failed("HLS_SEG_HTTP_${resp.code}", "Segment ${index + 1} failed (HTTP ${resp.code}).")
                        }
                        val body = resp.body ?: return EngineOutcome.Failed("HLS_EMPTY_SEG", "Empty segment response.")
                        body.byteStream().use { input ->
                            while (true) {
                                if (shouldCancel()) {
                                    out.close()
                                    outputFile.delete()
                                    segmentDir.deleteRecursively()
                                    return EngineOutcome.Canceled(deletedPartial = true)
                                }
                                if (shouldPause()) {
                                    out.flush()
                                    return EngineOutcome.Paused(totalBytes)
                                }
                                val read = input.read(buffer)
                                if (read == -1) break
                                speedLimiter.acquire(read)
                                out.write(buffer, 0, read)
                                totalBytes += read
                                bytesSinceReport += read

                                val now = System.currentTimeMillis()
                                val elapsed = now - lastReport
                                if (elapsed >= 350L) {
                                    val speed = (bytesSinceReport * 1000L) / elapsed.coerceAtLeast(1L)
                                    val estimatedTotal = if (index + 1 > 0) {
                                        (totalBytes.toDouble() / (index + 1) * segments.size).toLong()
                                    } else null
                                    onProgress(
                                        DownloadProgressUpdate(
                                            downloadedBytes = totalBytes,
                                            totalBytes = estimatedTotal,
                                            speedBytesPerSec = speed,
                                            supportsRange = false,
                                            etag = null,
                                            lastModified = null
                                        )
                                    )
                                    lastReport = now
                                    bytesSinceReport = 0L
                                }
                            }
                        }
                    }
                }
                out.flush()
            }

            segmentDir.deleteRecursively()
            onProgress(
                DownloadProgressUpdate(
                    downloadedBytes = totalBytes,
                    totalBytes = totalBytes,
                    speedBytesPerSec = 0L,
                    supportsRange = false,
                    etag = null,
                    lastModified = null
                )
            )
            EngineOutcome.Completed(
                file = outputFile,
                totalBytes = totalBytes,
                etag = null,
                lastModified = null,
                supportsRange = false
            )
        } catch (_: CancellationException) {
            if (shouldCancel()) {
                outputFile.delete()
                EngineOutcome.Canceled(deletedPartial = true)
            } else {
                EngineOutcome.Paused(outputFile.length())
            }
        } catch (e: Exception) {
            EngineOutcome.Failed("HLS_ERROR", e.message ?: "Failed to download HLS stream.")
        }
    }

    private fun fetchText(url: String, sessionHeaders: RequestSessionHeaders? = null): String? {
        val validation = urlValidator.validate(url)
        if (validation !is ValidationResult.ValidHttp) return null
        if (urlValidator.validateResolvedAddresses(validation.host) is ValidationResult.Invalid) return null
        val reqBuilder = Request.Builder()
            .url(validation.normalizedUrl)
            .header("User-Agent", NetworkSecurityConfig.DEFAULT_USER_AGENT)
            .header("Accept", "*/*")
            .header("Accept-Language", NetworkSecurityConfig.DEFAULT_ACCEPT_LANGUAGE)
            .get()
        sessionHeaders?.referer?.takeIf { it.isNotBlank() }?.let {
            reqBuilder.header("Referer", it)
        }
        sessionHeaders?.cookie?.takeIf { it.isNotBlank() }?.let {
            reqBuilder.header("Cookie", it)
        }
        val req = reqBuilder.build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
            }
        }.getOrNull()
    }
}
