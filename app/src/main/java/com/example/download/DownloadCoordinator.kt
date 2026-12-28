package com.example.download

import android.content.Context
import android.util.Log
import com.example.data.local.dao.DownloadTaskDao
import com.example.data.local.dao.SpeedSampleDao
import com.example.data.local.entities.DownloadTaskEntity
import com.example.data.local.entities.SpeedSampleEntity
import com.example.data.preferences.AppSettings
import com.example.data.preferences.SettingsDataStore
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTaskModel
import com.example.domain.model.ResourceType
import com.example.files.FileRepository
import com.example.files.MediaStoreRepository
import com.example.resolver.AnalysisResult
import com.example.resolver.stream.StreamDownloadCoordinator
import com.example.security.Redaction
import com.example.security.RequestSessionHeaders
import com.example.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates the real download queue:
 * - Persists every task state transition in Room.
 * - Enforces configurable concurrent downloads, Wi-Fi-only policy, and global SpeedLimiter.
 * - Supports pause, resume, cancel, retry with exponential backoff, and restart reconciliation.
 * - Atomically finalizes completed files into managed storage + MediaStore Downloads.
 */
class DownloadCoordinator(
    private val context: Context,
    private val dao: DownloadTaskDao,
    private val speedSampleDao: SpeedSampleDao,
    private val settingsDataStore: SettingsDataStore,
    private val fileRepository: FileRepository,
    private val mediaStoreRepository: MediaStoreRepository,
    private val networkMonitor: NetworkConstraintMonitor,
    private val httpEngine: DownloadEngine = HttpDownloadEngine(),
    private val streamCoordinator: StreamDownloadCoordinator = StreamDownloadCoordinator()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val speedLimiter = SpeedLimiter(0L)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pauseFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    // Strictly in-memory ephemeral Referer/Cookie headers from the user's active browser tab; never persisted or logged.
    private val sessionHeadersByTask = ConcurrentHashMap<String, RequestSessionHeaders>()
    private var currentSettings = AppSettings()

    val tasks: Flow<List<DownloadTaskModel>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    private val _activeNotificationState = MutableStateFlow<DownloadForegroundService.NotificationState?>(null)
    val activeNotificationState: StateFlow<DownloadForegroundService.NotificationState?> = _activeNotificationState.asStateFlow()

    init {
        scope.launch {
            settingsDataStore.settings.collect { settings ->
                currentSettings = settings
                speedLimiter.maxBytesPerSecond = settings.globalSpeedLimitBytesPerSec
                pumpQueue()
            }
        }
        scope.launch {
            networkMonitor.networkState.collect {
                pumpQueue()
            }
        }
        scope.launch {
            reconcileOnStartup()
        }
    }

    fun observeTask(id: String): Flow<DownloadTaskModel?> = dao.observeById(id).map { it?.toDomain() }

    fun observeSpeedSamples(taskId: String): Flow<List<SpeedSampleEntity>> = speedSampleDao.observeForTask(taskId)

    suspend fun enqueueFromAnalysis(
        result: AnalysisResult,
        customFileName: String? = null,
        selectedUrl: String? = null,
        sessionHeaders: RequestSessionHeaders? = null
    ): String {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val existingNames = fileRepository.managedDownloadsDir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
        val desiredName = FilenameSanitizer.sanitize(customFileName?.takeIf { it.isNotBlank() } ?: result.fileName)
        val uniqueName = FilenameSanitizer.ensureUniqueName(existingNames, desiredName)
        val tempFile = File(fileRepository.tempDir, "$id.part")
        val targetUrl = selectedUrl?.takeIf { it.isNotBlank() } ?: result.finalUrl.ifBlank { result.originalUrl }
        val chosenRendition = result.renditions.firstOrNull { it.url == targetUrl }
        val companionAudioUrl = chosenRendition?.companionAudioUrl?.takeIf { it.isNotBlank() }
        if (companionAudioUrl != null) {
            File("${tempFile.absolutePath}.audio_url").writeText(companionAudioUrl)
        }

        val entity = DownloadTaskEntity(
            id = id,
            sourceUrl = targetUrl,
            finalUrlHost = Redaction.extractSafeHost(targetUrl) ?: result.finalHost,
            fileName = uniqueName,
            mimeType = result.mimeType,
            category = result.category.name,
            totalBytes = result.contentLengthBytes,
            downloadedBytes = 0L,
            status = DownloadStatus.QUEUED.name,
            resourceType = result.resourceType.name,
            saveUri = null,
            tempPath = tempFile.absolutePath,
            etag = result.etag,
            lastModified = result.lastModified,
            supportsRange = result.supportsRange,
            downloadSpeedBytesPerSec = 0L,
            createdAt = now,
            updatedAt = now,
            completedAt = null,
            errorCode = null,
            errorMessageSafe = null,
            retryCount = 0,
            isUserPaused = false
        )
        if (sessionHeaders != null && (!sessionHeaders.referer.isNullOrBlank() || !sessionHeaders.cookie.isNullOrBlank())) {
            sessionHeadersByTask[id] = sessionHeaders
        }
        dao.upsert(entity)
        Log.i(TAG, "Queued task $id for host=${entity.finalUrlHost} type=${entity.resourceType}")
        pumpQueue()
        return id
    }

    suspend fun pauseTask(id: String) {
        pauseFlags[id]?.set(true)
        val existing = dao.getById(id) ?: return
        if (existing.status == DownloadStatus.QUEUED.name || existing.status == DownloadStatus.DOWNLOADING.name) {
            dao.upsert(
                existing.copy(
                    status = DownloadStatus.PAUSED.name,
                    downloadSpeedBytesPerSec = 0L,
                    isUserPaused = true,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        refreshNotification()
    }

    suspend fun resumeTask(id: String) {
        val existing = dao.getById(id) ?: return
        pauseFlags.remove(id)
        cancelFlags.remove(id)
        dao.upsert(
            existing.copy(
                status = DownloadStatus.QUEUED.name,
                isUserPaused = false,
                errorCode = null,
                errorMessageSafe = null,
                updatedAt = System.currentTimeMillis()
            )
        )
        pumpQueue()
    }

    suspend fun retryTask(id: String) {
        val existing = dao.getById(id) ?: return
        pauseFlags.remove(id)
        cancelFlags.remove(id)
        dao.upsert(
            existing.copy(
                status = DownloadStatus.QUEUED.name,
                isUserPaused = false,
                errorCode = null,
                errorMessageSafe = null,
                retryCount = 0,
                updatedAt = System.currentTimeMillis()
            )
        )
        pumpQueue()
    }

    suspend fun cancelTask(id: String) {
        cancelFlags[id]?.set(true)
        activeJobs[id]?.cancel()
        sessionHeadersByTask.remove(id)
        val existing = dao.getById(id) ?: return
        existing.tempPath?.let { File(it).delete() }
        dao.upsert(
            existing.copy(
                status = DownloadStatus.CANCELED.name,
                downloadSpeedBytesPerSec = 0L,
                updatedAt = System.currentTimeMillis()
            )
        )
        refreshNotification()
        pumpQueue()
    }

    suspend fun removeTask(id: String, deleteFileToo: Boolean = false) {
        cancelFlags[id]?.set(true)
        activeJobs[id]?.cancel()
        sessionHeadersByTask.remove(id)
        val existing = dao.getById(id)
        if (existing != null) {
            existing.tempPath?.let { File(it).delete() }
            if (deleteFileToo && existing.status == DownloadStatus.COMPLETED.name) {
                File(fileRepository.managedDownloadsDir, existing.fileName).delete()
            }
        }
        speedSampleDao.deleteForTask(id)
        dao.deleteById(id)
        refreshNotification()
    }

    suspend fun pauseAll() {
        val inFlight = dao.getInFlight()
        for (task in inFlight) {
            pauseTask(task.id)
        }
    }

    suspend fun resumeAll() {
        val paused = dao.getByStatus(DownloadStatus.PAUSED.name)
        for (task in paused) {
            resumeTask(task.id)
        }
    }

    suspend fun clearCompleted() {
        dao.clearCompleted()
    }

    suspend fun reconcileAndPumpQueue() {
        reconcileOnStartup()
        pumpQueue()
    }

    private suspend fun reconcileOnStartup() {
        val inFlight = dao.getInFlight()
        for (task in inFlight) {
            if (activeJobs[task.id]?.isActive == true) continue
            val tempLen = task.tempPath?.let { File(it).takeIf(File::exists)?.length() } ?: task.downloadedBytes
            val nextStatus = if (task.isUserPaused) DownloadStatus.PAUSED.name else DownloadStatus.QUEUED.name
            dao.upsert(
                task.copy(
                    status = nextStatus,
                    downloadedBytes = tempLen,
                    downloadSpeedBytesPerSec = 0L,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun pumpQueue() {
        val settings = runCatching { settingsDataStore.settings.first() }.getOrDefault(currentSettings)
        currentSettings = settings
        speedLimiter.maxBytesPerSecond = settings.globalSpeedLimitBytesPerSec

        val activeCount = activeJobs.values.count { it.isActive }
        val slots = (settings.maxConcurrentDownloads - activeCount).coerceAtLeast(0)
        if (slots == 0) return

        val queued = dao.getByStatus(DownloadStatus.QUEUED.name)
        if (queued.isEmpty()) {
            refreshNotification()
            return
        }

        if (!networkMonitor.isDownloadAllowed(settings.wifiOnly)) {
            val state = networkMonitor.readCurrentState()
            val msg = if (state.isConnected && settings.wifiOnly) {
                "Wi-Fi only is enabled. Waiting for Wi-Fi connection."
            } else {
                "No internet connection. Download will resume when online."
            }
            queued.forEach { task ->
                dao.upsert(task.copy(errorMessageSafe = msg, updatedAt = System.currentTimeMillis()))
            }
            refreshNotification()
            return
        }

        queued.take(slots).forEach { task ->
            if (activeJobs[task.id]?.isActive == true) return@forEach
            startTaskJob(task, settings)
        }
    }

    private fun startTaskJob(task: DownloadTaskEntity, settings: AppSettings) {
        val pauseFlag = AtomicBoolean(false)
        val cancelFlag = AtomicBoolean(false)
        pauseFlags[task.id] = pauseFlag
        cancelFlags[task.id] = cancelFlag

        val job = scope.launch {
            try {
                dao.upsert(
                    task.copy(
                        status = DownloadStatus.DOWNLOADING.name,
                        errorCode = null,
                        errorMessageSafe = null,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                if (settings.notificationsEnabled) {
                    DownloadForegroundService.startSafely(context)
                }
                refreshNotification()

                val tempFile = File(task.tempPath ?: File(fileRepository.tempDir, "${task.id}.part").absolutePath)
                val progressCallback: suspend (DownloadProgressUpdate) -> Unit = { update ->
                    dao.updateProgress(
                        id = task.id,
                        downloaded = update.downloadedBytes,
                        total = update.totalBytes,
                        speed = update.speedBytesPerSec,
                        supportsRange = update.supportsRange,
                        etag = update.etag,
                        lastModified = update.lastModified,
                        updatedAt = System.currentTimeMillis()
                    )
                    if (update.speedBytesPerSec > 0L) {
                        speedSampleDao.insert(
                            SpeedSampleEntity(
                                taskId = task.id,
                                timestamp = System.currentTimeMillis(),
                                bytesPerSec = update.speedBytesPerSec
                            )
                        )
                    }
                    refreshNotification()
                }

                val sessionHeaders = sessionHeadersByTask[task.id]
                val audioUrlFile = File("${tempFile.absolutePath}.audio_url")
                val companionAudioUrl = if (audioUrlFile.exists()) {
                    audioUrlFile.readText().trim().takeIf { it.isNotBlank() }
                } else {
                    null
                }

                val outcome = if (task.resourceType == ResourceType.HLS.name) {
                    streamCoordinator.downloadHls(
                        playlistUrl = task.sourceUrl,
                        outputFile = tempFile,
                        speedLimiter = speedLimiter,
                        shouldPause = { pauseFlag.get() },
                        shouldCancel = { cancelFlag.get() },
                        onProgress = progressCallback,
                        sessionHeaders = sessionHeaders
                    )
                } else if (companionAudioUrl != null) {
                    executeAdaptiveMuxedDownload(
                        videoUrl = task.sourceUrl,
                        audioUrl = companionAudioUrl,
                        finalTempFile = tempFile,
                        audioUrlFile = audioUrlFile,
                        pauseFlag = pauseFlag,
                        cancelFlag = cancelFlag,
                        sessionHeaders = sessionHeaders,
                        progressCallback = progressCallback
                    )
                } else {
                    httpEngine.execute(
                        url = task.sourceUrl,
                        tempFile = tempFile,
                        supportsRangeHint = task.supportsRange,
                        etagHint = task.etag,
                        lastModifiedHint = task.lastModified,
                        speedLimiter = speedLimiter,
                        shouldPause = { pauseFlag.get() },
                        shouldCancel = { cancelFlag.get() },
                        onProgress = progressCallback,
                        sessionHeaders = sessionHeaders
                    )
                }

                handleOutcome(task, outcome, settings)
            } finally {
                activeJobs.remove(task.id)
                pauseFlags.remove(task.id)
                cancelFlags.remove(task.id)
                refreshNotification()
                pumpQueue()
            }
        }
        activeJobs[task.id] = job
    }

    private suspend fun handleOutcome(
        task: DownloadTaskEntity,
        outcome: EngineOutcome,
        settings: AppSettings
    ) {
        val latest = dao.getById(task.id) ?: return
        val now = System.currentTimeMillis()
        when (outcome) {
            is EngineOutcome.Completed -> {
                val managedDest = File(fileRepository.managedDownloadsDir, latest.fileName)
                if (!outcome.file.renameTo(managedDest)) {
                    outcome.file.copyTo(managedDest, overwrite = true)
                    outcome.file.delete()
                }
                val exportedUri = mediaStoreRepository.exportCompletedFile(
                    sourceFile = managedDest,
                    displayName = latest.fileName,
                    mimeType = latest.mimeType
                )
                val finalUri = exportedUri?.toString()
                    ?: androidx.core.content.FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        managedDest
                    ).toString()

                dao.upsert(
                    latest.copy(
                        status = DownloadStatus.COMPLETED.name,
                        downloadedBytes = outcome.totalBytes,
                        totalBytes = outcome.totalBytes,
                        downloadSpeedBytesPerSec = 0L,
                        saveUri = finalUri,
                        tempPath = null,
                        etag = outcome.etag,
                        lastModified = outcome.lastModified,
                        supportsRange = outcome.supportsRange,
                        completedAt = now,
                        updatedAt = now,
                        errorCode = null,
                        errorMessageSafe = null
                    )
                )
                sessionHeadersByTask.remove(latest.id)
                if (settings.notificationsEnabled && settings.completedNotificationEnabled) {
                    DownloadForegroundService.postCompletedNotification(context, latest.id, latest.fileName, outcome.totalBytes)
                }
            }

            is EngineOutcome.Paused -> {
                dao.upsert(
                    latest.copy(
                        status = DownloadStatus.PAUSED.name,
                        downloadedBytes = outcome.downloadedBytes,
                        downloadSpeedBytesPerSec = 0L,
                        isUserPaused = true,
                        updatedAt = now
                    )
                )
            }

            is EngineOutcome.Canceled -> {
                sessionHeadersByTask.remove(latest.id)
                dao.upsert(
                    latest.copy(
                        status = DownloadStatus.CANCELED.name,
                        downloadSpeedBytesPerSec = 0L,
                        updatedAt = now
                    )
                )
            }

            is EngineOutcome.Failed -> {
                val retryable = outcome.errorCode in setOf("NETWORK_IO", "INCOMPLETE_TRANSFER") &&
                    latest.retryCount < settings.maxRetryCount
                if (retryable) {
                    val backoffMs = (1500L shl latest.retryCount.coerceAtMost(4)).coerceAtMost(30_000L)
                    dao.upsert(
                        latest.copy(
                            status = DownloadStatus.QUEUED.name,
                            retryCount = latest.retryCount + 1,
                            downloadSpeedBytesPerSec = 0L,
                            errorCode = outcome.errorCode,
                            errorMessageSafe = "${outcome.safeMessage} (Retrying ${latest.retryCount + 1}/${settings.maxRetryCount}...)",
                            updatedAt = now
                        )
                    )
                    delay(backoffMs)
                } else {
                    dao.upsert(
                        latest.copy(
                            status = DownloadStatus.FAILED.name,
                            downloadSpeedBytesPerSec = 0L,
                            errorCode = outcome.errorCode,
                            errorMessageSafe = outcome.safeMessage,
                            updatedAt = now
                        )
                    )
                }
            }
        }
    }

    private suspend fun refreshNotification() {
        val active = dao.getByStatus(DownloadStatus.DOWNLOADING.name)
        if (active.isEmpty()) {
            _activeNotificationState.value = null
            return
        }
        val first = active.first()
        val aggregateSpeed = active.sumOf { it.downloadSpeedBytesPerSec }
        val pct = if (first.totalBytes != null && first.totalBytes > 0L) {
            ((first.downloadedBytes * 100L) / first.totalBytes).toInt().coerceIn(0, 100)
        } else null
        val title = if (active.size == 1) first.fileName else "${active.size} active downloads"
        val subtitle = "${Formatters.formatBytes(first.downloadedBytes)}" +
            (first.totalBytes?.let { " / ${Formatters.formatBytes(it)}" } ?: "") +
            " • ${Formatters.formatSpeed(aggregateSpeed)}"
        _activeNotificationState.value = DownloadForegroundService.NotificationState(
            title = title,
            subtitle = subtitle,
            progressPercent = pct,
            primaryTaskId = if (active.size == 1) first.id else null
        )
    }

    private suspend fun executeAdaptiveMuxedDownload(
        videoUrl: String,
        audioUrl: String,
        finalTempFile: File,
        audioUrlFile: File,
        pauseFlag: AtomicBoolean,
        cancelFlag: AtomicBoolean,
        sessionHeaders: RequestSessionHeaders?,
        progressCallback: suspend (DownloadProgressUpdate) -> Unit
    ): EngineOutcome {
        val videoTempFile = File("${finalTempFile.absolutePath}.vpart")
        val audioTempFile = File("${finalTempFile.absolutePath}.apart")

        val videoOutcome = httpEngine.execute(
            url = videoUrl,
            tempFile = videoTempFile,
            supportsRangeHint = true,
            etagHint = null,
            lastModifiedHint = null,
            speedLimiter = speedLimiter,
            shouldPause = { pauseFlag.get() },
            shouldCancel = { cancelFlag.get() },
            onProgress = progressCallback,
            sessionHeaders = sessionHeaders
        )
        when (videoOutcome) {
            is EngineOutcome.Completed -> Unit
            is EngineOutcome.Canceled -> {
                videoTempFile.delete()
                audioTempFile.delete()
                audioUrlFile.delete()
                return videoOutcome
            }
            is EngineOutcome.Paused, is EngineOutcome.Failed -> return videoOutcome
        }

        val videoBytes = videoOutcome.totalBytes
        val audioOutcome = httpEngine.execute(
            url = audioUrl,
            tempFile = audioTempFile,
            supportsRangeHint = true,
            etagHint = null,
            lastModifiedHint = null,
            speedLimiter = speedLimiter,
            shouldPause = { pauseFlag.get() },
            shouldCancel = { cancelFlag.get() },
            onProgress = { upd ->
                progressCallback(
                    upd.copy(
                        downloadedBytes = videoBytes + upd.downloadedBytes,
                        totalBytes = upd.totalBytes?.let { videoBytes + it }
                    )
                )
            },
            sessionHeaders = sessionHeaders
        )
        when (audioOutcome) {
            is EngineOutcome.Completed -> Unit
            is EngineOutcome.Canceled -> {
                videoTempFile.delete()
                audioTempFile.delete()
                audioUrlFile.delete()
                return audioOutcome
            }
            is EngineOutcome.Paused -> return EngineOutcome.Paused(videoBytes + audioOutcome.downloadedBytes)
            is EngineOutcome.Failed -> return audioOutcome
        }

        return try {
            Mp4MediaMuxer.mux(videoTempFile, audioTempFile, finalTempFile)
            videoTempFile.delete()
            audioTempFile.delete()
            audioUrlFile.delete()
            EngineOutcome.Completed(
                file = finalTempFile,
                totalBytes = finalTempFile.length(),
                etag = null,
                lastModified = null,
                supportsRange = false
            )
        } catch (e: Exception) {
            finalTempFile.delete()
            EngineOutcome.Failed("MUX_FAILED", "Could not merge video and audio: ${e.message ?: "Unknown error"}")
        }
    }

    companion object {
        private const val TAG = "DownloadCoordinator"
    }
}
