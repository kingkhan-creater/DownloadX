package com.example.security

import android.net.Uri
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Redacts sensitive query strings, signed tokens, cookies, and credentials
 * before logging, persisting diagnostics, or showing safe host summaries.
 */
object Redaction {
    private val sensitiveParams = setOf(
        "token", "access_token", "auth", "authorization", "sig", "signature",
        "key", "api_key", "apikey", "expires", "expiry", "x-amz-signature",
        "x-amz-credential", "x-amz-security-token", "policy", "cookie",
        "session", "sessionid", "sid", "password", "pass", "secret", "id", "uid"
    )

    fun redactUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("magnet:", ignoreCase = true)) {
            val idx = trimmed.indexOf('?')
            return if (idx > 0) trimmed.substring(0, idx) + "?[redacted]" else trimmed
        }
        val httpUrl = trimmed.toHttpUrlOrNull()
        if (httpUrl != null) {
            val builder = httpUrl.newBuilder()
            for (name in httpUrl.queryParameterNames) {
                if (name.lowercase() in sensitiveParams || name.lowercase().contains("token") || name.lowercase().contains("sig")) {
                    builder.setQueryParameter(name, "[redacted]")
                }
            }
            return builder.build().toString()
        }
        val qIdx = trimmed.indexOf('?')
        return if (qIdx > 0) trimmed.substring(0, qIdx) + "?[redacted]" else trimmed
    }

    fun stripQuery(rawUrl: String): String {
        val qIdx = rawUrl.indexOf('?')
        val hIdx = rawUrl.indexOf('#')
        val cut = listOf(qIdx, hIdx).filter { it >= 0 }.minOrNull()
        return if (cut != null) rawUrl.substring(0, cut) else rawUrl
    }

    fun extractSafeHost(rawUrl: String): String? {
        val httpUrl = rawUrl.toHttpUrlOrNull()
        if (httpUrl != null) return httpUrl.host
        return try {
            Uri.parse(rawUrl).host?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun redactHeaders(headers: Map<String, String>): Map<String, String> =
        headers.mapValues { (key, value) ->
            when (key.lowercase()) {
                "cookie", "set-cookie", "authorization", "proxy-authorization", "x-api-key" -> "[redacted]"
                else -> value
            }
        }
}
