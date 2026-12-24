package com.example.data.remote

import android.content.Context
import android.util.Log

/**
 * Optional, privacy-first Firebase initialization placeholder.
 *
 * DownloadX is local-first and works completely without a Firebase project,
 * google-services.json, or user sign-in. Downloaded files, browsing history,
 * full URLs, signed query strings, cookies, and credentials are never uploaded.
 */
object FirebaseInitializer {
    private const val TAG = "DownloadXFirebase"

    data class Status(
        val isConfigured: Boolean,
        val crashReportingOptIn: Boolean
    )

    fun initialize(context: Context, crashReportingOptIn: Boolean = false): Status {
        val hasGoogleServicesConfig = runCatching {
            val resId = context.resources.getIdentifier("google_app_id", "string", context.packageName)
            resId != 0
        }.getOrDefault(false)

        if (!hasGoogleServicesConfig) {
            Log.i(TAG, "Firebase config not present; running in local-only mode.")
        }
        return Status(
            isConfigured = hasGoogleServicesConfig,
            crashReportingOptIn = crashReportingOptIn && hasGoogleServicesConfig
        )
    }
}
