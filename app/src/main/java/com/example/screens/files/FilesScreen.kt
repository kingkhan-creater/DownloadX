package com.example.screens.files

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.components.DownloadXTopBar
import com.example.components.EmptyState
import com.example.components.FileCategoryChip
import com.example.components.categoryIcon
import com.example.domain.model.FileCategory
import com.example.files.FileRepository
import com.example.files.LocalFileItem
import com.example.ui.theme.MetricTextStyle
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.appString
import com.example.util.Formatters

@Composable
fun FilesScreen(
    files: List<LocalFileItem>,
    selectedCategory: FileCategory,
    fileRepository: FileRepository,
    onCategoryChange: (FileCategory) -> Unit,
    onRefresh: () -> Unit,
    onRename: (LocalFileItem, String) -> Unit,
    onDelete: (LocalFileItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var isGridView by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<LocalFileItem?>(null) }
    var deleteTarget by remember { mutableStateOf<LocalFileItem?>(null) }
    var apkWarningTarget by remember { mutableStateOf<LocalFileItem?>(null) }

    val filtered = remember(files, selectedCategory, query) {
        files.filter { item ->
            (selectedCategory == FileCategory.ALL || item.category == selectedCategory) &&
                (query.isBlank() || item.name.contains(query, ignoreCase = true))
        }
    }

    fun openSafely(item: LocalFileItem) {
        if (item.category == FileCategory.APK) {
            apkWarningTarget = item
        } else {
            runCatching {
                context.startActivity(fileRepository.openFileIntent(item.uriString, item.mimeType))
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        DownloadXTopBar(
            title = appString(R.string.files_title),
            actions = {
                IconButton(onClick = { isGridView = !isGridView }) {
                    Icon(
                        imageVector = if (isGridView) Icons.Filled.ViewList else Icons.Filled.GridView,
                        contentDescription = "Toggle grid or list view"
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh files")
                }
            }
        )

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(appString(R.string.files_search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("files_search_input")
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(FileCategory.entries) { cat ->
                FileCategoryChip(
                    category = cat,
                    selected = selectedCategory == cat,
                    onClick = { onCategoryChange(cat) }
                )
            }
        }

        if (filtered.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.FolderOpen,
                title = appString(R.string.files_empty_title),
                body = appString(R.string.files_empty_body)
            )
        } else if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.id }) { item ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { openSafely(item) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(categoryIcon(item.category), contentDescription = item.category.label, tint = MaterialTheme.colorScheme.primary)
                            }
                            Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(Formatters.formatBytes(item.sizeBytes), style = MetricTextStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { item ->
                    FileRow(
                        item = item,
                        onOpen = { openSafely(item) },
                        onShare = {
                            runCatching {
                                context.startActivity(fileRepository.shareFileIntent(item.uriString, item.mimeType, item.name))
                            }
                        },
                        onRename = { renameTarget = item },
                        onDelete = { deleteTarget = item }
                    )
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }

    renameTarget?.let { target ->
        var newName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(appString(R.string.action_rename)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRename(target, newName)
                    renameTarget = null
                }) { Text(appString(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(appString(R.string.action_cancel)) }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(appString(R.string.action_delete)) },
            text = { Text("Delete '${target.name}' permanently?") },
            confirmButton = {
                Button(onClick = {
                    onDelete(target)
                    deleteTarget = null
                }) { Text(appString(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(appString(R.string.action_cancel)) }
            }
        )
    }

    apkWarningTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { apkWarningTarget = null },
            title = { Text(appString(R.string.apk_warning_title), color = StatusWarning) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(appString(R.string.apk_warning_body))
                    if (target.apkPackageName != null) {
                        Text(
                            text = "Package: ${target.apkPackageName} (v${target.apkVersionName ?: "?"})",
                            style = MetricTextStyle
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    apkWarningTarget = null
                    runCatching {
                        context.startActivity(fileRepository.openFileIntent(target.uriString, target.mimeType))
                    }
                }) { Text(appString(R.string.action_open)) }
            },
            dismissButton = {
                TextButton(onClick = { apkWarningTarget = null }) { Text(appString(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun FileRow(
    item: LocalFileItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(categoryIcon(item.category), contentDescription = item.category.label, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${Formatters.formatBytes(item.sizeBytes)} • ${Formatters.formatDate(item.lastModified)}",
                    style = MetricTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { expanded = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "File actions")
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(
                        text = { Text(appString(R.string.action_open)) },
                        leadingIcon = { Icon(Icons.Filled.OpenInNew, contentDescription = null) },
                        onClick = { expanded = false; onOpen() }
                    )
                    DropdownMenuItem(
                        text = { Text(appString(R.string.action_share)) },
                        leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                        onClick = { expanded = false; onShare() }
                    )
                    DropdownMenuItem(
                        text = { Text(appString(R.string.action_rename)) },
                        leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null) },
                        onClick = { expanded = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text(appString(R.string.action_delete)) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = { expanded = false; onDelete() }
                    )
                }
            }
        }
    }
}
