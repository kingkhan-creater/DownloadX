package com.example.screens.analyzer

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.components.DownloadXTopBar
import com.example.components.ErrorState
import com.example.components.LoadingState
import com.example.domain.model.LanguagePreference
import com.example.resolver.AnalysisResult
import com.example.resolver.MediaRendition
import com.example.resolver.SupportStatus
import com.example.security.Redaction
import com.example.ui.AnalyzerUiState
import com.example.ui.theme.LocalLanguagePreference
import com.example.ui.theme.MetricTextStyle
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.appString
import com.example.util.Formatters

@Composable
fun LinkAnalyzerScreen(
    state: AnalyzerUiState,
    onBack: () -> Unit,
    onStartDownload: (AnalysisResult, String, MediaRendition?) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onOpenTorrentAdd: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val lang = LocalLanguagePreference.current

    Column(modifier = modifier.fillMaxSize()) {
        DownloadXTopBar(
            title = appString(R.string.analyzer_title),
            onBack = onBack
        )

        when (state) {
            is AnalyzerUiState.Idle -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = appString(R.string.home_empty_title),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            is AnalyzerUiState.Loading -> {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = Redaction.redactUrl(state.url),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                    Spacer(Modifier.height(12.dp))
                    LoadingState(message = appString(R.string.analyzer_loading))
                }
            }

            is AnalyzerUiState.Ready -> {
                val result = state.result
                var editableName by remember(result.originalUrl, result.fileName) {
                    mutableStateOf(result.fileName)
                }
                var selectedRendition by remember(result.renditions) {
                    mutableStateOf(result.renditions.firstOrNull { !it.isDrmProtected })
                }
                LaunchedEffect(result.fileName) {
                    editableName = result.fileName
                }

                val statusColor = when (result.supportStatus) {
                    SupportStatus.SUPPORTED_DIRECT, SupportStatus.SUPPORTED_STREAM -> StatusSuccess
                    SupportStatus.SUPPORTED_TORRENT_METADATA -> StatusInfo
                    SupportStatus.WEBPAGE_ONLY, SupportStatus.CLOUD_REQUIRES_AUTH -> StatusWarning
                    SupportStatus.DRM_UNSUPPORTED, SupportStatus.UNSUPPORTED, SupportStatus.ERROR -> StatusError
                }

                val statusIcon = when (result.supportStatus) {
                    SupportStatus.SUPPORTED_DIRECT, SupportStatus.SUPPORTED_STREAM -> Icons.Filled.CheckCircle
                    SupportStatus.DRM_UNSUPPORTED, SupportStatus.CLOUD_REQUIRES_AUTH -> Icons.Filled.Lock
                    SupportStatus.ERROR -> Icons.Filled.Warning
                    else -> Icons.Filled.Public
                }

                val explanation = if (lang == LanguagePreference.ROMAN_URDU) {
                    result.statusReasonUr
                } else {
                    result.statusReason
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Status banner
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = statusColor.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = statusIcon,
                                    contentDescription = null,
                                    tint = statusColor,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = result.supportStatus.name.replace('_', ' '),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = statusColor
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = explanation,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    // Metadata breakdown card
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MetadataRow(appString(R.string.analyzer_final_host), result.finalHost ?: "—")
                                MetadataRow(appString(R.string.analyzer_resource_type), result.resourceType.name)
                                MetadataRow(appString(R.string.analyzer_mime_type), result.mimeType ?: "Unknown")
                                MetadataRow(
                                    appString(R.string.analyzer_file_size),
                                    if (result.contentLengthBytes != null) Formatters.formatBytes(result.contentLengthBytes)
                                    else appString(R.string.analyzer_size_unknown)
                                )
                                MetadataRow(
                                    appString(R.string.analyzer_resume_support),
                                    if (result.supportsRange) appString(R.string.analyzer_yes) else appString(R.string.analyzer_no)
                                )
                                if (result.redirectCount > 0) {
                                    MetadataRow("Redirects", "${result.redirectCount} hop(s)")
                                }
                                if (result.httpStatusCode != null) {
                                    MetadataRow("HTTP Status", "${result.httpStatusCode}" + if (result.usedGetFallback) " (GET fallback)" else " (HEAD)")
                                }
                                if (result.durationSeconds != null) {
                                    MetadataRow("Duration", Formatters.formatDuration(result.durationSeconds))
                                }
                                if (!result.resolution.isNullOrBlank()) {
                                    MetadataRow("Resolution", result.resolution)
                                }
                                MetadataRow(appString(R.string.analyzer_original_url), Redaction.redactUrl(result.originalUrl))
                            }
                        }
                    }

                    // Filename editor if downloadable
                    if (result.canDownloadDirectly) {
                        item {
                            OutlinedTextField(
                                value = editableName,
                                onValueChange = { editableName = it },
                                label = { Text(appString(R.string.analyzer_filename_label)) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("analyzer_filename_input"),
                                shape = RoundedCornerShape(14.dp)
                            )
                        }
                    }

                    // Real parsed renditions (if HLS/DASH)
                    if (result.renditions.isNotEmpty()) {
                        item {
                            Text(
                                text = appString(R.string.analyzer_renditions_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        items(result.renditions, key = { it.id }) { rendition ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = !rendition.isDrmProtected) {
                                        selectedRendition = rendition
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selectedRendition?.id == rendition.id) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                } else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selectedRendition?.id == rendition.id) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = selectedRendition?.id == rendition.id,
                                        enabled = !rendition.isDrmProtected,
                                        onClick = { selectedRendition = rendition }
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = rendition.label,
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                        val meta = buildString {
                                            if (rendition.isAudioOnly) append("Audio only")
                                            if (rendition.codecs != null) {
                                                if (isNotEmpty()) append(" • ")
                                                append(rendition.codecs)
                                            }
                                            if (rendition.isDrmProtected) append(" • DRM Protected")
                                        }
                                        if (meta.isNotEmpty()) {
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Primary action
                    item {
                        if (result.canDownloadDirectly) {
                            Button(
                                onClick = { onStartDownload(result, editableName, selectedRendition) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("analyzer_download_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(appString(R.string.action_download))
                            }
                        } else if (result.supportStatus == SupportStatus.SUPPORTED_TORRENT_METADATA) {
                            Button(
                                onClick = { onOpenTorrentAdd(result.originalUrl) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("analyzer_open_torrent_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.Public, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(appString(R.string.action_add_torrent))
                            }
                        } else if (result.supportStatus == SupportStatus.WEBPAGE_ONLY ||
                            result.supportStatus == SupportStatus.CLOUD_REQUIRES_AUTH
                        ) {
                            val target = result.finalUrl.ifBlank { result.originalUrl }
                            Button(
                                onClick = { onOpenInBrowser(target) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("analyzer_detect_in_browser_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.Public, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(appString(R.string.action_detect_in_browser))
                            }
                        } else if (result.supportStatus == SupportStatus.ERROR) {
                            ErrorState(
                                title = "Unable to Download",
                                explanation = explanation
                            )
                        }
                    }

                    // Secondary actions: Open in Browser, Copy, Share
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val linkForActions = result.finalUrl.ifBlank { result.originalUrl }
                            if (linkForActions.startsWith("http")) {
                                OutlinedButton(
                                    onClick = { onOpenInBrowser(linkForActions) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("analyzer_open_browser_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(appString(R.string.action_open_browser))
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(linkForActions))
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("analyzer_copy_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = appString(R.string.action_copy_link), modifier = Modifier.size(18.dp))
                            }
                            val shareTitle = appString(R.string.action_share)
                            OutlinedButton(
                                onClick = {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, linkForActions)
                                    }
                                    context.startActivity(Intent.createChooser(send, shareTitle))
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("analyzer_share_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = shareTitle, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun MetadataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(116.dp)
        )
        SelectionContainer(modifier = Modifier.weight(1f)) {
            Text(
                text = value,
                style = MetricTextStyle,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
