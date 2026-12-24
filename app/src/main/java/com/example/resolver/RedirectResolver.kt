package com.example.resolver

import com.example.security.NetworkSecurityConfig
import com.example.security.RequestSessionHeaders
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

data class RedirectProbeResult(
    val finalUrl: String,
    val statusCode: Int,
    val contentType: String?,
    val contentDisposition: String?,
    val contentLength: Long?,
    val contentRangeTotal: Long?,
    val acceptRanges: Boolean,
    val etag: String?,
    val lastModified: String?,
    val redirectCount: Int,
    val usedGetFallback: Boolean,
    val bodyPreview: String?,
    val redirectChainHosts: List<String>
)

/**
 * Follows ordinary HTTP redirects with SSRF validation on every hop.
 * 3-stage compatibility probe:
 * 1. HEAD (fast metadata check)
 * 2. Bounded Range GET (bytes=0-16383) if HEAD fails or returns 400/403/404/405/501
 * 3. Plain bounded GET (without Range header) if server rejects Range probes with 400/403/404/416/501
 */
class RedirectResolver(
    private val client: OkHttpClient = NetworkSecurityConfig.createAnalysisClient(),
    private val urlValidator: UrlValidator = UrlValidator(),
    private val maxRedirects: Int = 8,
    private val previewByteLimit: Long = 16_384L
) {
    fun probe(
        initialUrl: String,
        sessionHeaders: RequestSessionHeaders? = null
    ): RedirectProbeResult {
        val headResult = runCatching {
            followRedirects(initialUrl, mode = ProbeMode.HEAD, sessionHeaders = sessionHeaders)
        }.getOrNull()
        if (headResult != null && headResult.statusCode in 200..299) {
            return headResult
        }

        val tryRangeGet = headResult == null || headResult.statusCode in setOf(400, 403, 404, 405, 501)
        if (tryRangeGet) {
            val rangeResult = runCatching {
                followRedirects(initialUrl, mode = ProbeMode.RANGE_GET, sessionHeaders = sessionHeaders)
            }.getOrNull()
            if (rangeResult != null && rangeResult.statusCode in 200..299) {
                return rangeResult
            }
            val tryPlainGet = rangeResult == null || rangeResult.statusCode in setOf(400, 403, 404, 416, 501)
            if (tryPlainGet) {
                return followRedirects(initialUrl, mode = ProbeMode.PLAIN_GET, sessionHeaders = sessionHeaders)
            }
            return rangeResult
        }
        return headResult
    }

    private enum class ProbeMode { HEAD, RANGE_GET, PLAIN_GET }

    private fun followRedirects(
        startUrl: String,
        mode: ProbeMode,
        sessionHeaders: RequestSessionHeaders?
    ): RedirectProbeResult {
        var currentUrl = startUrl
        val visited = mutableSetOf<String>()
        val hosts = mutableListOf<String>()
        var redirects = 0

        while (true) {
            val validation = urlValidator.validate(currentUrl)
            if (validation !is ValidationResult.ValidHttp) {
                val reason = (validation as? ValidationResult.Invalid)?.reason ?: "Invalid URL"
                throw IOException("SSRF_OR_INVALID:$reason")
            }
            val dnsCheck = urlValidator.validateResolvedAddresses(validation.host)
            if (dnsCheck is ValidationResult.Invalid) {
                throw IOException("SSRF_OR_INVALID:${dnsCheck.reason}")
            }
            if (!visited.add(validation.normalizedUrl)) {
                throw IOException("REDIRECT_LOOP:Detected a redirect loop while analyzing link.")
            }
            hosts.add(validation.host)

            val reqBuilder = Request.Builder()
                .url(validation.normalizedUrl)
                .header("User-Agent", NetworkSecurityConfig.DEFAULT_USER_AGENT)
                .header("Accept", "*/*")
                .header("Accept-Language", NetworkSecurityConfig.DEFAULT_ACCEPT_LANGUAGE)

            sessionHeaders?.referer?.takeIf { it.isNotBlank() }?.let {
                reqBuilder.header("Referer", it)
            }
            sessionHeaders?.cookie?.takeIf { it.isNotBlank() }?.let {
                reqBuilder.header("Cookie", it)
            }

            when (mode) {
                ProbeMode.HEAD -> reqBuilder.head()
                ProbeMode.RANGE_GET -> reqBuilder.get().header("Range", "bytes=0-${previewByteLimit - 1}")
                ProbeMode.PLAIN_GET -> reqBuilder.get()
            }

            client.newCall(reqBuilder.build()).execute().use { response ->
                val code = response.code
                if (code in setOf(301, 302, 303, 307, 308)) {
                    val location = response.header("Location")
                        ?: throw IOException("REDIRECT_ERROR:Redirect response missing Location header.")
                    if (redirects >= maxRedirects) {
                        throw IOException("REDIRECT_LIMIT:Exceeded maximum redirect limit ($maxRedirects).")
                    }
                    val resolved = response.request.url.resolve(location)?.toString()
                        ?: throw IOException("REDIRECT_ERROR:Could not resolve redirect URL.")
                    currentUrl = resolved
                    redirects++
                } else {
                    return buildResult(response, validation.normalizedUrl, redirects, mode != ProbeMode.HEAD, hosts)
                }
            }
        }
    }

    private fun buildResult(
        response: Response,
        finalUrl: String,
        redirects: Int,
        usedGet: Boolean,
        hosts: List<String>
    ): RedirectProbeResult {
        val contentType = response.header("Content-Type")
        val contentDisposition = response.header("Content-Disposition")
        val contentLength = response.header("Content-Length")?.toLongOrNull()?.takeIf { it >= 0L }
        val contentRangeTotal = parseContentRangeTotal(response.header("Content-Range"))
        val acceptRanges = response.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true ||
            response.code == 206
        val etag = response.header("ETag")
        val lastModified = response.header("Last-Modified")

        val shouldReadPreview = usedGet && (
            contentType.isNullOrBlank() ||
                contentType.contains("text/", ignoreCase = true) ||
                contentType.contains("mpegurl", ignoreCase = true) ||
                contentType.contains("dash+xml", ignoreCase = true) ||
                contentType.contains("xml", ignoreCase = true) ||
                contentType.contains("json", ignoreCase = true)
            )

        val preview = if (shouldReadPreview) {
            readBoundedPreview(response, previewByteLimit.toInt())
        } else {
            null
        }

        return RedirectProbeResult(
            finalUrl = finalUrl,
            statusCode = response.code,
            contentType = contentType,
            contentDisposition = contentDisposition,
            contentLength = contentRangeTotal ?: if (response.code == 206) null else contentLength,
            contentRangeTotal = contentRangeTotal,
            acceptRanges = acceptRanges,
            etag = etag,
            lastModified = lastModified,
            redirectCount = redirects,
            usedGetFallback = usedGet,
            bodyPreview = preview,
            redirectChainHosts = hosts
        )
    }

    private fun readBoundedPreview(response: Response, limitBytes: Int): String? {
        val body = response.body ?: return null
        return runCatching {
            val stream = body.byteStream()
            val buffer = ByteArray(4096)
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            while (total < limitBytes) {
                val read = stream.read(buffer, 0, minOf(buffer.size, limitBytes - total))
                if (read == -1) break
                out.write(buffer, 0, read)
                total += read
            }
            out.toString(Charsets.UTF_8.name())
        }.getOrNull()
    }

    companion object {
        fun parseContentRangeTotal(header: String?): Long? {
            if (header.isNullOrBlank()) return null
            val slash = header.substringAfter('/', "").trim()
            if (slash.isEmpty() || slash == "*") return null
            return slash.toLongOrNull()?.takeIf { it >= 0L }
        }
    }
}
