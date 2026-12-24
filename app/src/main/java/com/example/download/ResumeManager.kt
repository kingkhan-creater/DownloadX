package com.example.download

import java.io.File

/**
 * Validates HTTP Range resume headers and validators (ETag / Last-Modified)
 * so partial files are only appended when it is strictly safe to do so.
 */
object ResumeManager {
    data class ResumePlan(
        val canAttemptResume: Boolean,
        val startByte: Long,
        val ifRangeValidator: String?
    )

    fun buildPlan(
        tempFile: File?,
        supportsRange: Boolean,
        etag: String?,
        lastModified: String?
    ): ResumePlan {
        if (tempFile == null || !tempFile.exists() || tempFile.length() <= 0L || !supportsRange) {
            return ResumePlan(canAttemptResume = false, startByte = 0L, ifRangeValidator = null)
        }
        val validator = etag?.takeIf { it.isNotBlank() && !it.startsWith("W/") }
            ?: lastModified?.takeIf { it.isNotBlank() }
        return ResumePlan(
            canAttemptResume = true,
            startByte = tempFile.length(),
            ifRangeValidator = validator
        )
    }

    /**
     * Parses `Content-Range: bytes <start>-<end>/<total|*>`.
     * Returns pair(start, totalOrNull) or null if malformed.
     */
    fun parseContentRange(header: String?): Pair<Long, Long?>? {
        if (header.isNullOrBlank()) return null
        val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE).matchEntire(header.trim())
            ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        if (end < start) return null
        val total = match.groupValues[3].takeIf { it != "*" }?.toLongOrNull()
        return start to total
    }

    fun isSafeToAppend(
        responseCode: Int,
        expectedStartByte: Long,
        contentRangeHeader: String?,
        expectedEtag: String?,
        responseEtag: String?
    ): Boolean {
        if (responseCode != 206) return false
        val range = parseContentRange(contentRangeHeader) ?: return false
        if (range.first != expectedStartByte) return false
        if (!expectedEtag.isNullOrBlank() && !responseEtag.isNullOrBlank() && expectedEtag != responseEtag) {
            return false
        }
        return true
    }
}
