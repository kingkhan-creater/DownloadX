package com.example

import com.example.domain.model.FileCategory
import com.example.domain.model.ResourceType
import com.example.download.FilenameSanitizer
import com.example.download.NetworkConstraintMonitor
import com.example.download.NetworkState
import com.example.download.ResumeManager
import com.example.resolver.ResourceClassifier
import com.example.resolver.UrlValidator
import com.example.resolver.ValidationResult
import com.example.resolver.stream.DashParser
import com.example.resolver.stream.HlsParser
import com.example.security.Redaction
import com.example.torrent.TorrentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DownloadXCoreUnitTest {

    @Test
    fun urlValidator_rejectsDangerousSchemesAndSsrfTargets() {
        val validator = UrlValidator(allowPrivateHostsForTesting = false)

        assertTrue(validator.validate("javascript:alert(1)") is ValidationResult.Invalid)
        assertTrue(validator.validate("file:///etc/passwd") is ValidationResult.Invalid)
        assertTrue(validator.validate("content://settings/secure") is ValidationResult.Invalid)
        assertTrue(validator.validate("data:text/html,hi") is ValidationResult.Invalid)
        assertTrue(validator.validate("http://127.0.0.1:8080/secret") is ValidationResult.Invalid)
        assertTrue(validator.validate("http://localhost/admin") is ValidationResult.Invalid)
        assertTrue(validator.validate("http://192.168.1.10/file") is ValidationResult.Invalid)
        assertTrue(validator.validate("http://169.254.169.254/latest/meta-data/") is ValidationResult.Invalid)

        assertTrue(validator.validate("https://example.com/archive.zip") is ValidationResult.ValidHttp)
        assertTrue(validator.validate("magnet:?xt=urn:btih:1234567890abcdef1234567890abcdef12345678&dn=Test") is ValidationResult.ValidMagnet)
    }

    @Test
    fun filenameSanitizer_preventsTraversalAndHandlesContentDisposition() {
        assertEquals("passwd", FilenameSanitizer.sanitize("../../etc/passwd"))
        assertEquals("report_final_.pdf", FilenameSanitizer.sanitize("report:final*.pdf"))
        assertEquals("CON_file.txt", FilenameSanitizer.sanitize("CON.txt"))
        assertEquals(
            "movie_clip.mp4",
            FilenameSanitizer.parseContentDispositionFilename("attachment; filename=\"movie_clip.mp4\"")
        )
        assertEquals(
            "file (1).zip",
            FilenameSanitizer.ensureUniqueName(setOf("file.zip"), "file.zip")
        )
    }

    @Test
    fun resourceClassifier_detectsDirectHlsDashApkAndWebpage() {
        val (mp4Type, _, mp4Cat) = ResourceClassifier.classifyMimeAndExtension(
            "https://cdn.example.com/sample.mp4", "video/mp4", null
        )
        assertEquals(ResourceType.DIRECT_FILE, mp4Type)
        assertEquals(FileCategory.VIDEO, mp4Cat)

        val (hlsType, _, _) = ResourceClassifier.classifyMimeAndExtension(
            "https://cdn.example.com/master.m3u8", "application/vnd.apple.mpegurl", null
        )
        assertEquals(ResourceType.HLS, hlsType)

        val (dashType, _, _) = ResourceClassifier.classifyMimeAndExtension(
            "https://cdn.example.com/stream.mpd", "application/dash+xml", null
        )
        assertEquals(ResourceType.DASH, dashType)

        val (apkType, _, apkCat) = ResourceClassifier.classifyMimeAndExtension(
            "https://cdn.example.com/app.bin", "application/vnd.android.package-archive", null
        )
        assertEquals(ResourceType.DIRECT_FILE, apkType)
        assertEquals(FileCategory.APK, apkCat)

        val (pageType, _, _) = ResourceClassifier.classifyMimeAndExtension(
            "https://moviebox01.com/detail/test", "text/html;charset=utf-8", null, "<!DOCTYPE html><html></html>"
        )
        assertEquals(ResourceType.WEBPAGE, pageType)
    }

    @Test
    fun resumeManager_validatesPartialRangeAndEtagMatch() {
        assertTrue(
            ResumeManager.isSafeToAppend(
                responseCode = 206,
                expectedStartByte = 100L,
                contentRangeHeader = "bytes 100-199/200",
                expectedEtag = "\"abc\"",
                responseEtag = "\"abc\""
            )
        )
        assertFalse(
            ResumeManager.isSafeToAppend(
                responseCode = 200,
                expectedStartByte = 100L,
                contentRangeHeader = null,
                expectedEtag = "\"abc\"",
                responseEtag = "\"abc\""
            )
        )
        assertFalse(
            ResumeManager.isSafeToAppend(
                responseCode = 206,
                expectedStartByte = 100L,
                contentRangeHeader = "bytes 100-199/200",
                expectedEtag = "\"abc\"",
                responseEtag = "\"xyz\""
            )
        )

        val tmp = File.createTempFile("dx_resume", ".part")
        tmp.writeBytes(ByteArray(128))
        val plan = ResumeManager.buildPlan(tmp, supportsRange = true, etag = "\"v1\"", lastModified = null)
        assertTrue(plan.canAttemptResume)
        assertEquals(128L, plan.startByte)
        assertEquals("\"v1\"", plan.ifRangeValidator)
        tmp.delete()
    }

    @Test
    fun hlsAndDashParsers_detectVariantsAndDrm() {
        val hlsMaster = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,NAME="English",LANGUAGE="en",URI="audio_en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=1280x720,CODECS="avc1.4d401f"
            720p/index.m3u8
        """.trimIndent()
        val parsed = HlsParser.parse("https://cdn.example.com/hls/master.m3u8", hlsMaster)
        assertTrue(parsed.isMaster)
        assertFalse(parsed.isDrmProtected)
        assertEquals(2, parsed.renditions.size)
        assertEquals("https://cdn.example.com/hls/720p/index.m3u8", parsed.renditions.first().url)

        val hlsDrm = """
            #EXTM3U
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://license"
            #EXTINF:4.0,
            seg0.ts
        """.trimIndent()
        assertTrue(HlsParser.parse("https://cdn.example.com/drm.m3u8", hlsDrm).isDrmProtected)

        val dashDrm = """
            <MPD mediaPresentationDuration="PT1M30S">
              <Period>
                <AdaptationSet mimeType="video/mp4">
                  <ContentProtection schemeIdUri="urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed"/>
                  <Representation id="1" bandwidth="1200000" width="1280" height="720" codecs="avc1"/>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()
        val parsedDash = DashParser.parse("https://cdn.example.com/video.mpd", dashDrm)
        assertTrue(parsedDash.isDrmProtected)
        assertEquals(90.0, parsedDash.durationSeconds ?: 0.0, 0.01)
    }

    @Test
    fun torrentParser_decodesMagnetAndBencodeTorrentFile() {
        val magnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=Ubuntu+ISO&tr=udp%3A%2F%2Ftracker.example.org%3A6969&xl=2048"
        val meta = TorrentParser.parseMagnet(magnet)
        assertNotNull(meta)
        assertEquals("Ubuntu ISO", meta!!.name)
        assertEquals("0123456789abcdef0123456789abcdef01234567", meta.infoHash)
        assertEquals(2048L, meta.totalSizeBytes)
        assertEquals(1, meta.trackers.size)

        // Minimal valid single-file bencoded torrent
        val bencode = "d8:announce26:http://tracker.example/ann4:infod6:lengthi1024e4:name8:test.txt12:piece lengthi16384e6:pieces20:01234567890123456789ee"
            .toByteArray(Charsets.ISO_8859_1)
        val parsedTorrent = TorrentParser.parseTorrentBytes(bencode, "test.torrent")
        assertNotNull(parsedTorrent)
        assertEquals("test.txt", parsedTorrent!!.name)
        assertEquals(1024L, parsedTorrent.totalSizeBytes)
        assertEquals(40, parsedTorrent.infoHash.length)
        assertEquals(1, parsedTorrent.files.size)
    }

    @Test
    fun redactionAndWifiPolicy_workCorrectly() {
        val redacted = Redaction.redactUrl("https://cdn.example.com/file.mp4?token=SECRET123&sig=XYZ&ok=1")
        assertFalse(redacted.contains("SECRET123"))
        assertFalse(redacted.contains("XYZ"))
        assertTrue(redacted.contains("ok=1"))

        assertFalse(NetworkConstraintMonitor.isAllowedForPolicy(NetworkState(isConnected = true, isWifiOrUnmetered = false, isMetered = true), wifiOnly = true))
        assertTrue(NetworkConstraintMonitor.isAllowedForPolicy(NetworkState(isConnected = true, isWifiOrUnmetered = true, isMetered = false), wifiOnly = true))
        assertTrue(NetworkConstraintMonitor.isAllowedForPolicy(NetworkState(isConnected = true, isWifiOrUnmetered = false, isMetered = true), wifiOnly = false))
        assertFalse(NetworkConstraintMonitor.isAllowedForPolicy(NetworkState(isConnected = false, isWifiOrUnmetered = false, isMetered = false), wifiOnly = false))
    }

    @Test
    fun pageMediaExtractor_and_browserMediaDetector_extractPublicMediaSafely() {
        val html = """
            <html>
              <head>
                <meta property="og:video:secure_url" content="https://cdn.example.com/trailer.mp4" />
                <script type="application/ld+json">{"contentUrl": "https://cdn.example.com/playlist.m3u8"}</script>
              </head>
              <body>
                <video><source src="/assets/clip.webm" type="video/webm" /></video>
                <a href="https://cdn.example.com/guide.pdf">Download PDF</a>
                <a href="javascript:alert(1)">Bad</a>
                <a href="http://127.0.0.1/secret.mp4">SSRF</a>
              </body>
            </html>
        """.trimIndent()
        val extracted = com.example.resolver.PageMediaExtractor.extract("https://site.example.com/watch/1", html)
        assertEquals(4, extracted.size)
        assertTrue(extracted.any { it.url == "https://cdn.example.com/trailer.mp4" })
        assertTrue(extracted.any { it.url == "https://cdn.example.com/playlist.m3u8" })
        assertTrue(extracted.any { it.url == "https://site.example.com/assets/clip.webm" })
        assertTrue(extracted.any { it.url == "https://cdn.example.com/guide.pdf" })

        val detHls = com.example.browser.BrowserMediaDetector.inspectRequestUrl("https://cdn.example.com/live/master.m3u8?exp=123")
        assertNotNull(detHls)
        assertTrue(detHls!!.isStream)
        assertEquals("HLS Stream", detHls.kindLabel)

        val detMp4 = com.example.browser.BrowserMediaDetector.inspectRequestUrl("https://cdn.example.com/movie.mp4")
        assertNotNull(detMp4)
        assertEquals("Video", detMp4!!.kindLabel)

        // Segment chunks, images, JS, and ad domains must be ignored
        assertEquals(null, com.example.browser.BrowserMediaDetector.inspectRequestUrl("https://cdn.example.com/seg001.ts"))
        assertEquals(null, com.example.browser.BrowserMediaDetector.inspectRequestUrl("https://cdn.example.com/chunk.m4s"))
        assertEquals(null, com.example.browser.BrowserMediaDetector.inspectRequestUrl("https://cdn.example.com/app.js"))
        assertEquals(null, com.example.browser.BrowserMediaDetector.inspectRequestUrl("https://doubleclick.net/video.mp4"))
        assertEquals(null, com.example.browser.BrowserMediaDetector.inspectRequestUrl("http://127.0.0.1/local.mp4"))
    }
}
