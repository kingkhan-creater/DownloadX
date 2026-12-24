package com.example.download

import com.example.resolver.UrlValidator
import com.example.resolver.ValidationResult
import com.example.security.NetworkSecurityConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

data class DownloadProgressUpdate(
    val downloadedBytes: Long,
    val totalBytes: Long?,
    val speedBytesPerSec: Long,
    val supportsRange: Boolean,
    val etag: String?,
    val lastModified: String?
)

sealed class EngineOutcome {
    data class Completed(
        val file: File,
        val totalBytes: Long,
        val etag: String?,
        val lastModified: String?,
        val supportsRange: Boolean
    ) : EngineOutcome()

    data class Paused(val downloadedBytes: Long) : EngineOutcome()
    data class Canceled(val deletedPartial: Boolean) : EngineOutcome()
    data class Failed(val errorCode: String, val safeMessage: String) : EngineOutcome()
}

interface DownloadEngine {
    suspend fun execute(
        url: String,
        tempFile: File,
        supportsRangeHint: Boolean,
        etagHint: String?,
        lastModifiedHint: String?,
        speedLimiter: SpeedLimiter,
        shouldPause: () -> Boolean,
        shouldCancel: () -> Boolean,
        sessionHeaders: com.example.security.RequestSessionHeaders? = null,
        onProgress: suspend (DownloadProgressUpdate) -> Unit
    ): EngineOutcome
}

/**
 * Streaming HTTP/HTTPS download engine backed by OkHttp.
 * - Never loads whole files into memory.
 * - Checks SSRF on every redirect target.
 * - Verifies HTTP 206 + Content-Range + ETag before appending.
 * - Applies real token-bucket throttling via SpeedLimiter.
 */
