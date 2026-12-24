package com.example.torrent

import android.net.Uri
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Locale

data class TorrentFileEntry(
    val index: Int,
    val path: String,
    val sizeBytes: Long,
    val isSelected: Boolean = true
)

data class TorrentMetadata(
    val name: String,
    val infoHash: String,
    val totalSizeBytes: Long?,
    val trackers: List<String>,
    val webSeeds: List<String>,
    val files: List<TorrentFileEntry>,
    val isMagnet: Boolean,
    val rawUriOrPath: String
)

/**
 * Pure-Kotlin magnet URI and BitTorrent Bencode (.torrent) metadata parser.
 * Never bundles unknown native binaries and never fakes peer counts or progress.
 */
object TorrentParser {
    fun parseMagnet(magnetUri: String): TorrentMetadata? {
        val trimmed = magnetUri.trim()
        if (!trimmed.startsWith("magnet:?", ignoreCase = true)) return null
        val query = trimmed.substringAfter("?", "")
        val params = query.split('&').mapNotNull { pair ->
            val eq = pair.indexOf('=')
            if (eq <= 0) null
            else pair.substring(0, eq).lowercase(Locale.US) to decode(pair.substring(eq + 1))
        }
        val xt = params.firstOrNull { (k, v) ->
            k == "xt" && (v.startsWith("urn:btih:", ignoreCase = true) || v.startsWith("urn:btmh:", ignoreCase = true))
        }?.second ?: return null

        val rawHash = xt.substringAfterLast(':').trim()
        val infoHash = if (rawHash.length == 32 && xt.contains("btih", ignoreCase = true)) {
            base32ToHex(rawHash) ?: rawHash.lowercase(Locale.US)
        } else {
            rawHash.lowercase(Locale.US)
        }
        val dn = params.firstOrNull { it.first == "dn" }?.second?.takeIf { it.isNotBlank() }
            ?: "Torrent-${infoHash.take(8)}"
        val trackers = params.filter { it.first == "tr" }.map { it.second }.filter { it.isNotBlank() }.distinct()
        val webSeeds = params.filter { it.first == "ws" }.map { it.second }
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
            .distinct()
        val exactLength = params.firstOrNull { it.first == "xl" }?.second?.toLongOrNull()?.takeIf { it >= 0L }

        return TorrentMetadata(
            name = dn,
            infoHash = infoHash,
            totalSizeBytes = exactLength,
            trackers = trackers,
            webSeeds = webSeeds,
            files = if (exactLength != null) {
                listOf(TorrentFileEntry(index = 0, path = dn, sizeBytes = exactLength))
            } else emptyList(),
            isMagnet = true,
            rawUriOrPath = trimmed
        )
    }

    fun parseTorrentBytes(bytes: ByteArray, sourceRef: String = "local.torrent"): TorrentMetadata? {
        return runCatching {
            val decoder = BencodeDecoder(bytes)
            val root = decoder.decode() as? Map<*, *> ?: return null
            val infoBytesRange = decoder.infoDictRange
            val infoMap = root["info"] as? Map<*, *> ?: return null

            val infoHash = if (infoBytesRange != null) {
                val slice = bytes.copyOfRange(infoBytesRange.first, infoBytesRange.second)
                sha1Hex(slice)
            } else {
                ""
            }

            val name = (infoMap["name"] as? ByteArray)?.toString(Charsets.UTF_8) ?: "Unnamed Torrent"
            val trackers = mutableListOf<String>()
            (root["announce"] as? ByteArray)?.toString(Charsets.UTF_8)?.let { trackers.add(it) }
            (root["announce-list"] as? List<*>)?.forEach { tier ->
                (tier as? List<*>)?.forEach { entry ->
                    (entry as? ByteArray)?.toString(Charsets.UTF_8)?.let { trackers.add(it) }
                }
            }
            val webSeeds = mutableListOf<String>()
            when (val urlList = root["url-list"]) {
                is ByteArray -> webSeeds.add(urlList.toString(Charsets.UTF_8))
                is List<*> -> urlList.forEach {
                    (it as? ByteArray)?.toString(Charsets.UTF_8)?.let { s -> webSeeds.add(s) }
                }
            }

            val files = mutableListOf<TorrentFileEntry>()
            val multiFiles = infoMap["files"] as? List<*>
            val totalSize: Long
            if (multiFiles != null) {
                var sum = 0L
                multiFiles.forEachIndexed { idx, f ->
                    val fm = f as? Map<*, *> ?: return@forEachIndexed
                    val len = (fm["length"] as? Long) ?: 0L
                    val pathParts = (fm["path"] as? List<*>)?.mapNotNull {
                        (it as? ByteArray)?.toString(Charsets.UTF_8)
                    } ?: listOf("file_$idx")
                    sum += len
                    files.add(TorrentFileEntry(idx, pathParts.joinToString("/"), len))
                }
                totalSize = sum
            } else {
                val len = (infoMap["length"] as? Long) ?: 0L
                totalSize = len
                files.add(TorrentFileEntry(0, name, len))
            }

            TorrentMetadata(
                name = name,
                infoHash = infoHash,
                totalSizeBytes = totalSize,
                trackers = trackers.distinct(),
                webSeeds = webSeeds.filter { it.startsWith("http://", true) || it.startsWith("https://", true) }.distinct(),
                files = files,
                isMagnet = false,
                rawUriOrPath = sourceRef
            )
        }.getOrNull()
    }

