package com.example

import com.example.download.EngineOutcome
import com.example.download.HttpDownloadEngine
import com.example.download.SpeedLimiter
import com.example.resolver.LinkAnalyzer
import com.example.resolver.RedirectResolver
import com.example.resolver.SupportStatus
import com.example.resolver.UrlValidator
import com.example.security.NetworkSecurityConfig
import com.example.security.RequestSessionHeaders
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress

/**
 * Real integration tests against a controlled local JDK HttpServer:
 * - Full direct download byte integrity
 * - HTTP 206 Range resume byte integrity
 * - Redirect following + HEAD 404 -> GET fallback classification
 */
class DownloadIntegrationTest {
    private lateinit var server: HttpServer
    private var port: Int = 0
    private val payload: ByteArray = ByteArray(64 * 1024) { (it % 251).toByte() }

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        port = server.address.port

        server.createContext("/file.bin") { exchange ->
            exchange.responseHeaders.add("Accept-Ranges", "bytes")
            exchange.responseHeaders.add("ETag", "\"etag-v1\"")
            exchange.responseHeaders.add("Content-Type", "application/octet-stream")
            exchange.responseHeaders.add("Content-Disposition", "attachment; filename=\"verified.bin\"")
            if (exchange.requestMethod == "HEAD") {
                exchange.responseHeaders.add("Content-Length", payload.size.toString())
                exchange.sendResponseHeaders(200, -1)
                exchange.close()
                return@createContext
            }
            val rangeHeader = exchange.requestHeaders.getFirst("Range")
            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val spec = rangeHeader.removePrefix("bytes=").split('-')
                val start = spec[0].toIntOrNull() ?: 0
                val end = spec.getOrNull(1)?.toIntOrNull()?.coerceAtMost(payload.lastIndex) ?: payload.lastIndex
                val slice = payload.copyOfRange(start, end + 1)
                exchange.responseHeaders.add("Content-Range", "bytes $start-$end/${payload.size}")
                exchange.sendResponseHeaders(206, slice.size.toLong())
                exchange.responseBody.use { it.write(slice) }
            } else {
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.use { it.write(payload) }
            }
        }

        server.createContext("/redirect-head-404") { exchange ->
            if (exchange.requestMethod == "HEAD") {
                exchange.sendResponseHeaders(404, -1)
                exchange.close()
                return@createContext
            }
            exchange.responseHeaders.add("Location", "http://127.0.0.1:$port/page")
            exchange.sendResponseHeaders(301, -1)
            exchange.close()
        }

        server.createContext("/page") { exchange ->
            val html = "<!DOCTYPE html><html><head><title>Sample Streaming Page</title></head><body>Hello</body></html>"
                .toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(200, html.size.toLong())
            exchange.responseBody.use { it.write(html) }
        }

        // Rejects HEAD (404) and Range GET (403), succeeds only on plain GET (200)
        server.createContext("/no-range-video.mp4") { exchange ->
            if (exchange.requestMethod == "HEAD") {
                exchange.sendResponseHeaders(404, -1)
                exchange.close()
                return@createContext
            }
            if (exchange.requestHeaders.getFirst("Range") != null) {
                exchange.sendResponseHeaders(403, -1)
                exchange.close()
                return@createContext
            }
            exchange.responseHeaders.add("Content-Type", "video/mp4")
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }

        // Requires Referer, Cookie, and non-DownloadX User-Agent
        server.createContext("/referer-protected.mp4") { exchange ->
            val ref = exchange.requestHeaders.getFirst("Referer")
            val cookie = exchange.requestHeaders.getFirst("Cookie")
            val ua = exchange.requestHeaders.getFirst("User-Agent").orEmpty()
            val allowed = ref == "https://video-host.example/watch/123" &&
                cookie == "session=abc123" &&
                !ua.contains("DownloadX", ignoreCase = true)
            if (!allowed) {
                exchange.sendResponseHeaders(403, -1)
                exchange.close()
                return@createContext
            }
            exchange.responseHeaders.add("Content-Type", "video/mp4")
            if (exchange.requestMethod == "HEAD") {
                exchange.responseHeaders.add("Content-Length", payload.size.toString())
                exchange.sendResponseHeaders(200, -1)
                exchange.close()
                return@createContext
            }
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }

        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun directDownloadAndRangeResume_matchExactBytes() = runBlocking {
        val validator = UrlValidator(allowPrivateHostsForTesting = true)
        val engine = HttpDownloadEngine(NetworkSecurityConfig.createDownloadClient(), validator)
        val tmp = File.createTempFile("dx_int_full", ".part")
        try {
            val outcome = engine.execute(
                url = "http://127.0.0.1:$port/file.bin",
                tempFile = tmp,
                supportsRangeHint = false,
                etagHint = null,
                lastModifiedHint = null,
                speedLimiter = SpeedLimiter(0L),
                shouldPause = { false },
                shouldCancel = { false },
                onProgress = {}
            )
            assertTrue(outcome is EngineOutcome.Completed)
            assertArrayEquals(payload, tmp.readBytes())

            // Simulate partial file of 10,000 bytes and resume via HTTP 206
            tmp.writeBytes(payload.copyOfRange(0, 10_000))
            val resumed = engine.execute(
                url = "http://127.0.0.1:$port/file.bin",
                tempFile = tmp,
                supportsRangeHint = true,
                etagHint = "\"etag-v1\"",
                lastModifiedHint = null,
                speedLimiter = SpeedLimiter(0L),
                shouldPause = { false },
                shouldCancel = { false },
                onProgress = {}
            )
            assertTrue(resumed is EngineOutcome.Completed)
            assertArrayEquals(payload, tmp.readBytes())
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun linkAnalyzer_handlesHead404FallbackAndWebpageClassification() = runBlocking {
        val validator = UrlValidator(allowPrivateHostsForTesting = true)
        val client = NetworkSecurityConfig.createAnalysisClient()
        val analyzer = LinkAnalyzer(client, validator, RedirectResolver(client, validator))

        val fileAnalysis = analyzer.analyze("http://127.0.0.1:$port/file.bin")
        assertEquals(SupportStatus.SUPPORTED_DIRECT, fileAnalysis.supportStatus)
        assertEquals("verified.bin", fileAnalysis.fileName)
        assertEquals(payload.size.toLong(), fileAnalysis.contentLengthBytes)
        assertTrue(fileAnalysis.supportsRange)

        val pageAnalysis = analyzer.analyze("http://127.0.0.1:$port/redirect-head-404")
        assertEquals(SupportStatus.WEBPAGE_ONLY, pageAnalysis.supportStatus)
        assertTrue(pageAnalysis.usedGetFallback)
        assertEquals(1, pageAnalysis.redirectCount)
        assertEquals("Sample Streaming Page", pageAnalysis.pageTitle)
    }

    @Test
    fun linkAnalyzer_fallsBackToPlainGetWhenHeadAndRangeFail() = runBlocking {
        val validator = UrlValidator(allowPrivateHostsForTesting = true)
        val client = NetworkSecurityConfig.createAnalysisClient()
        val analyzer = LinkAnalyzer(client, validator, RedirectResolver(client, validator))

        val result = analyzer.analyze("http://127.0.0.1:$port/no-range-video.mp4")
        assertEquals(SupportStatus.SUPPORTED_DIRECT, result.supportStatus)
        assertEquals("video/mp4", result.mimeType)
        assertEquals(200, result.httpStatusCode)
        assertTrue(result.usedGetFallback)
        assertEquals(payload.size.toLong(), result.contentLengthBytes)
    }

    @Test
    fun sessionHeaders_forwardRefererAndCookieWithoutCustomUaToken() = runBlocking {
        val validator = UrlValidator(allowPrivateHostsForTesting = true)
        val client = NetworkSecurityConfig.createAnalysisClient()
        val analyzer = LinkAnalyzer(client, validator, RedirectResolver(client, validator))
        val headers = RequestSessionHeaders(
            referer = "https://video-host.example/watch/123",
            cookie = "session=abc123"
        )

        val blocked = analyzer.analyze("http://127.0.0.1:$port/referer-protected.mp4")
        assertEquals(SupportStatus.CLOUD_REQUIRES_AUTH, blocked.supportStatus)
        assertEquals(403, blocked.httpStatusCode)

        val allowed = analyzer.analyze("http://127.0.0.1:$port/referer-protected.mp4", sessionHeaders = headers)
        assertEquals(SupportStatus.SUPPORTED_DIRECT, allowed.supportStatus)
        assertEquals(200, allowed.httpStatusCode)

        val engine = HttpDownloadEngine(NetworkSecurityConfig.createDownloadClient(), validator)
        val tmp = File.createTempFile("dx_ref_ok", ".part")
        try {
            val outcome = engine.execute(
                url = "http://127.0.0.1:$port/referer-protected.mp4",
                tempFile = tmp,
                supportsRangeHint = false,
                etagHint = null,
                lastModifiedHint = null,
                speedLimiter = SpeedLimiter(0L),
                shouldPause = { false },
                shouldCancel = { false },
                onProgress = {},
                sessionHeaders = headers
            )
            assertTrue(outcome is EngineOutcome.Completed)
            assertArrayEquals(payload, tmp.readBytes())
        } finally {
            tmp.delete()
        }
    }
}
