package com.example.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.entities.BrowserHistoryEntity
import com.example.data.local.entities.SpeedSampleEntity
import com.example.data.local.entities.TorrentTaskEntity
import com.example.data.preferences.AppSettings
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTaskModel
import com.example.domain.model.FileCategory
import com.example.domain.model.LanguagePreference
import com.example.domain.model.ResourceType
import com.example.domain.model.SortOrder
import com.example.domain.model.ThemePreference
import com.example.files.LocalFileItem
import com.example.resolver.AnalysisResult
import com.example.resolver.MediaRendition
import com.example.resolver.SupportStatus
import com.example.security.Redaction
import com.example.security.RequestSessionHeaders
import com.example.torrent.TorrentMetadata
import com.example.torrent.TorrentParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AnalyzerUiState {
    data object Idle : AnalyzerUiState
    data class Loading(val url: String) : AnalyzerUiState
    data class Ready(val result: AnalysisResult) : AnalyzerUiState
}

class DownloadXViewModel(
    private val container: AppContainer
) : ViewModel() {

    val settings: StateFlow<AppSettings> = container.settingsDataStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val allDownloads: StateFlow<List<DownloadTaskModel>> = container.downloadCoordinator.tasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTorrents: StateFlow<List<TorrentTaskEntity>> = container.torrentRepository.allTorrents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val browserHistory: StateFlow<List<BrowserHistoryEntity>> = container.browserHistoryDao.observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val networkState = container.networkMonitor.networkState

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _analyzerState = MutableStateFlow<AnalyzerUiState>(AnalyzerUiState.Idle)
    val analyzerState: StateFlow<AnalyzerUiState> = _analyzerState.asStateFlow()

    private val _selectedCategoryFilter = MutableStateFlow(FileCategory.ALL)
    val selectedCategoryFilter: StateFlow<FileCategory> = _selectedCategoryFilter.asStateFlow()

    private val _sortOrder = MutableStateFlow(SortOrder.NEWEST)
    val sortOrder: StateFlow<SortOrder> = _sortOrder.asStateFlow()

    private val _localFiles = MutableStateFlow<List<LocalFileItem>>(emptyList())
    val localFiles: StateFlow<List<LocalFileItem>> = _localFiles.asStateFlow()

    private val _storageStats = MutableStateFlow(Pair(0L, 0L)) // managed, temp
    val storageStats: StateFlow<Pair<Long, Long>> = _storageStats.asStateFlow()

    private val _parsedTorrentPreview = MutableStateFlow<TorrentMetadata?>(null)
    val parsedTorrentPreview: StateFlow<TorrentMetadata?> = _parsedTorrentPreview.asStateFlow()

    private val _torrentError = MutableStateFlow<String?>(null)
    val torrentError: StateFlow<String?> = _torrentError.asStateFlow()

    private val _browserTargetUrl = MutableStateFlow("https://developer.android.com")
    val browserTargetUrl: StateFlow<String> = _browserTargetUrl.asStateFlow()

    private val _statusBannerMessage = MutableStateFlow<String?>(null)
    val statusBannerMessage: StateFlow<String?> = _statusBannerMessage.asStateFlow()

    init {
        refreshFilesAndStorage()
    }

    fun updateUrlInput(text: String) {
        _urlInput.value = text
    }

    fun setCategoryFilter(category: FileCategory) {
        _selectedCategoryFilter.value = category
    }

    fun setSortOrder(order: SortOrder) {
        _sortOrder.value = order
    }

    fun clearBannerMessage() {
        _statusBannerMessage.value = null
    }

    fun openUrlInBuiltInBrowser(url: String) {
        _browserTargetUrl.value = url
    }

    fun analyzeUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        _urlInput.value = trimmed
        if (trimmed.isEmpty()) return
        _analyzerState.value = AnalyzerUiState.Loading(trimmed)
        viewModelScope.launch {
            val result = container.linkAnalyzer.analyze(trimmed)
            _analyzerState.value = AnalyzerUiState.Ready(result)
        }
    }

    fun startDownloadFromAnalysis(
        result: AnalysisResult,
        customFileName: String,
        selectedRendition: MediaRendition? = null
    ) {
        viewModelScope.launch {
            val targetUrl = selectedRendition?.url ?: result.finalUrl.ifBlank { result.originalUrl }
            val effectiveResult = if (selectedRendition != null) {
                result.copy(
                    mimeType = selectedRendition.mimeType ?: result.mimeType,
                    resourceType = if (targetUrl.contains(".m3u8", true)) ResourceType.HLS else result.resourceType
                )
            } else result
            container.downloadCoordinator.enqueueFromAnalysis(
                result = effectiveResult,
                customFileName = customFileName,
                selectedUrl = targetUrl
            )
            _statusBannerMessage.value = "Added to queue: $customFileName"
        }
    }

    fun enqueueDirectFromBrowser(
        url: String,
        fileName: String,
        mimeType: String?,
        contentLength: Long?,
        sessionHeaders: RequestSessionHeaders? = null
    ) {
        viewModelScope.launch {
            val safeName = fileName.ifBlank { "download.bin" }
            val lowerUrl = url.substringBefore('?').lowercase()
            val detectedType = when {
                lowerUrl.endsWith(".m3u8") || mimeType?.contains("mpegurl", true) == true -> ResourceType.HLS
                lowerUrl.endsWith(".mpd") || mimeType?.contains("dash+xml", true) == true -> ResourceType.DASH
                else -> ResourceType.DIRECT_FILE
            }
            val effectiveName = if (detectedType == ResourceType.HLS && safeName.endsWith(".m3u8", true)) {
                safeName.substringBeforeLast('.') + ".ts"
            } else safeName
            val effectiveMime = if (detectedType == ResourceType.HLS) "video/mp2t" else mimeType
            val pseudoAnalysis = AnalysisResult(
                originalUrl = url,
                finalUrl = url,
                finalHost = Redaction.extractSafeHost(url),
                resourceType = detectedType,
                supportStatus = if (detectedType == ResourceType.DIRECT_FILE) SupportStatus.SUPPORTED_DIRECT else SupportStatus.SUPPORTED_STREAM,
                fileName = effectiveName,
                extension = effectiveName.substringAfterLast('.', "").takeIf { effectiveName.contains('.') },
                mimeType = effectiveMime,
                category = com.example.resolver.ResourceClassifier.categorize(effectiveName, effectiveMime, detectedType),
                contentLengthBytes = contentLength,
                supportsRange = false,
                etag = null,
                lastModified = null,
                statusReason = "Confirmed from built-in browser.",
                statusReasonUr = "Built-in browser se tasdeeq shuda download."
            )
            container.downloadCoordinator.enqueueFromAnalysis(
                result = pseudoAnalysis,
                customFileName = effectiveName,
                selectedUrl = url,
                sessionHeaders = sessionHeaders
            )
            _statusBannerMessage.value = "Queued from browser: $effectiveName"
        }
    }

    fun observeTask(id: String): Flow<DownloadTaskModel?> = container.downloadCoordinator.observeTask(id)
    fun observeSpeedSamples(id: String): Flow<List<SpeedSampleEntity>> = container.downloadCoordinator.observeSpeedSamples(id)
    fun observeTorrent(id: String): Flow<TorrentTaskEntity?> = container.torrentRepository.observeById(id)
    fun decodeTorrentFiles(serialized: String) = container.torrentRepository.decodeFiles(serialized)

    fun pauseTask(id: String) = viewModelScope.launch { container.downloadCoordinator.pauseTask(id) }
    fun resumeTask(id: String) = viewModelScope.launch { container.downloadCoordinator.resumeTask(id) }
    fun retryTask(id: String) = viewModelScope.launch { container.downloadCoordinator.retryTask(id) }
    fun cancelTask(id: String) = viewModelScope.launch { container.downloadCoordinator.cancelTask(id) }
    fun removeTask(id: String, deleteFile: Boolean = false) = viewModelScope.launch {
        container.downloadCoordinator.removeTask(id, deleteFile)
        refreshFilesAndStorage()
    }
    fun pauseAll() = viewModelScope.launch { container.downloadCoordinator.pauseAll() }
    fun resumeAll() = viewModelScope.launch { container.downloadCoordinator.resumeAll() }
    fun clearCompleted() = viewModelScope.launch { container.downloadCoordinator.clearCompleted() }

    // Torrent actions
    fun parseMagnet(uri: String) {
        val meta = TorrentParser.parseMagnet(uri)
        if (meta != null) {
            _parsedTorrentPreview.value = meta
            _torrentError.value = null
        } else {
            _parsedTorrentPreview.value = null
            _torrentError.value = "Invalid magnet URI. Expected magnet:?xt=urn:btih:..."
        }
    }

    fun parseTorrentFile(bytes: ByteArray, displayName: String) {
        viewModelScope.launch {
            val meta = withContext(Dispatchers.Default) {
                TorrentParser.parseTorrentBytes(bytes, displayName)
            }
            if (meta != null) {
                _parsedTorrentPreview.value = meta
                _torrentError.value = null
            } else {
                _parsedTorrentPreview.value = null
                _torrentError.value = "Could not decode .torrent Bencode file."
            }
        }
    }

    fun saveParsedTorrent(onSaved: (String) -> Unit) {
        val meta = _parsedTorrentPreview.value ?: return
        viewModelScope.launch {
            val id = container.torrentRepository.saveMetadata(meta)
            _parsedTorrentPreview.value = null
            onSaved(id)
        }
    }

    fun setTorrentSeeding(id: String, enabled: Boolean) = viewModelScope.launch {
        container.torrentRepository.setSeeding(id, enabled)
    }

    fun setTorrentUploadLimit(id: String, limitBytesPerSec: Long) = viewModelScope.launch {
        container.torrentRepository.setUploadLimit(id, limitBytesPerSec)
    }

    fun removeTorrent(id: String) = viewModelScope.launch {
        container.torrentRepository.remove(id)
    }

    // Browser history
    fun recordBrowserVisit(url: String, title: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        viewModelScope.launch {
            container.browserHistoryDao.insert(
                BrowserHistoryEntity(
                    url = Redaction.stripQuery(url),
                    title = title.ifBlank { Redaction.extractSafeHost(url) ?: url },
                    visitedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun clearBrowserHistory() = viewModelScope.launch {
        container.browserHistoryDao.clearAll()
    }

    // Files & storage
    fun refreshFilesAndStorage() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val files = container.fileRepository.listManagedFiles()
                val managedSize = container.fileRepository.calculateManagedSizeBytes()
                val tempSize = container.fileRepository.calculateTempSizeBytes()
                Triple(files, managedSize, tempSize)
            }
            _localFiles.value = result.first
            _storageStats.value = result.second to result.third
        }
    }

    fun renameFile(item: LocalFileItem, newName: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.fileRepository.renameFile(item, newName) }
            refreshFilesAndStorage()
        }
    }

    fun deleteFile(item: LocalFileItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.fileRepository.deleteFile(item) }
            refreshFilesAndStorage()
        }
    }

    fun clearTempFiles() {
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) { container.fileRepository.clearTempFiles() }
            refreshFilesAndStorage()
            _statusBannerMessage.value = "Cleared ${com.example.util.Formatters.formatBytes(freed)} of temp files"
        }
    }

    // Settings
    fun setTheme(theme: ThemePreference) = viewModelScope.launch { container.settingsDataStore.setTheme(theme) }
    fun setLanguage(lang: LanguagePreference) = viewModelScope.launch { container.settingsDataStore.setLanguage(lang) }
    fun setMaxConcurrent(limit: Int) = viewModelScope.launch { container.settingsDataStore.setMaxConcurrent(limit) }
    fun setWifiOnly(enabled: Boolean) = viewModelScope.launch { container.settingsDataStore.setWifiOnly(enabled) }
    fun setMobileDataWarning(enabled: Boolean) = viewModelScope.launch { container.settingsDataStore.setMobileDataWarning(enabled) }
    fun setGlobalSpeedLimit(bps: Long) = viewModelScope.launch { container.settingsDataStore.setGlobalSpeedLimit(bps) }
    fun setTorrentUploadLimitGlobal(bps: Long) = viewModelScope.launch { container.settingsDataStore.setTorrentUploadLimit(bps) }
    fun setNotificationsEnabled(enabled: Boolean) = viewModelScope.launch { container.settingsDataStore.setNotificationsEnabled(enabled) }
    fun setFirebaseCrashOptIn(optIn: Boolean) = viewModelScope.launch { container.settingsDataStore.setFirebaseCrashOptIn(optIn) }
    fun setSafDestination(uri: Uri) = viewModelScope.launch {
        container.safRepository.persistTreePermission(uri)
        container.settingsDataStore.setSafTreeUri(uri.toString())
    }
    fun readableDestination(uri: String?): String = container.safRepository.readableFolderName(uri)
    fun completeOnboarding() = viewModelScope.launch { container.settingsDataStore.setOnboardingCompleted(true) }

    fun getFileRepository() = container.fileRepository

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            DownloadXViewModel(container) as T
    }
}