    private fun decode(s: String): String =
        runCatching { java.net.URLDecoder.decode(s, Charsets.UTF_8.name()) }
            .getOrElse { Uri.decode(s) ?: s }

    private fun sha1Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun base32ToHex(base32: String): String? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val clean = base32.uppercase(Locale.US).trimEnd('=')
        val out = ByteArrayOutputStream()
        var buffer = 0
        var bitsLeft = 0
        for (ch in clean) {
            val valIdx = alphabet.indexOf(ch)
            if (valIdx < 0) return null
            buffer = (buffer shl 5) or valIdx
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                out.write((buffer shr bitsLeft) and 0xFF)
            }
        }
        return out.toByteArray().joinToString("") { "%02x".format(it) }
    }

    private class BencodeDecoder(private val data: ByteArray) {
        private var pos = 0
        var infoDictRange: Pair<Int, Int>? = null

        fun decode(): Any {
            if (pos >= data.size) error("Unexpected EOF")
            return when (data[pos].toInt().toChar()) {
                'i' -> decodeInt()
                'l' -> decodeList()
                'd' -> decodeDict()
                in '0'..'9' -> decodeBytes()
                else -> error("Invalid bencode token at $pos")
            }
        }

        private fun decodeInt(): Long {
            pos++ // skip 'i'
            val end = indexOf('e'.code.toByte(), pos)
            val num = data.copyOfRange(pos, end).toString(Charsets.US_ASCII).toLong()
            pos = end + 1
            return num
        }

        private fun decodeBytes(): ByteArray {
            val colon = indexOf(':'.code.toByte(), pos)
            val len = data.copyOfRange(pos, colon).toString(Charsets.US_ASCII).toInt()
            pos = colon + 1
            val slice = data.copyOfRange(pos, pos + len)
            pos += len
            return slice
        }

        private fun decodeList(): List<Any> {
            pos++ // skip 'l'
            val list = mutableListOf<Any>()
            while (pos < data.size && data[pos].toInt().toChar() != 'e') {
                list.add(decode())
            }
            pos++ // skip 'e'
            return list
        }

        private fun decodeDict(): Map<String, Any> {
            pos++ // skip 'd'
            val map = linkedMapOf<String, Any>()
            while (pos < data.size && data[pos].toInt().toChar() != 'e') {
                val key = decodeBytes().toString(Charsets.UTF_8)
                val valStart = pos
                val value = decode()
                if (key == "info" && infoDictRange == null) {
                    infoDictRange = valStart to pos
                }
                map[key] = value
            }
            pos++ // skip 'e'
            return map
        }

        private fun indexOf(target: Byte, start: Int): Int {
            for (i in start until data.size) {
                if (data[i] == target) return i
            }
            error("Delimiter not found")
        }
    }
}
