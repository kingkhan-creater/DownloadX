package com.example.screens.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.components.DownloadProgressIndicator
import com.example.components.DownloadXTopBar
import com.example.components.ErrorState
import com.example.components.statusTint
import com.example.data.local.entities.SpeedSampleEntity
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTaskModel
import com.example.files.FileRepository
import com.example.security.Redaction
import com.example.ui.theme.MetricTextStyle
import com.example.ui.theme.appString
import com.example.util.Formatters

@Composable
fun DownloadDetailsScreen(
    task: DownloadTaskModel?,
    speedSamples: List<SpeedSampleEntity>,
    fileRepository: FileRepository,
    onBack: () -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(modifier = modifier.fillMaxSize()) {
        DownloadXTopBar(
            title = appString(R.string.details_title),
            onBack = onBack
        )

        if (task == null) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text("Download record not found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }

        val tint = statusTint(task.status)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = task.fileName,
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "${task.status.name} • ${task.finalUrlHost ?: "local"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tint
                        )
                        DownloadProgressIndicator(
                            progress = task.progressFraction,
                            isActive = task.status == DownloadStatus.DOWNLOADING,
                            color = tint
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "${Formatters.formatBytes(task.downloadedBytes)} / ${Formatters.formatBytes(task.totalBytes)}",
                                style = MetricTextStyle
                            )
                            Text(
                                text = Formatters.formatSpeed(task.downloadSpeedBytesPerSec),
                                style = MetricTextStyle,
                                color = tint
                            )
                        }
                    }
                }
            }

            // Action row
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (task.status) {
                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                            Button(
                                onClick = { onPause(task.id) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.Pause, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(appString(R.string.action_pause))
                            }
                            OutlinedButton(
                                onClick = { onCancel(task.id) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(appString(R.string.action_cancel))
                            }
                        }
                        DownloadStatus.PAUSED -> {
                            Button(
                                onClick = { onResume(task.id) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(appString(R.string.action_resume))
                            }
                            OutlinedButton(
                                onClick = { onCancel(task.id) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(appString(R.string.action_cancel))
                            }
                        }
                        DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                            Button(
                                onClick = { onRetry(task.id) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(appString(R.string.action_retry))
                            }
                        }
                        DownloadStatus.COMPLETED -> {
                            val saveUri = task.saveUri
                            if (saveUri != null) {
                                Button(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(fileRepository.openFileIntent(saveUri, task.mimeType))
                                        }
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Filled.OpenInNew, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(appString(R.string.action_open))
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(fileRepository.shareFileIntent(saveUri, task.mimeType, task.fileName))
                                        }
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(appString(R.string.action_share))
                                }
                            }
                        }
                        else -> Unit
                    }
                }
            }

            if (!task.errorMessageSafe.isNullOrBlank()) {
                item {
                    ErrorState(
                        title = task.errorCode ?: "Status Notice",
                        explanation = task.errorMessageSafe
                    )
                }
            }

            // Local speed history sparkline chart
            if (speedSamples.size >= 2) {
                item {
                    val ordered = speedSamples.reversed()
                    val lineColor = MaterialTheme.colorScheme.primary
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = appString(R.string.details_speed_history),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(12.dp))
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(96.dp)
                            ) {
                                val maxSpeed = (ordered.maxOf { it.bytesPerSec }).coerceAtLeast(1L).toFloat()
                                val stepX = if (ordered.size > 1) size.width / (ordered.size - 1) else size.width
                                val path = Path()
                                ordered.forEachIndexed { idx, sample ->
                                    val x = idx * stepX
                                    val y = size.height - ((sample.bytesPerSec / maxSpeed) * (size.height - 8f)) - 4f
                                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                }
                                drawPath(
                                    path = path,
                                    color = lineColor,
                                    style = Stroke(width = 4f, cap = StrokeCap.Round)
                                )
                                val last = ordered.last()
                                drawCircle(
                                    color = lineColor,
                                    radius = 6f,
                                    center = Offset(
                                        size.width,
                                        size.height - ((last.bytesPerSec / maxSpeed) * (size.height - 8f)) - 4f
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // Redacted diagnostics card
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = appString(R.string.details_diagnostic),
                            style = MaterialTheme.typography.titleMedium
                        )
                        DetailLine("Host", task.finalUrlHost ?: "—")
                        DetailLine("Redacted URL", Redaction.redactUrl(task.sourceUrl))
                        DetailLine("Type", task.resourceType.name)
                        DetailLine("MIME", task.mimeType ?: "Unknown")
                        DetailLine("Range Resume", if (task.supportsRange) "Supported" else "No")
                        DetailLine("ETag", task.etag ?: "—")
                        DetailLine("Retries", "${task.retryCount}")
                        DetailLine("Created", Formatters.formatDate(task.createdAt))
                        task.completedAt?.let { DetailLine("Completed", Formatters.formatDate(it)) }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(108.dp))
        Text(value, style = MetricTextStyle, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
    }
}
