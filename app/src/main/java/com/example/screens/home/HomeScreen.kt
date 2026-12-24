package com.example.screens.home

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.components.DownloadProgressIndicator
import com.example.components.DownloadTaskCard
import com.example.components.DownloadXTopBar
import com.example.components.EmptyState
import com.example.components.FileCategoryChip
import com.example.components.UrlInputCard
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTaskModel
import com.example.domain.model.FileCategory
import com.example.ui.theme.MetricTextStyle
import com.example.ui.theme.appString
import com.example.util.Formatters

@Composable
fun HomeScreen(
    urlInput: String,
    downloads: List<DownloadTaskModel>,
    onUrlInputChange: (String) -> Unit,
    onAnalyzeClick: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenTaskDetails: (String) -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenTorrentAdd: () -> Unit,
    onOpenSettings: () -> Unit,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onRetryTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onRemoveTask: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val activeTasks = remember(downloads) {
        downloads.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
    }
    val aggregateSpeed = remember(activeTasks) {
        activeTasks.sumOf { it.downloadSpeedBytesPerSec }
    }
    val recentTasks = remember(downloads) { downloads.take(5) }
    val glowColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.11f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor, glowColor.copy(alpha = 0f)),
                        center = Offset(size.width * 0.85f, size.height * 0.05f),
                        radius = size.width * 0.75f
                    )
                )
            }
    ) {
        DownloadXTopBar(
            title = appString(R.string.app_name),
            subtitle = appString(R.string.home_subtitle),
            showBrandMark = true,
            actions = {
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("home_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = appString(R.string.nav_settings)
                    )
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                UrlInputCard(
                    value = urlInput,
                    onValueChange = onUrlInputChange,
                    onPaste = {
                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                        if (pasted.isNotEmpty()) {
                            onUrlInputChange(pasted)
                        }
                    },
                    onClear = { onUrlInputChange("") },
                    onAnalyze = { onAnalyzeClick(urlInput) }
                )
            }

            // Active transfers summary card
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onOpenDownloads)
                        .testTag("active_summary_card"),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    tonalElevation = 1.dp
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Speed,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = appString(R.string.home_active_summary),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "${activeTasks.size} active • ${downloads.count { it.status == DownloadStatus.COMPLETED }} completed",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = Formatters.formatSpeed(aggregateSpeed),
                                style = MetricTextStyle,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (activeTasks.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            val first = activeTasks.first()
                            DownloadProgressIndicator(
                                progress = first.progressFraction,
                                isActive = true
                            )
                        }
                    }
                }
            }

            // Torrent shortcut row
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenTorrentAdd)
                        .testTag("home_torrent_shortcut"),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = appString(R.string.home_torrent_shortcut),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Quick category chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = appString(R.string.home_quick_categories),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val quickCategories = listOf(
                            FileCategory.VIDEO,
                            FileCategory.AUDIO,
                            FileCategory.DOCUMENTS,
                            FileCategory.APK,
                            FileCategory.TORRENTS,
                            FileCategory.OTHER
                        )
                        items(quickCategories) { cat ->
                            FileCategoryChip(
                                category = cat,
                                selected = false,
                                onClick = {
                                    if (cat == FileCategory.TORRENTS) onOpenTorrentAdd()
                                    else onOpenCategory(cat)
                                }
                            )
                        }
                    }
                }
            }

            // Recent downloads
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = appString(R.string.home_recent_downloads),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (downloads.isNotEmpty()) {
                        Text(
                            text = appString(R.string.nav_downloads),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenDownloads)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (recentTasks.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Filled.CloudDownload,
                        title = appString(R.string.home_empty_title),
                        body = appString(R.string.home_empty_body)
                    )
                }
            } else {
                items(recentTasks, key = { it.id }) { task ->
                    DownloadTaskCard(
                        task = task,
                        onClick = { onOpenTaskDetails(task.id) },
                        onPause = { onPauseTask(task.id) },
                        onResume = { onResumeTask(task.id) },
                        onRetry = { onRetryTask(task.id) },
                        onCancel = { onCancelTask(task.id) },
                        onRemove = { onRemoveTask(task.id) }
                    )
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}
