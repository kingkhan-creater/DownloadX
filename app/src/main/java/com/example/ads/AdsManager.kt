package com.example.ads

import android.content.Context

/**
 * Centralized ads isolation layer for DownloadX.
 *
 * Ads are strictly DISABLED in v1.0.0:
 * - No ad SDK dependencies are included in Gradle.
 * - No ad network requests are made.
 * - No visible ad placeholders are rendered.
 *
 * If monetization is introduced in a future release, integrate the chosen SDK
 * exclusively inside this class and keep placements out of permission prompts,
 * error dialogs, and download confirmation sheets.
 */
object AdsManager {
    const val ADS_ENABLED: Boolean = false

    fun initialize(context: Context) {
        if (!ADS_ENABLED) return
        // Future ad SDK initialization belongs exclusively here.
    }

    fun shouldShowBanner(): Boolean = ADS_ENABLED
    fun shouldShowInterstitial(): Boolean = ADS_ENABLED
}
