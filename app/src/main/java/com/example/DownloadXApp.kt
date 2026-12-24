package com.example

import android.app.Application
import com.example.ads.AdsManager
import com.example.data.local.DownloadXDatabase
import com.example.data.preferences.SettingsDataStore
import com.example.data.remote.FirebaseInitializer
import com.example.download.DownloadCoordinator
import com.example.download.DownloadForegroundService
import com.example.download.NetworkConstraintMonitor
import com.example.files.FileRepository
import com.example.files.MediaStoreRepository
import com.example.files.SafRepository
import com.example.resolver.LinkAnalyzer
import com.example.torrent.TorrentRepository

/**
 * Simple constructor-injected application container (no heavy DI framework required).
 */
class AppContainer(app: Application) {
    val database = DownloadXDatabase.getInstance(app)
    val settingsDataStore = SettingsDataStore(app)
    val fileRepository = FileRepository(app)
    val mediaStoreRepository = MediaStoreRepository(app)
    val safRepository = SafRepository(app)
    val networkMonitor = NetworkConstraintMonitor(app)
    val linkAnalyzer = LinkAnalyzer()
    val torrentRepository = TorrentRepository(database.torrentTaskDao())
    val browserHistoryDao = database.browserHistoryDao()
    val downloadCoordinator = DownloadCoordinator(
        context = app,
        dao = database.downloadTaskDao(),
        speedSampleDao = database.speedSampleDao(),
        settingsDataStore = settingsDataStore,
        fileRepository = fileRepository,
        mediaStoreRepository = mediaStoreRepository,
        networkMonitor = networkMonitor
    )
}

class DownloadXApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AdsManager.initialize(this)
        FirebaseInitializer.initialize(this, crashReportingOptIn = false)
        DownloadForegroundService.ensureChannel(this)
        container = AppContainer(this)
    }
}
