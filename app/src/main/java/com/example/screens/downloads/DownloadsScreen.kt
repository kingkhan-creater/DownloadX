package com.example.screens.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.components.DownloadTaskCard
import com.example.components.DownloadXTopBar
import com.example.components.EmptyState
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTaskModel
import com.example.domain.model.SortOrder
import com.example.ui.theme.appString

@Composable
fun DownloadsScreen(
    downloads: List<DownloadTaskModel>,
    sortOrder: SortOrder,
    onSortChange: (SortOrder) -> Unit,
    onOpenTaskDetails: (String) -> Unit,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onRetryTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onRemoveTask: (String) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabLabels = listOf(
        appString(R.string.tab_active),
        appString(R.string.tab_queued),
        appString(R.string.tab_paused),
        appString(R.string.tab_completed),
        appString(R.string.tab_failed)
    )
    var selectedTab by remember { mutableIntStateOf(0) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    val filtered = remember(downloads, selectedTab, sortOrder) {
        val base = when (selectedTab) {
            0 -> downloads.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.ANALYZING }
            1 -> downloads.filter { it.status == DownloadStatus.QUEUED }
            2 -> downloads.filter { it.status == DownloadStatus.PAUSED }
            3 -> downloads.filter { it.status == DownloadStatus.COMPLETED }
            else -> downloads.filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED }
        }
        when (sortOrder) {
            SortOrder.NEWEST -> base.sortedByDescending { it.createdAt }
            SortOrder.NAME -> base.sortedBy { it.fileName.lowercase() }
            SortOrder.SIZE -> base.sortedByDescending { it.totalBytes ?: it.downloadedBytes }
            SortOrder.STATUS -> base.sortedBy { it.status.name }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        DownloadXTopBar(
            title = appString(R.string.downloads_title),
            actions = {
                IconButton(
                    onClick = onPauseAll,
                    modifier = Modifier.testTag("downloads_pause_all_button")
                ) {
                    Icon(Icons.Filled.PauseCircleOutline, contentDescription = appString(R.string.action_pause_all))
                }
                IconButton(
                    onClick = onResumeAll,
                    modifier = Modifier.testTag("downloads_resume_all_button")
                ) {
                    Icon(Icons.Filled.PlayCircleOutline, contentDescription = appString(R.string.action_resume_all))
                }
                if (selectedTab == 3) {
                    IconButton(
                        onClick = onClearCompleted,
                        modifier = Modifier.testTag("downloads_clear_completed_button")
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = appString(R.string.action_clear_completed))
                    }
                }
                IconButton(onClick = { sortMenuOpen = true }) {
                    Icon(Icons.Filled.Sort, contentDescription = "Sort downloads")
                }
                DropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false }
                ) {
                    SortOrder.entries.forEach { order ->
                        DropdownMenuItem(
                            text = { Text(order.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            onClick = {
                                sortMenuOpen = false
                                onSortChange(order)
                            }
                        )
                    }
                }
            }
        )

        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            edgePadding = 12.dp
        ) {
            tabLabels.forEachIndexed { idx, title ->
                val count = when (idx) {
                    0 -> downloads.count { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.ANALYZING }
                    1 -> downloads.count { it.status == DownloadStatus.QUEUED }
                    2 -> downloads.count { it.status == DownloadStatus.PAUSED }
                    3 -> downloads.count { it.status == DownloadStatus.COMPLETED }
                    else -> downloads.count { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED }
                }
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text("$title ($count)") },
                    modifier = Modifier.testTag("downloads_tab_$idx")
                )
            }
        }

        if (filtered.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.Download,
                title = appString(R.string.downloads_empty_title),
                body = appString(R.string.downloads_empty_body)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered, key = { it.id }) { task ->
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
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}
