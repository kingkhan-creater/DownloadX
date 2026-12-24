package com.example.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTaskModel
import com.example.ui.theme.MetricTextStyle
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.appString
import com.example.util.Formatters

@Composable
fun DownloadTaskCard(
    task: DownloadTaskModel,
    onClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val statusColor = statusTint(task.status)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("download_task_card_${task.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon(task.category),
                        contentDescription = task.category.label,
                        tint = statusColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.fileName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append(task.finalUrlHost ?: task.resourceType.name)
                            append(" • ")
                            append(task.status.name.lowercase().replaceFirstChar { it.uppercase() })
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                when (task.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        IconButton(
                            onClick = onPause,
                            modifier = Modifier.testTag("task_pause_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Pause,
                                contentDescription = appString(R.string.action_pause),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    DownloadStatus.PAUSED -> {
                        IconButton(
                            onClick = onResume,
                            modifier = Modifier.testTag("task_resume_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = appString(R.string.action_resume),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                        IconButton(
                            onClick = onRetry,
                            modifier = Modifier.testTag("task_retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = appString(R.string.action_retry),
                                tint = StatusWarning
                            )
                        }
                    }
                    else -> Unit
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("task_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "More actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(appString(R.string.action_details)) },
                            leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onClick()
                            }
                        )
                        if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED || task.status == DownloadStatus.PAUSED) {
                            DropdownMenuItem(
                                text = { Text(appString(R.string.action_cancel)) },
                                leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onCancel()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(appString(R.string.action_remove)) },
                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRemove()
                            }
                        )
                    }
                }
            }

            if (task.status != DownloadStatus.COMPLETED) {
                Spacer(Modifier.height(10.dp))
                DownloadProgressIndicator(
                    progress = task.progressFraction,
                    isActive = task.status == DownloadStatus.DOWNLOADING,
                    color = statusColor
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val bytesLabel = if (task.totalBytes != null) {
                    "${Formatters.formatBytes(task.downloadedBytes)} / ${Formatters.formatBytes(task.totalBytes)}"
                } else {
                    "${Formatters.formatBytes(task.downloadedBytes)} / ${appString(R.string.analyzer_size_unknown)}"
                }
                Text(
                    text = bytesLabel,
                    style = MetricTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val rightLabel = when (task.status) {
                    DownloadStatus.DOWNLOADING -> {
                        val pct = task.progressFraction?.let { "${(it * 100).toInt()}% • " }.orEmpty()
                        val eta = Formatters.formatEta(task.remainingBytes, task.downloadSpeedBytesPerSec)
                        "$pct${Formatters.formatSpeed(task.downloadSpeedBytesPerSec)} • ETA $eta"
                    }
                    DownloadStatus.COMPLETED -> "100%"
                    else -> task.progressFraction?.let { "${(it * 100).toInt()}%" }.orEmpty()
                }
                if (rightLabel.isNotEmpty()) {
                    Text(
                        text = rightLabel,
                        style = MetricTextStyle,
                        color = statusColor
                    )
                }
            }

            if (!task.errorMessageSafe.isNullOrBlank() &&
                (task.status == DownloadStatus.FAILED || task.status == DownloadStatus.QUEUED)
            ) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = task.errorMessageSafe,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (task.status == DownloadStatus.FAILED) StatusError else StatusWarning,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

fun statusTint(status: DownloadStatus): Color = when (status) {
    DownloadStatus.DOWNLOADING -> StatusInfo
    DownloadStatus.COMPLETED -> StatusSuccess
    DownloadStatus.PAUSED, DownloadStatus.QUEUED, DownloadStatus.ANALYZING -> StatusWarning
    DownloadStatus.FAILED, DownloadStatus.CANCELED -> StatusError
}
