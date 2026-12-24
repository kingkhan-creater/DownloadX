package com.example.security

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Ephemeral in-memory headers from the user's own active built-in browser tab
 * (used only when the user explicitly confirms downloading a file from that page).
 * Never logged, never persisted to Room, never uploaded.
 */
data class RequestSessionHeaders(
    val referer: String? = null,
    val cookie: String? = null
)

/**
 * Provides hardened OkHttpClient instances with system TLS verification enabled,
 * strict timeouts, and no trust-all certificate overrides.
 */
object NetworkSecurityConfig {
    const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    const val DEFAULT_ACCEPT_LANGUAGE = "en-US,en;q=0.9"

    fun createAnalysisClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    fun createDownloadClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .build()
}
