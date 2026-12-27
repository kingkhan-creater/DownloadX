package com.example.resolver

import com.example.domain.model.FileCategory
import com.example.domain.model.ResourceType
import com.example.download.FilenameSanitizer
import com.example.resolver.adapters.CloudProviderAdapter
import com.example.resolver.adapters.DropboxAdapter
import com.example.resolver.adapters.GoogleDriveAdapter
import com.example.resolver.adapters.OneDriveAdapter
import com.example.resolver.adapters.RemoteExtractorAdapter
import com.example.resolver.adapters.YouTubeExtractorAdapter
import com.example.resolver.stream.DashParser
import com.example.resolver.stream.HlsParser
import com.example.security.NetworkSecurityConfig
import com.example.security.Redaction
import com.example.security.RequestSessionHeaders
import com.example.torrent.TorrentParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Coordinates URL validation, redirect resolution, cloud adapter checks,
 * HLS/DASH manifest parsing, and honest classification into AnalysisResult.
 */
class LinkAnalyzer(
    private val client: OkHttpClient = NetworkSecurityConfig.createAnalysisClient(),
    private val urlValidator: UrlValidator = UrlValidator(),
    private val redirectResolver: RedirectResolver = RedirectResolver(client, urlValidator),
    private val cloudAdapters: List<CloudProviderAdapter> = listOf(
        GoogleDriveAdapter(),
        DropboxAdapter(),
        OneDriveAdapter()
    ),
    private val youTubeAdapter: YouTubeExtractorAdapter = YouTubeExtractorAdapter(client),
    private val remoteExtractorAdapter: RemoteExtractorAdapter = RemoteExtractorAdapter()
) {
    suspend fun analyze(
        rawInput: String,
        sessionHeaders: RequestSessionHeaders? = null
    ): AnalysisResult = withContext(Dispatchers.IO) {
        when (val validation = urlValidator.validate(rawInput)) {
            is ValidationResult.Invalid -> AnalysisResult(
                originalUrl = Redaction.redactUrl(rawInput),
                finalUrl = "",
                finalHost = null,
                resourceType = ResourceType.UNKNOWN,
                supportStatus = SupportStatus.ERROR,
                fileName = "Invalid link",
                extension = null,
                mimeType = null,
                category = FileCategory.OTHER,
                contentLengthBytes = null,
                supportsRange = false,
                etag = null,
                lastModified = null,
                statusReason = validation.reason,
                statusReasonUr = "Link ghalat ya unsupported hai: ${validation.reason}",
                errorCode = validation.errorCode
            )

            is ValidationResult.ValidMagnet -> {
                val meta = TorrentParser.parseMagnet(validation.normalizedUri)
                if (meta != null) {
                    AnalysisResult(
                        originalUrl = validation.normalizedUri,
                        finalUrl = validation.normalizedUri,
                        finalHost = "magnet",
                        resourceType = ResourceType.TORRENT,
                        supportStatus = SupportStatus.SUPPORTED_TORRENT_METADATA,
                        fileName = meta.name,
                        extension = "torrent",
                        mimeType = "application/x-bittorrent",
                        category = FileCategory.TORRENTS,
                        contentLengthBytes = meta.totalSizeBytes,
                        supportsRange = false,
                        etag = null,
                        lastModified = null,
                        statusReason = "Magnet metadata parsed (${meta.trackers.size} trackers). Open in Torrents tab to review files or use a native P2P client.",
                        statusReasonUr = "Magnet link parse ho gaya hai (${meta.trackers.size} trackers). Torrents section mein details dekhein."
                    )
                } else {
                    remoteExtractorAdapter.extract(url)?.let { return it }
                    AnalysisResult(
                        originalUrl = Redaction.redactUrl(rawInput),
                        finalUrl = "",
                        finalHost = "magnet",
                        resourceType = ResourceType.TORRENT,
                        supportStatus = SupportStatus.ERROR,
                        fileName = "Invalid magnet",
                        extension = null,
                        mimeType = null,
                        category = FileCategory.TORRENTS,
                        contentLengthBytes = null,
                        supportsRange = false,
                        etag = null,
                        lastModified = null,
                        statusReason = "Could not parse magnet URI.",
                        statusReasonUr = "Magnet URI parse nahi ho saka.",
                        errorCode = "INVALID_MAGNET"
                    )
                }
            }

            is ValidationResult.ValidHttp -> analyzeHttp(validation.normalizedUrl, sessionHeaders)
        }
    }

    private fun analyzeHttp(url: String, sessionHeaders: RequestSessionHeaders?): AnalysisResult {
        if (youTubeAdapter.matches(url)) {
            val ytResult = youTubeAdapter.analyze(url)
            if (ytResult.canDownloadDirectly) return ytResult
            remoteExtractorAdapter.extract(url)?.let { return it }
            return ytResult
        }

        // Check documented cloud provider adapters first
        val adapter = cloudAdapters.firstOrNull { it.matches(url) }
        if (adapter != null) {
            val cloudResult = adapter.inspect(url)
            if (cloudResult.requiresAuth || cloudResult.directCandidateUrl == null) {
                return AnalysisResult(
                    originalUrl = url,
                    finalUrl = url,
                    finalHost = Redaction.extractSafeHost(url),
                    resourceType = ResourceType.CLOUD_FILE,
                    supportStatus = SupportStatus.CLOUD_REQUIRES_AUTH,
                    fileName = FilenameSanitizer.extractFilenameFromUrl(url) ?: "${adapter.providerName} file",
                    extension = null,
                    mimeType = null,
                    category = FileCategory.OTHER,
                    contentLengthBytes = null,
                    supportsRange = false,
                    etag = null,
                    lastModified = null,
                    providerName = adapter.providerName,
                    statusReason = cloudResult.noteEn,
                    statusReasonUr = cloudResult.noteUr
                )
            }
        }

        val probe = try {
            redirectResolver.probe(url, sessionHeaders)
        } catch (e: Exception) {
            val msg = e.message ?: "Network error while analyzing link."
            val code = msg.substringBefore(':', "NETWORK_ERROR")
            val cleanMsg = msg.substringAfter(':', msg)
            return AnalysisResult(
                originalUrl = url,
                finalUrl = url,
                finalHost = Redaction.extractSafeHost(url),
                resourceType = ResourceType.UNKNOWN,
                supportStatus = SupportStatus.ERROR,
                fileName = FilenameSanitizer.extractFilenameFromUrl(url) ?: "download.bin",
                extension = null,
                mimeType = null,
                category = FileCategory.OTHER,
                contentLengthBytes = null,
                supportsRange = false,
                etag = null,
                lastModified = null,
                statusReason = cleanMsg,
                statusReasonUr = "Link analyze karte waqt error aya: $cleanMsg",
                errorCode = code
            )
        }

        val safeHost = Redaction.extractSafeHost(probe.finalUrl)
        if (probe.statusCode == 401 || probe.statusCode == 403) {
            return AnalysisResult(
                originalUrl = url,
                finalUrl = probe.finalUrl,
                finalHost = safeHost,
                resourceType = ResourceType.UNKNOWN,
                supportStatus = SupportStatus.CLOUD_REQUIRES_AUTH,
                fileName = FilenameSanitizer.extractFilenameFromUrl(probe.finalUrl) ?: "Protected resource",
                extension = null,
                mimeType = probe.contentType,
                category = FileCategory.OTHER,
                contentLengthBytes = probe.contentLength,
                supportsRange = probe.acceptRanges,
                etag = probe.etag,
                lastModified = probe.lastModified,
                redirectCount = probe.redirectCount,
                httpStatusCode = probe.statusCode,
                usedGetFallback = probe.usedGetFallback,
                statusReason = "Server denied access (HTTP ${probe.statusCode}). The file may require sign-in, an active token, or opening its parent page in the built-in Browser so Referer/cookies are sent.",
                statusReasonUr = "Server ne access rok diya (HTTP ${probe.statusCode}). Sign-in, valid ?token= query, ya parent page built-in Browser mein kholna zaroori ho sakta hai (Referer/cookies ke liye)."
            )
        }

        if (probe.statusCode >= 400) {
            val isNotFound = probe.statusCode == 404
            val reasonEn = if (isNotFound) {
                "Server returned HTTP 404 (file not found). The file may be deleted/expired, its ?token=... query string may be missing or cut off, or the host may require opening the original page in the built-in Browser."
            } else {
                "Server returned HTTP ${probe.statusCode}. The link may have expired or been removed."
            }
            val reasonUr = if (isNotFound) {
                "Server ne HTTP 404 diya (file mojood nahi). Ya to file delete/expire ho chuki hai, link ka ?token=... hissa missing hai, ya original page built-in Browser mein khol kar download karna hoga."
            } else {
                "Server se HTTP ${probe.statusCode} mila. Link expire ya remove ho sakta hai."
            }
            return AnalysisResult(
                originalUrl = url,
                finalUrl = probe.finalUrl,
                finalHost = safeHost,
                resourceType = ResourceType.UNKNOWN,
                supportStatus = SupportStatus.ERROR,
                fileName = FilenameSanitizer.extractFilenameFromUrl(probe.finalUrl) ?: "Unavailable",
                extension = null,
                mimeType = probe.contentType,
                category = FileCategory.OTHER,
                contentLengthBytes = null,
                supportsRange = false,
                etag = null,
                lastModified = null,
                redirectCount = probe.redirectCount,
                httpStatusCode = probe.statusCode,
                usedGetFallback = probe.usedGetFallback,
                statusReason = reasonEn,
                statusReasonUr = reasonUr,
                errorCode = "HTTP_${probe.statusCode}"
            )
        }

        val (resourceType, fileName, category) = ResourceClassifier.classifyMimeAndExtension(
            finalUrl = probe.finalUrl,
            contentType = probe.contentType,
            contentDisposition = probe.contentDisposition,
            bodyPreview = probe.bodyPreview
        )
        val ext = fileName.substringAfterLast('.', "").takeIf { fileName.contains('.') }

        return when (resourceType) {
            ResourceType.DIRECT_FILE -> AnalysisResult(
                originalUrl = url,
                finalUrl = probe.finalUrl,
                finalHost = safeHost,
                resourceType = ResourceType.DIRECT_FILE,
                supportStatus = SupportStatus.SUPPORTED_DIRECT,
                fileName = fileName,
                extension = ext,
                mimeType = probe.contentType?.substringBefore(';')?.trim(),
                category = category,
                contentLengthBytes = probe.contentLength,
                supportsRange = probe.acceptRanges,
                etag = probe.etag,
                lastModified = probe.lastModified,
                providerName = adapter?.providerName,
                redirectCount = probe.redirectCount,
                httpStatusCode = probe.statusCode,
                usedGetFallback = probe.usedGetFallback,
                statusReason = if (probe.acceptRanges) {
                    "Direct file ready to download with safe pause/resume support."
                } else {
                    "Direct file ready. Server does not advertise Range resume."
                },
                statusReasonUr = if (probe.acceptRanges) {
                    "Direct file download ke liye tayyar hai (pause/resume supported)."
                } else {
                    "Direct file tayyar hai. Server Range resume support nahi karta."
                }
            )

            ResourceType.HLS -> analyzeHls(url, probe, fileName, ext, safeHost, sessionHeaders)
            ResourceType.DASH -> analyzeDash(url, probe, fileName, ext, safeHost, sessionHeaders)

            ResourceType.WEBPAGE -> {
                val htmlContent = probe.bodyPreview?.takeIf { it.length > 512 }
                    ?: fetchSmallManifest(probe.finalUrl, maxBytes = 256_000, sessionHeaders = sessionHeaders)
                    ?: probe.bodyPreview
                val pageTitle = extractHtmlTitle(htmlContent)
                val extractedMedia = PageMediaExtractor.extract(probe.finalUrl, htmlContent, urlValidator)
                if (extractedMedia.isNotEmpty()) {
                    val primary = extractedMedia.first()
                    val isStream = primary.mimeType == "application/vnd.apple.mpegurl" ||
                        primary.mimeType == "application/dash+xml"
                    AnalysisResult(
                        originalUrl = url,
                        finalUrl = probe.finalUrl,
                        finalHost = safeHost,
                        resourceType = if (primary.mimeType == "application/vnd.apple.mpegurl") ResourceType.HLS
                        else if (primary.mimeType == "application/dash+xml") ResourceType.DASH
                        else ResourceType.DIRECT_FILE,
                        supportStatus = if (isStream) SupportStatus.SUPPORTED_STREAM else SupportStatus.SUPPORTED_DIRECT,
                        fileName = pageTitle?.let { FilenameSanitizer.sanitize(it) } ?: primary.label.substringBefore(" ("),
                        extension = primary.url.substringBefore('?').substringAfterLast('.', "").takeIf { it.length in 2..5 },
                        mimeType = primary.mimeType,
                        category = ResourceClassifier.categorize(primary.label, primary.mimeType),
                        contentLengthBytes = null,
                        supportsRange = false,
                        etag = null,
                        lastModified = null,
                        renditions = extractedMedia,
                        redirectCount = probe.redirectCount,
                        httpStatusCode = probe.statusCode,
                        usedGetFallback = probe.usedGetFallback,
                        pageTitle = pageTitle,
                        statusReason = "Found ${extractedMedia.size} publicly exposed downloadable link(s) on this page.",
                        statusReasonUr = "Is page par ${extractedMedia.size} public downloadable link(s) mil gaye hain."
                    )
                } else {
                    remoteExtractorAdapter.extract(url)?.let { return it }
                    AnalysisResult(
                        originalUrl = url,
                        finalUrl = probe.finalUrl,
                        finalHost = safeHost,
                        resourceType = ResourceType.WEBPAGE,
                        supportStatus = SupportStatus.WEBPAGE_ONLY,
                        fileName = pageTitle ?: fileName,
                        extension = ext,
                        mimeType = probe.contentType?.substringBefore(';')?.trim(),
                        category = FileCategory.OTHER,
                        contentLengthBytes = null,
                        supportsRange = false,
                        etag = null,
                        lastModified = null,
                        redirectCount = probe.redirectCount,
                        httpStatusCode = probe.statusCode,
                        usedGetFallback = probe.usedGetFallback,
                        pageTitle = pageTitle,
                        statusReason = "This site loads media dynamically with JavaScript. Tap 'Detect in Browser' to open it and capture ordinary playing video/audio links automatically.",
                        statusReasonUr = "Ye site JavaScript se video load karti hai. 'Browser Mein Detect Karein' dabao aur page par video play karo — DownloadX link pakar lega."
                    )
                }
            }

            else -> AnalysisResult(
                originalUrl = url,
                finalUrl = probe.finalUrl,
                finalHost = safeHost,
                resourceType = resourceType,
                supportStatus = SupportStatus.UNSUPPORTED,
                fileName = fileName,
                extension = ext,
                mimeType = probe.contentType?.substringBefore(';')?.trim(),
                category = category,
                contentLengthBytes = probe.contentLength,
                supportsRange = probe.acceptRanges,
                etag = probe.etag,
                lastModified = probe.lastModified,
                redirectCount = probe.redirectCount,
                httpStatusCode = probe.statusCode,
                usedGetFallback = probe.usedGetFallback,
                statusReason = "Could not verify a supported downloadable resource at this link.",
                statusReasonUr = "Is link par supported downloadable file verify nahi ho saki."
            )
        }
    }

    private fun analyzeHls(
        originalUrl: String,
        probe: RedirectProbeResult,
        fileName: String,
        ext: String?,
        safeHost: String?,
        sessionHeaders: RequestSessionHeaders?
    ): AnalysisResult {
        val manifestBody = fetchSmallManifest(probe.finalUrl, sessionHeaders = sessionHeaders) ?: probe.bodyPreview.orEmpty()
        val parsed = HlsParser.parse(probe.finalUrl, manifestBody)
        if (parsed.isDrmProtected) {
            return AnalysisResult(
                originalUrl = originalUrl,
                finalUrl = probe.finalUrl,
                finalHost = safeHost,
                resourceType = ResourceType.HLS,
                supportStatus = SupportStatus.DRM_UNSUPPORTED,
                fileName = fileName,
                extension = ext,
                mimeType = probe.contentType?.substringBefore(';')?.trim(),
                category = FileCategory.VIDEO,
                contentLengthBytes = null,
                supportsRange = false,
                etag = null,
                lastModified = null,
                redirectCount = probe.redirectCount,
                httpStatusCode = probe.statusCode,
                usedGetFallback = probe.usedGetFallback,
                statusReason = parsed.drmReason ?: "This stream is DRM-protected or encrypted.",
                statusReasonUr = "Ye stream DRM-protected ya encrypted hai; download supported nahi."
            )
        }
        return AnalysisResult(
            originalUrl = originalUrl,
            finalUrl = probe.finalUrl,
            finalHost = safeHost,
            resourceType = ResourceType.HLS,
            supportStatus = SupportStatus.SUPPORTED_STREAM,
            fileName = fileName.substringBeforeLast('.') + ".ts",
            extension = "ts",
            mimeType = "video/mp2t",
            category = FileCategory.VIDEO,
            contentLengthBytes = null,
            supportsRange = false,
            etag = null,
            lastModified = null,
            durationSeconds = parsed.totalDurationSeconds.takeIf { it > 0.0 },
            resolution = parsed.renditions.firstOrNull { !it.isAudioOnly }?.resolution,
            renditions = parsed.renditions,
            redirectCount = probe.redirectCount,
            httpStatusCode = probe.statusCode,
            usedGetFallback = probe.usedGetFallback,
            statusReason = if (parsed.isMaster) {
                "Non-DRM HLS master playlist detected with ${parsed.renditions.size} options."
            } else {
                "Non-DRM HLS stream detected (${parsed.segmentUrls.size} segments)."
            },
            statusReasonUr = if (parsed.isMaster) {
                "Non-DRM HLS stream mil gaya (${parsed.renditions.size} options)."
            } else {
                "Non-DRM HLS stream mil gaya (${parsed.segmentUrls.size} segments)."
            }
        )
    }

    private fun analyzeDash(
        originalUrl: String,
        probe: RedirectProbeResult,
        fileName: String,
        ext: String?,
        safeHost: String?,
        sessionHeaders: RequestSessionHeaders?
    ): AnalysisResult {
        val manifestBody = fetchSmallManifest(probe.finalUrl, sessionHeaders = sessionHeaders) ?: probe.bodyPreview.orEmpty()
        val parsed = DashParser.parse(probe.finalUrl, manifestBody)
        if (parsed.isDrmProtected) {
            return AnalysisResult(
                originalUrl = originalUrl,
                finalUrl = probe.finalUrl,
                finalHost = safeHost,
                resourceType = ResourceType.DASH,
                supportStatus = SupportStatus.DRM_UNSUPPORTED,
                fileName = fileName,
                extension = ext,
                mimeType = probe.contentType?.substringBefore(';')?.trim(),
                category = FileCategory.VIDEO,
                contentLengthBytes = null,
                supportsRange = false,
                etag = null,
                lastModified = null,
                redirectCount = probe.redirectCount,
                httpStatusCode = probe.statusCode,
                usedGetFallback = probe.usedGetFallback,
                statusReason = parsed.drmReason ?: "This DASH stream is DRM-protected.",
                statusReasonUr = "Ye DASH stream DRM-protected hai; download supported nahi."
            )
        }
        return AnalysisResult(
            originalUrl = originalUrl,
            finalUrl = probe.finalUrl,
            finalHost = safeHost,
            resourceType = ResourceType.DASH,
            supportStatus = SupportStatus.SUPPORTED_STREAM,
            fileName = fileName.substringBeforeLast('.') + ".mp4",
            extension = "mp4",
            mimeType = "video/mp4",
            category = FileCategory.VIDEO,
            contentLengthBytes = null,
            supportsRange = false,
            etag = null,
            lastModified = null,
            durationSeconds = parsed.durationSeconds,
            resolution = parsed.renditions.firstOrNull { !it.isAudioOnly }?.resolution,
            renditions = parsed.renditions,
            redirectCount = probe.redirectCount,
            httpStatusCode = probe.statusCode,
            usedGetFallback = probe.usedGetFallback,
            statusReason = "Non-DRM DASH manifest parsed (${parsed.renditions.size} representations). Multi-track muxing is limited in v1.",
            statusReasonUr = "Non-DRM DASH manifest parse ho gaya (${parsed.renditions.size} representations)."
        )
    }

    private fun fetchSmallManifest(
        url: String,
        maxBytes: Int = 512_000,
        sessionHeaders: RequestSessionHeaders? = null
    ): String? {
        return runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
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
                if (!resp.isSuccessful) return null
                val body = resp.body ?: return null
                val bytes = body.byteStream().use { stream ->
                    val buf = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (total < maxBytes) {
                        val read = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
                        if (read == -1) break
                        out.write(buf, 0, read)
                        total += read
                    }
                    out.toByteArray()
                }
                bytes.toString(Charsets.UTF_8)
            }
        }.getOrNull()
    }

    private fun extractHtmlTitle(html: String?): String? {
        if (html.isNullOrBlank()) return null
        val ogTitle = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)
        val tagTitle = Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)
        return (ogTitle ?: tagTitle)
            ?.replace("&amp;", "&")
            ?.replace("&quot;", "\"")
            ?.replace("&#39;", "'")
            ?.trim()
            ?.take(120)
            ?.takeIf { it.isNotBlank() }
    }
}
