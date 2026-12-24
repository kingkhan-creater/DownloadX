package com.example.download

import java.util.Locale

object FilenameSanitizer {
    private const val MAX_FILENAME_LENGTH = 180
    private val illegalChars = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F]""")
    private val reservedNames = setOf(
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
    )

    fun sanitize(rawName: String?, fallback: String = "download.bin"): String {
        val cleaned = rawName
            ?.replace("\\", "/")
            ?.substringAfterLast("/")
            ?.replace("..", "_")
            ?.replace(illegalChars, "_")
            ?.trim()
            ?.trim('.')
            .orEmpty()

        val base = if (cleaned.isEmpty()) fallback else cleaned
        val dotIndex = base.lastIndexOf('.')
        val stem = if (dotIndex > 0) base.substring(0, dotIndex) else base
        val ext = if (dotIndex > 0 && dotIndex < base.lastIndex) base.substring(dotIndex) else ""

        val safeStem = if (stem.uppercase(Locale.US) in reservedNames) "${stem}_file" else stem
        val combined = "$safeStem$ext"
        return if (combined.length <= MAX_FILENAME_LENGTH) {
            combined
        } else {
            val allowedStemLen = (MAX_FILENAME_LENGTH - ext.length).coerceAtLeast(16)
            safeStem.take(allowedStemLen) + ext
        }
    }

    fun parseContentDispositionFilename(header: String?): String? {
        if (header.isNullOrBlank()) return null
        // RFC 5987 filename*=UTF-8''...
        val utf8Match = Regex("""filename\*\s*=\s*(?:UTF-8|utf-8)''([^;\r\n]+)""").find(header)
        if (utf8Match != null) {
            val encoded = utf8Match.groupValues[1].trim().trim('"')
            return runCatching {
                java.net.URLDecoder.decode(encoded, Charsets.UTF_8.name())
            }.getOrNull()?.let { sanitize(it) }
        }
        val standardMatch = Regex("""filename\s*=\s*"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE).find(header)
        if (standardMatch != null) {
            return sanitize(standardMatch.groupValues[1])
        }
        return null
    }

    fun extractFilenameFromUrl(url: String): String? {
        val withoutQuery = url.substringBefore('?').substringBefore('#')
        val segment = withoutQuery.substringAfterLast('/')
        if (segment.isBlank() || segment.contains(':')) return null
        val decoded = runCatching {
            java.net.URLDecoder.decode(segment, Charsets.UTF_8.name())
        }.getOrDefault(segment)
        return sanitize(decoded).takeIf { it.isNotBlank() && it != "download.bin" }
    }

    fun ensureUniqueName(existingNames: Set<String>, candidate: String): String {
        val safe = sanitize(candidate)
        if (safe !in existingNames) return safe
        val dot = safe.lastIndexOf('.')
        val stem = if (dot > 0) safe.substring(0, dot) else safe
        val ext = if (dot > 0) safe.substring(dot) else ""
        var counter = 1
        while (counter < 10_000) {
            val next = "$stem ($counter)$ext"
            if (next !in existingNames) return next
            counter++
        }
        return "${stem}_${System.currentTimeMillis()}$ext"
    }
}