class HttpDownloadEngine(
    private val client: OkHttpClient = NetworkSecurityConfig.createDownloadClient(),
    private val urlValidator: UrlValidator = UrlValidator(),
    private val maxRedirects: Int = 8
) : DownloadEngine {

    override suspend fun execute(
        url: String,
        tempFile: File,
        supportsRangeHint: Boolean,
        etagHint: String?,
        lastModifiedHint: String?,
        speedLimiter: SpeedLimiter,
        shouldPause: () -> Boolean,
        shouldCancel: () -> Boolean,
        sessionHeaders: com.example.security.RequestSessionHeaders?,
        onProgress: suspend (DownloadProgressUpdate) -> Unit
    ): EngineOutcome {
        tempFile.parentFile?.mkdirs()

        val resumePlan = ResumeManager.buildPlan(tempFile, supportsRangeHint, etagHint, lastModifiedHint)
        var currentUrl = url
        var redirects = 0
        val visited = mutableSetOf<String>()

        try {
            while (true) {
                if (shouldCancel()) {
                    tempFile.delete()
                    return EngineOutcome.Canceled(deletedPartial = true)
                }
                if (shouldPause()) {
                    return EngineOutcome.Paused(tempFile.length())
                }

                val validation = urlValidator.validate(currentUrl)
                if (validation !is ValidationResult.ValidHttp) {
                    val reason = (validation as? ValidationResult.Invalid)?.reason ?: "Invalid URL"
                    return EngineOutcome.Failed("INVALID_URL", reason)
                }
                val dnsCheck = urlValidator.validateResolvedAddresses(validation.host)
                if (dnsCheck is ValidationResult.Invalid) {
                    return EngineOutcome.Failed(dnsCheck.errorCode, dnsCheck.reason)
                }
                if (!visited.add(validation.normalizedUrl)) {
                    return EngineOutcome.Failed("REDIRECT_LOOP", "Redirect loop detected.")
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

                if (resumePlan.canAttemptResume && redirects == 0) {
                    reqBuilder.header("Range", "bytes=${resumePlan.startByte}-")
                    resumePlan.ifRangeValidator?.let { reqBuilder.header("If-Range", it) }
                }

                val call = client.newCall(reqBuilder.build())
                val response = call.execute()
                response.use { resp ->
                    if (resp.code in setOf(301, 302, 303, 307, 308)) {
                        val loc = resp.header("Location")
                            ?: return EngineOutcome.Failed("REDIRECT_ERROR", "Redirect missing Location header.")
                        if (redirects >= maxRedirects) {
                            return EngineOutcome.Failed("REDIRECT_LIMIT", "Too many redirects.")
                        }
                        currentUrl = resp.request.url.resolve(loc)?.toString()
                            ?: return EngineOutcome.Failed("REDIRECT_ERROR", "Invalid redirect target.")
                        redirects++
                        return@use
                    }

                    if (resp.code == 416) {
                        // Range not satisfiable — restart cleanly
                        tempFile.delete()
                        return execute(
                            url = currentUrl,
                            tempFile = tempFile,
                            supportsRangeHint = false,
                            etagHint = null,
                            lastModifiedHint = null,
                            speedLimiter = speedLimiter,
                            shouldPause = shouldPause,
                            shouldCancel = shouldCancel,
                            onProgress = onProgress
                        )
                    }

                    if (resp.code == 401 || resp.code == 403) {
                        return EngineOutcome.Failed(
                            "HTTP_${resp.code}",
                            "Server denied access (HTTP ${resp.code}). Sign-in or a fresh link may be required."
                        )
                    }

                    if (resp.code !in 200..299) {
                        return EngineOutcome.Failed(
                            "HTTP_${resp.code}",
                            "Server returned HTTP ${resp.code}."
                        )
                    }

                    val body = resp.body ?: return EngineOutcome.Failed("EMPTY_BODY", "Server returned an empty response.")
                    val responseEtag = resp.header("ETag")
                    val responseLastMod = resp.header("Last-Modified")
                    val supportsRange = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true ||
                        resp.code == 206

                    val append = resumePlan.canAttemptResume && ResumeManager.isSafeToAppend(
                        responseCode = resp.code,
                        expectedStartByte = resumePlan.startByte,
                        contentRangeHeader = resp.header("Content-Range"),
                        expectedEtag = etagHint,
                        responseEtag = responseEtag
                    )

                    if (!append && tempFile.exists() && resumePlan.canAttemptResume) {
                        // Server did not honor safe Range resume; restart cleanly rather than corrupting file.
                        tempFile.delete()
                    }

                    var downloadedBytes = if (append) resumePlan.startByte else 0L
                    val totalBytes: Long? = if (append) {
                        ResumeManager.parseContentRange(resp.header("Content-Range"))?.second
                    } else {
                        resp.header("Content-Length")?.toLongOrNull()?.takeIf { it >= 0L }
                    }

                    val availableSpace = tempFile.parentFile?.usableSpace ?: Long.MAX_VALUE
                    val needed = totalBytes?.let { (it - downloadedBytes).coerceAtLeast(0L) } ?: 0L
                    if (totalBytes != null && needed > availableSpace) {
                        return EngineOutcome.Failed(
                            "INSUFFICIENT_STORAGE",
                            "Not enough storage space. Free up space or choose another folder."
                        )
                    }

                    val buffer = ByteArray(16 * 1024)
                    var lastReportTime = System.currentTimeMillis()
                    var bytesSinceReport = 0L

                    FileOutputStream(tempFile, append).use { fos ->
                        body.byteStream().use { input ->
                            while (currentCoroutineContext().isActive) {
                                if (shouldCancel()) {
                                    fos.flush()
                                    fos.close()
                                    tempFile.delete()
                                    return EngineOutcome.Canceled(deletedPartial = true)
                                }
                                if (shouldPause()) {
                                    fos.flush()
                                    return EngineOutcome.Paused(downloadedBytes)
                                }

                                val read = input.read(buffer)
                                if (read == -1) break

                                speedLimiter.acquire(read)
                                fos.write(buffer, 0, read)
                                downloadedBytes += read
                                bytesSinceReport += read

                                val now = System.currentTimeMillis()
                                val elapsed = now - lastReportTime
                                if (elapsed >= 300L) {
                                    val speed = ((bytesSinceReport * 1000L) / elapsed.coerceAtLeast(1L)).coerceAtLeast(0L)
                                    onProgress(
                                        DownloadProgressUpdate(
                                            downloadedBytes = downloadedBytes,
                                            totalBytes = totalBytes,
                                            speedBytesPerSec = speed,
                                            supportsRange = supportsRange,
                                            etag = responseEtag,
                                            lastModified = responseLastMod
                                        )
                                    )
                                    lastReportTime = now
                                    bytesSinceReport = 0L
                                }
                            }
                            fos.flush()
                        }
                    }

                    if (totalBytes != null && downloadedBytes < totalBytes) {
                        if (shouldCancel()) {
                            tempFile.delete()
                            return EngineOutcome.Canceled(deletedPartial = true)
                        }
                        if (shouldPause() || !currentCoroutineContext().isActive) {
                            return EngineOutcome.Paused(downloadedBytes)
                        }
                        return EngineOutcome.Failed(
                            "INCOMPLETE_TRANSFER",
                            "Connection closed before download finished ($downloadedBytes of $totalBytes bytes)."
                        )
                    }

                    onProgress(
                        DownloadProgressUpdate(
                            downloadedBytes = downloadedBytes,
                            totalBytes = totalBytes ?: downloadedBytes,
                            speedBytesPerSec = 0L,
                            supportsRange = supportsRange,
                            etag = responseEtag,
                            lastModified = responseLastMod
                        )
                    )
                    return EngineOutcome.Completed(
                        file = tempFile,
                        totalBytes = downloadedBytes,
                        etag = responseEtag,
                        lastModified = responseLastMod,
                        supportsRange = supportsRange
                    )
                }
            }
        } catch (ce: CancellationException) {
            if (shouldCancel()) {
                tempFile.delete()
                return EngineOutcome.Canceled(deletedPartial = true)
            }
            return EngineOutcome.Paused(tempFile.length())
        } catch (ioe: IOException) {
            return EngineOutcome.Failed(
                "NETWORK_IO",
                ioe.message?.takeIf { it.isNotBlank() } ?: "Network connection interrupted."
            )
        } catch (e: Exception) {
            return EngineOutcome.Failed(
                "DOWNLOAD_ERROR",
                e.message?.takeIf { it.isNotBlank() } ?: "Unexpected error during download."
            )
        }
    }
}
