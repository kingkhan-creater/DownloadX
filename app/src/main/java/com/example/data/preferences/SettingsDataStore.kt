package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.LanguagePreference
import com.example.domain.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "downloadx_settings")

data class AppSettings(
    val theme: ThemePreference = ThemePreference.DARK,
    val language: LanguagePreference = LanguagePreference.ENGLISH,
    val maxConcurrentDownloads: Int = 3,
    val wifiOnly: Boolean = false,
    val mobileDataWarning: Boolean = true,
    val globalSpeedLimitBytesPerSec: Long = 0L,
    val torrentUploadLimitBytesPerSec: Long = 0L,
    val notificationsEnabled: Boolean = true,
    val completedNotificationEnabled: Boolean = true,
    val maxRetryCount: Int = 3,
    val safTreeUri: String? = null,
    val onboardingCompleted: Boolean = false,
    val firebaseCrashOptIn: Boolean = false
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val LANGUAGE = stringPreferencesKey("language")
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val MOBILE_DATA_WARNING = booleanPreferencesKey("mobile_data_warning")
        val GLOBAL_SPEED_LIMIT = longPreferencesKey("global_speed_limit_bps")
        val TORRENT_UPLOAD_LIMIT = longPreferencesKey("torrent_upload_limit_bps")
        val NOTIFICATIONS = booleanPreferencesKey("notifications_enabled")
        val COMPLETED_NOTIF = booleanPreferencesKey("completed_notif_enabled")
        val MAX_RETRY = intPreferencesKey("max_retry_count")
        val SAF_TREE_URI = stringPreferencesKey("saf_tree_uri")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_completed")
        val FIREBASE_CRASH_OPT_IN = booleanPreferencesKey("firebase_crash_opt_in")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            theme = prefs[Keys.THEME]?.let { runCatching { ThemePreference.valueOf(it) }.getOrNull() }
                ?: ThemePreference.DARK,
            language = prefs[Keys.LANGUAGE]?.let { runCatching { LanguagePreference.valueOf(it) }.getOrNull() }
                ?: LanguagePreference.ENGLISH,
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT] ?: 3).coerceIn(1, 6),
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            mobileDataWarning = prefs[Keys.MOBILE_DATA_WARNING] ?: true,
            globalSpeedLimitBytesPerSec = (prefs[Keys.GLOBAL_SPEED_LIMIT] ?: 0L).coerceAtLeast(0L),
            torrentUploadLimitBytesPerSec = (prefs[Keys.TORRENT_UPLOAD_LIMIT] ?: 0L).coerceAtLeast(0L),
            notificationsEnabled = prefs[Keys.NOTIFICATIONS] ?: true,
            completedNotificationEnabled = prefs[Keys.COMPLETED_NOTIF] ?: true,
            maxRetryCount = (prefs[Keys.MAX_RETRY] ?: 3).coerceIn(0, 8),
            safTreeUri = prefs[Keys.SAF_TREE_URI],
            onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
            firebaseCrashOptIn = prefs[Keys.FIREBASE_CRASH_OPT_IN] ?: false
        )
    }

    suspend fun setTheme(theme: ThemePreference) {
        context.settingsDataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setLanguage(language: LanguagePreference) {
        context.settingsDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setMaxConcurrent(limit: Int) {
        context.settingsDataStore.edit { it[Keys.MAX_CONCURRENT] = limit.coerceIn(1, 6) }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun setMobileDataWarning(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.MOBILE_DATA_WARNING] = enabled }
    }

    suspend fun setGlobalSpeedLimit(bytesPerSec: Long) {
        context.settingsDataStore.edit { it[Keys.GLOBAL_SPEED_LIMIT] = bytesPerSec.coerceAtLeast(0L) }
    }

    suspend fun setTorrentUploadLimit(bytesPerSec: Long) {
        context.settingsDataStore.edit { it[Keys.TORRENT_UPLOAD_LIMIT] = bytesPerSec.coerceAtLeast(0L) }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.NOTIFICATIONS] = enabled }
    }

    suspend fun setSafTreeUri(uri: String?) {
        context.settingsDataStore.edit {
            if (uri == null) it.remove(Keys.SAF_TREE_URI) else it[Keys.SAF_TREE_URI] = uri
        }
    }

    suspend fun setOnboardingCompleted(done: Boolean) {
        context.settingsDataStore.edit { it[Keys.ONBOARDING_DONE] = done }
    }

    suspend fun setFirebaseCrashOptIn(optIn: Boolean) {
        context.settingsDataStore.edit { it[Keys.FIREBASE_CRASH_OPT_IN] = optIn }
    }
}
