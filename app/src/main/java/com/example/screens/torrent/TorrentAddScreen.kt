package com.example.screens.torrent

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.components.DownloadXTopBar
import com.example.components.ErrorState
import com.example.data.local.entities.TorrentTaskEntity
import com.example.torrent.TorrentMetadata
import com.example.ui.theme.MetricTextStyle
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.appString
import com.example.util.Formatters

@Composable
fun TorrentAddScreen(
    initialMagnet: String?,
    parsedPreview: TorrentMetadata?,
    errorMessage: String?,
    savedTorrents: List<TorrentTaskEntity>,
    onBack: () -> Unit,
    onParseMagnet: (String) -> Unit,
    onParseTorrentBytes: (ByteArray, String) -> Unit,
    onSaveParsed: ((String) -> Unit) -> Unit,
    onOpenTorrentDetails: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var magnetInput by remember(initialMagnet) { mutableStateOf(initialMagnet.orEmpty()) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null && bytes.isNotEmpty()) {
                    onParseTorrentBytes(bytes, uri.lastPathSegment ?: "selected.torrent")
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        DownloadXTopBar(
            title = appString(R.string.torrent_add_title),
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Honest scope notice
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = StatusWarning.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.35f))
                ) {
                    Row(modifier = Modifier.padding(14.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = StatusWarning,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = appString(R.string.torrent_honest_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = appString(R.string.torrent_legal_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Magnet input & SAF .torrent picker
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = magnetInput,
                            onValueChange = { magnetInput = it },
                            label = { Text(appString(R.string.torrent_magnet_label)) },
                            placeholder = { Text("magnet:?xt=urn:btih:...") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("torrent_magnet_input"),
                            shape = RoundedCornerShape(14.dp),
                            maxLines = 3
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { filePicker.launch(arrayOf("application/x-bittorrent", "*/*")) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("pick_torrent_file_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(appString(R.string.action_pick_torrent))
                            }
                            Button(
                                onClick = { onParseMagnet(magnetInput) },
                                enabled = magnetInput.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("parse_magnet_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(appString(R.string.torrent_parse_button))
                            }
                        }
                    }
                }
            }

            if (errorMessage != null) {
                item {
                    ErrorState(title = "Parse Error", explanation = errorMessage)
                }
            }

            if (parsedPreview != null) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(parsedPreview.name, style = MaterialTheme.typography.titleMedium)
                            Text("InfoHash: ${parsedPreview.infoHash}", style = MetricTextStyle)
                            Text(
                                "Size: ${Formatters.formatBytes(parsedPreview.totalSizeBytes)} • Files: ${parsedPreview.files.size} • Trackers: ${parsedPreview.trackers.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = { onSaveParsed(onOpenTorrentDetails) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("save_torrent_metadata_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(appString(R.string.action_save))
                            }
                        }
                    }
                }
            }

            if (savedTorrents.isNotEmpty()) {
                item {
                    Text(
                        text = "Saved Torrent Metadata (${savedTorrents.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                items(savedTorrents, key = { it.id }) { entity ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenTorrentDetails(entity.id) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Public,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entity.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                Text(
                                    text = "${entity.infoHash.take(12)}… • ${Formatters.formatBytes(entity.totalSizeBytes)}",
                                    style = MetricTextStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
