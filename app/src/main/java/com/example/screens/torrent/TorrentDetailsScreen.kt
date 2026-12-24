package com.example.screens.torrent

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.components.DownloadXTopBar
import com.example.data.local.entities.TorrentTaskEntity
import com.example.torrent.TorrentFileEntry
import com.example.ui.theme.MetricTextStyle
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.appString
import com.example.util.Formatters

@Composable
fun TorrentDetailsScreen(
    entity: TorrentTaskEntity?,
    files: List<TorrentFileEntry>,
    onBack: () -> Unit,
    onToggleSeeding: (String, Boolean) -> Unit,
    onDownloadWebSeed: (String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(modifier = modifier.fillMaxSize()) {
        DownloadXTopBar(
            title = appString(R.string.torrent_details_title),
            onBack = onBack
        )

        if (entity == null) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text("Torrent metadata entry not found.")
            }
            return@Column
        }

        val trackers = entity.trackersJoined.lineSequence().filter { it.isNotBlank() }.toList()
        val webSeeds = entity.webSeedsJoined.lineSequence().filter { it.isNotBlank() }.toList()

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
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(entity.name, style = MaterialTheme.typography.titleLarge)
                        Text("InfoHash: ${entity.infoHash}", style = MetricTextStyle, color = MaterialTheme.colorScheme.primary)
                        Text(
                            "Total Size: ${Formatters.formatBytes(entity.totalSizeBytes)} • Files: ${files.size} • Trackers: ${trackers.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Status: ${entity.status} (P2P engine not bundled in v1 — no fake peer data shown)",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarning
                        )
                    }
                }
            }

            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(appString(R.string.torrent_seeding_toggle), modifier = Modifier.weight(1f))
                        Switch(
                            checked = entity.seedingEnabled,
                            onCheckedChange = { onToggleSeeding(entity.id, it) }
                        )
                    }
                }
            }

            if (webSeeds.isNotEmpty()) {
                item {
                    Button(
                        onClick = { onDownloadWebSeed(webSeeds.first()) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(appString(R.string.torrent_download_webseed))
                    }
                }
            }

            if (entity.isMagnet) {
                item {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(entity.sourceRef)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(appString(R.string.torrent_open_external))
                    }
                }
            }

            if (files.isNotEmpty()) {
                item { Text("Files (${files.size})", style = MaterialTheme.typography.titleMedium) }
                items(files, key = { it.index }) { f ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(f.path, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text(Formatters.formatBytes(f.sizeBytes), style = MetricTextStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            if (trackers.isNotEmpty()) {
                item { Text("Trackers (${trackers.size})", style = MaterialTheme.typography.titleMedium) }
                items(trackers.take(15)) { tr ->
                    Text(tr, style = MetricTextStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            item {
                OutlinedButton(
                    onClick = {
                        onRemove(entity.id)
                        onBack()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = StatusError)
                    Spacer(Modifier.width(8.dp))
                    Text(appString(R.string.action_remove), color = StatusError)
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
