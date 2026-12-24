package com.example.screens.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.components.DownloadXTopBar
import com.example.components.ThemePreferenceSelector
import com.example.data.preferences.AppSettings
import com.example.domain.model.LanguagePreference
import com.example.domain.model.ThemePreference
import com.example.ui.theme.MetricTextStyle
import com.example.ui.theme.appString
import com.example.util.Formatters

@Composable
fun SettingsScreen(
    settings: AppSettings,
    storageStats: Pair<Long, Long>,
    readableDestination: String,
    onThemeChange: (ThemePreference) -> Unit,
    onLanguageChange: (LanguagePreference) -> Unit,
    onMaxConcurrentChange: (Int) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onMobileWarningChange: (Boolean) -> Unit,
    onSpeedLimitChange: (Long) -> Unit,
    onUploadLimitChange: (Long) -> Unit,
    onNotificationsChange: (Boolean) -> Unit,
    onCrashOptInChange: (Boolean) -> Unit,
    onDestinationPicked: (Uri) -> Unit,
    onClearTempFiles: () -> Unit,
    onClearBrowserHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) onDestinationPicked(uri)
    }

    val speedOptions = listOf(
        0L to appString(R.string.settings_unlimited),
        512_000L to "500 KB/s",
        1_048_576L to "1 MB/s",
        5_242_880L to "5 MB/s"
    )

    Column(modifier = modifier.fillMaxSize()) {
        DownloadXTopBar(title = appString(R.string.settings_title))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Appearance
            item {
                SettingsSectionCard(title = appString(R.string.settings_appearance)) {
                    ThemePreferenceSelector(
                        selected = settings.theme,
                        onSelect = onThemeChange
                    )
                }
            }

            // Language
            item {
                SettingsSectionCard(title = appString(R.string.settings_language)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            LanguagePreference.ENGLISH to "English",
                            LanguagePreference.ROMAN_URDU to "Roman Urdu",
                            LanguagePreference.SYSTEM to "System"
                        ).forEach { (pref, label) ->
                            FilterChip(
                                selected = settings.language == pref,
                                onClick = { onLanguageChange(pref) },
                                label = { Text(label) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("lang_chip_${pref.name.lowercase()}"),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                }
            }

            // Download settings
            item {
                SettingsSectionCard(title = appString(R.string.settings_downloads)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(appString(R.string.settings_concurrent))
                            Text("${settings.maxConcurrentDownloads}", style = MetricTextStyle, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(
                            value = settings.maxConcurrentDownloads.toFloat(),
                            onValueChange = { onMaxConcurrentChange(it.toInt()) },
                            valueRange = 1f..6f,
                            steps = 4
                        )
                        SwitchRow(
                            label = appString(R.string.settings_wifi_only),
                            checked = settings.wifiOnly,
                            onCheckedChange = onWifiOnlyChange,
                            testTag = "wifi_only_switch"
                        )
                        SwitchRow(
                            label = appString(R.string.settings_mobile_warning),
                            checked = settings.mobileDataWarning,
                            onCheckedChange = onMobileWarningChange
                        )
                        Text(
                            text = "${appString(R.string.settings_destination)}: $readableDestination",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = { folderPicker.launch(null) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(appString(R.string.settings_destination))
                        }
                    }
                }
            }

            // Speed limiter
            item {
                SettingsSectionCard(title = appString(R.string.settings_speed_limit)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            speedOptions.forEach { (bps, label) ->
                                FilterChip(
                                    selected = settings.globalSpeedLimitBytesPerSec == bps,
                                    onClick = { onSpeedLimitChange(bps) },
                                    label = { Text(label) },
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }
                        Text(appString(R.string.settings_upload_limit), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(0L to "∞", 256_000L to "250 KB/s", 512_000L to "500 KB/s").forEach { (bps, label) ->
                                FilterChip(
                                    selected = settings.torrentUploadLimitBytesPerSec == bps,
                                    onClick = { onUploadLimitChange(bps) },
                                    label = { Text(label) },
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Notifications & Browser
            item {
                SettingsSectionCard(title = appString(R.string.settings_notifications)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SwitchRow(
                            label = appString(R.string.settings_notifications),
                            checked = settings.notificationsEnabled,
                            onCheckedChange = onNotificationsChange
                        )
                        OutlinedButton(
                            onClick = onClearBrowserHistory,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(appString(R.string.browser_clear_data))
                        }
                    }
                }
            }

            // Storage
            item {
                SettingsSectionCard(title = appString(R.string.settings_storage)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Downloaded files: ${Formatters.formatBytes(storageStats.first)}",
                            style = MetricTextStyle
                        )
                        Text(
                            text = "Temporary cache: ${Formatters.formatBytes(storageStats.second)}",
                            style = MetricTextStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onClearTempFiles,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(appString(R.string.settings_clear_temp))
                        }
                    }
                }
            }

            // Privacy & About
            item {
                SettingsSectionCard(title = appString(R.string.settings_privacy)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = appString(R.string.settings_privacy_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SwitchRow(
                            label = "Optional Firebase Crash Diagnostics (opt-in)",
                            checked = settings.firebaseCrashOptIn,
                            onCheckedChange = onCrashOptInChange
                        )
                        Text(
                            text = "DownloadX v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            style = MetricTextStyle,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = appString(R.string.settings_ads_status),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}
