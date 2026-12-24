package com.example.resolver.stream

import com.example.resolver.MediaRendition
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class HlsPlaylist(
    val isMaster: Boolean,
    val isDrmProtected: Boolean,
    val drmReason: String? = null,
    val renditions: List<MediaRendition> = emptyList(),
    val segmentUrls: List<String> = emptyList(),
    val totalDurationSeconds: Double = 0.0
)

/**
 * Pure-Kotlin parser for ordinary HLS (.m3u8) master and media playlists.
 * Strictly detects DRM/encryption (#EXT-X-KEY with METHOD != NONE) and refuses
 * to decrypt or bypass protected content.
 */
object HlsParser {
    fun parse(manifestUrl: String, content: String): HlsPlaylist {
        val lines = content.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (lines.none { it.startsWith("#EXTM3U") }) {
            return HlsPlaylist(isMaster = false, isDrmProtected = false)
        }

        val isMaster = lines.any { it.startsWith("#EXT-X-STREAM-INF:") }
        val encryptionKeys = lines.filter { it.startsWith("#EXT-X-KEY:") || it.startsWith("#EXT-X-SESSION-KEY:") }
        val hasDrmKey = encryptionKeys.any { line ->
            val method = extractAttribute(line, "METHOD")?.uppercase()
            method != null && method != "NONE"
        }

        val baseHttpUrl = manifestUrl.toHttpUrlOrNull()
        fun resolveUrl(ref: String): String {
            if (ref.startsWith("http://", ignoreCase = true) || ref.startsWith("https://", ignoreCase = true)) {
                return ref
            }
            return baseHttpUrl?.resolve(ref)?.toString() ?: ref
        }

        if (isMaster) {
            val renditions = mutableListOf<MediaRendition>()
            var idx = 0
            while (idx < lines.size) {
                val line = lines[idx]
                if (line.startsWith("#EXT-X-STREAM-INF:")) {
                    val bandwidth = extractAttribute(line, "BANDWIDTH")?.toLongOrNull()
                    val resolution = extractAttribute(line, "RESOLUTION")
                    val codecs = extractAttribute(line, "CODECS")
                    val nextUrl = lines.getOrNull(idx + 1)?.takeIf { !it.startsWith("#") }
                    if (nextUrl != null) {
                        val label = buildString {
                            if (resolution != null) append(resolution) else append("Stream")
                            if (bandwidth != null) append(" • ${bandwidth / 1000} kbps")
                        }
                        renditions.add(
                            MediaRendition(
                                id = "hls_v_${renditions.size}",
                                label = label,
                                url = resolveUrl(nextUrl),
                                bandwidthBps = bandwidth,
                                resolution = resolution,
                                codecs = codecs,
                                mimeType = "application/vnd.apple.mpegurl",
                                isAudioOnly = false,
                                isDrmProtected = hasDrmKey
                            )
                        )
                    }
                    idx += 2
                    continue
                } else if (line.startsWith("#EXT-X-MEDIA:") &&
                    extractAttribute(line, "TYPE")?.equals("AUDIO", ignoreCase = true) == true
                ) {
                    val uri = extractAttribute(line, "URI")
                    if (uri != null) {
                        val name = extractAttribute(line, "NAME") ?: "Audio"
                        val lang = extractAttribute(line, "LANGUAGE")
                        val label = if (lang != null) "$name ($lang) • Audio" else "$name • Audio"
                        renditions.add(
                            MediaRendition(
                                id = "hls_a_${renditions.size}",
                                label = label,
                                url = resolveUrl(uri),
                                mimeType = "application/vnd.apple.mpegurl",
                                isAudioOnly = true,
                                isDrmProtected = hasDrmKey
                            )
                        )
                    }
                }
                idx++
            }
            return HlsPlaylist(
                isMaster = true,
                isDrmProtected = hasDrmKey,
                drmReason = if (hasDrmKey) "This HLS stream declares encryption/DRM (#EXT-X-KEY)." else null,
                renditions = renditions.sortedByDescending { if (it.isAudioOnly) -1L else (it.bandwidthBps ?: 0L) }
            )
        }

        // Media playlist
        val segments = mutableListOf<String>()
        var totalDuration = 0.0
        var lastInfDuration: Double? = null
        for (line in lines) {
            if (line.startsWith("#EXTINF:")) {
                val rawDur = line.removePrefix("#EXTINF:").substringBefore(',').trim()
                lastInfDuration = rawDur.toDoubleOrNull()
            } else if (!line.startsWith("#")) {
                segments.add(resolveUrl(line))
                totalDuration += (lastInfDuration ?: 0.0)
                lastInfDuration = null
            }
        }
        val singleRendition = if (segments.isNotEmpty()) {
            listOf(
                MediaRendition(
                    id = "hls_direct",
                    label = "HLS Stream (${segments.size} segments)",
                    url = manifestUrl,
                    mimeType = "video/mp2t",
                    isAudioOnly = false,
                    isDrmProtected = hasDrmKey,
                    segmentCount = segments.size,
                    durationSeconds = totalDuration.takeIf { it > 0.0 }
                )
            )
        } else emptyList()

        return HlsPlaylist(
            isMaster = false,
            isDrmProtected = hasDrmKey,
            drmReason = if (hasDrmKey) "This HLS playlist is encrypted and cannot be downloaded." else null,
            renditions = singleRendition,
            segmentUrls = segments,
            totalDurationSeconds = totalDuration
        )
    }

    internal fun extractAttribute(line: String, key: String): String? {
        val afterColon = line.substringAfter(':', "")
        val pattern = Regex("""(?:^|,)\s*${Regex.escape(key)}=(?:"([^"]*)"|([^,]*))""")
        val match = pattern.find(afterColon) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }.trim().takeIf { it.isNotEmpty() }
    }
}
