package com.example.navigation

import android.net.Uri
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.screens.analyzer.LinkAnalyzerScreen
import com.example.screens.browser.BrowserScreen
import com.example.screens.downloads.DownloadDetailsScreen
import com.example.screens.downloads.DownloadsScreen
import com.example.screens.files.FilesScreen
import com.example.screens.home.HomeScreen
import com.example.screens.onboarding.OnboardingScreen
import com.example.screens.permissions.PermissionRationaleScreen
import com.example.screens.settings.SettingsScreen
import com.example.screens.torrent.TorrentAddScreen
import com.example.screens.torrent.TorrentDetailsScreen
import com.example.ui.DownloadXViewModel

@Composable
fun AppNavGraph(
    viewModel: DownloadXViewModel,
    incomingSharedUrl: String?,
    onConsumeSharedUrl: () -> Unit,
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val downloads by viewModel.allDownloads.collectAsStateWithLifecycle()
    val torrents by viewModel.allTorrents.collectAsStateWithLifecycle()
    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val analyzerState by viewModel.analyzerState.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategoryFilter.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val localFiles by viewModel.localFiles.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val parsedTorrent by viewModel.parsedTorrentPreview.collectAsStateWithLifecycle()
    val torrentError by viewModel.torrentError.collectAsStateWithLifecycle()
    val browserTargetUrl by viewModel.browserTargetUrl.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.statusBannerMessage.collectAsStateWithLifecycle()
    var initialMagnetForScreen by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(bannerMessage) {
        bannerMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearBannerMessage()
        }
    }

    LaunchedEffect(incomingSharedUrl) {
        if (!incomingSharedUrl.isNullOrBlank()) {
            if (incomingSharedUrl.startsWith("magnet:", ignoreCase = true)) {
                initialMagnetForScreen = incomingSharedUrl
                viewModel.parseMagnet(incomingSharedUrl)
                navController.navigate(Routes.TORRENT_ADD)
            } else {
                viewModel.analyzeUrl(incomingSharedUrl)
                navController.navigate(Routes.ANALYZER)
            }
            onConsumeSharedUrl()
        }
    }

    val primaryRoutes = remember { PrimaryDestinations.map { it.route }.toSet() }
    val showPrimaryChrome = currentRoute in primaryRoutes

    fun navigatePrimary(route: String) {
        if (route == Routes.FILES) viewModel.refreshFilesAndStorage()
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showPrimaryChrome && !useRail) {
                    DownloadXBottomBar(
                        currentRoute = currentRoute,
                        onNavigate = ::navigatePrimary
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showPrimaryChrome && useRail) {
                    DownloadXNavRail(
                        currentRoute = currentRoute,
                        onNavigate = ::navigatePrimary
                    )
                }

                NavHost(
                    navController = navController,
                    startDestination = if (settings.onboardingCompleted) Routes.HOME else Routes.ONBOARDING,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(Routes.ONBOARDING) {
                        OnboardingScreen(
                            onContinue = {
                                navController.navigate(Routes.PERMISSION_RATIONALE) {
                                    popUpTo(Routes.ONBOARDING) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable(Routes.PERMISSION_RATIONALE) {
                        PermissionRationaleScreen(
                            onFinished = {
                                viewModel.completeOnboarding()
                                navController.navigate(Routes.HOME) {
                                    popUpTo(Routes.PERMISSION_RATIONALE) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable(Routes.HOME) {
                        HomeScreen(
                            urlInput = urlInput,
                            downloads = downloads,
                            onUrlInputChange = viewModel::updateUrlInput,
                            onAnalyzeClick = { url ->
                                viewModel.analyzeUrl(url)
                                navController.navigate(Routes.ANALYZER)
                            },
                            onOpenDownloads = { navigatePrimary(Routes.DOWNLOADS) },
                            onOpenTaskDetails = { id -> navController.navigate(Routes.downloadDetails(id)) },
                            onOpenCategory = { cat ->
                                viewModel.setCategoryFilter(cat)
                                navigatePrimary(Routes.FILES)
                            },
                            onOpenTorrentAdd = {
                                initialMagnetForScreen = null
                                navController.navigate(Routes.TORRENT_ADD)
                            },
                            onOpenSettings = { navigatePrimary(Routes.SETTINGS) },
                            onPauseTask = viewModel::pauseTask,
                            onResumeTask = viewModel::resumeTask,
                            onRetryTask = viewModel::retryTask,
                            onCancelTask = viewModel::cancelTask,
                            onRemoveTask = { id -> viewModel.removeTask(id, false) }
                        )
                    }

                    composable(Routes.ANALYZER) {
                        LinkAnalyzerScreen(
                            state = analyzerState,
                            onBack = { navController.popBackStack() },
                            onStartDownload = { res, customName, rendition ->
                                viewModel.startDownloadFromAnalysis(res, customName, rendition)
                                navController.navigate(Routes.DOWNLOADS) {
                                    popUpTo(Routes.HOME)
                                }
                            },
                            onOpenInBrowser = { url ->
                                viewModel.openUrlInBuiltInBrowser(url)
                                navigatePrimary(Routes.BROWSER)
                            },
                            onOpenTorrentAdd = { magnet ->
                                initialMagnetForScreen = magnet
                                viewModel.parseMagnet(magnet)
                                navController.navigate(Routes.TORRENT_ADD)
                            }
                        )
                    }

                    composable(Routes.DOWNLOADS) {
                        DownloadsScreen(
                            downloads = downloads,
                            sortOrder = sortOrder,
                            onSortChange = viewModel::setSortOrder,
                            onOpenTaskDetails = { id -> navController.navigate(Routes.downloadDetails(id)) },
                            onPauseTask = viewModel::pauseTask,
                            onResumeTask = viewModel::resumeTask,
                            onRetryTask = viewModel::retryTask,
                            onCancelTask = viewModel::cancelTask,
                            onRemoveTask = { id -> viewModel.removeTask(id, false) },
                            onPauseAll = viewModel::pauseAll,
                            onResumeAll = viewModel::resumeAll,
                            onClearCompleted = viewModel::clearCompleted
                        )
                    }

                    composable(
                        route = Routes.DOWNLOAD_DETAILS,
                        arguments = listOf(navArgument("taskId") { type = NavType.StringType })
                    ) { entry ->
                        val taskId = entry.arguments?.getString("taskId").orEmpty()
                        val task by viewModel.observeTask(taskId).collectAsStateWithLifecycle(initialValue = null)
                        val speedSamples by viewModel.observeSpeedSamples(taskId).collectAsStateWithLifecycle(initialValue = emptyList())
                        DownloadDetailsScreen(
                            task = task,
                            speedSamples = speedSamples,
                            fileRepository = viewModel.getFileRepository(),
                            onBack = { navController.popBackStack() },
                            onPause = viewModel::pauseTask,
                            onResume = viewModel::resumeTask,
                            onRetry = viewModel::retryTask,
                            onCancel = viewModel::cancelTask
                        )
                    }

                    composable(Routes.BROWSER) {
                        BrowserScreen(
                            initialUrl = browserTargetUrl,
                            onVisitRecorded = viewModel::recordBrowserVisit,
                            onConfirmDownload = { url, name, mime, len, sessionHeaders ->
                                viewModel.enqueueDirectFromBrowser(url, name, mime, len, sessionHeaders)
                                navigatePrimary(Routes.DOWNLOADS)
                            },
                            onAnalyzeUrl = { url ->
                                viewModel.analyzeUrl(url)
                                navController.navigate(Routes.ANALYZER)
                            },
                            onClearHistory = viewModel::clearBrowserHistory
                        )
                    }

                    composable(Routes.TORRENT_ADD) {
                        TorrentAddScreen(
                            initialMagnet = initialMagnetForScreen,
                            parsedPreview = parsedTorrent,
                            errorMessage = torrentError,
                            savedTorrents = torrents,
                            onBack = { navController.popBackStack() },
                            onParseMagnet = viewModel::parseMagnet,
                            onParseTorrentBytes = viewModel::parseTorrentFile,
                            onSaveParsed = { openDetails ->
                                viewModel.saveParsedTorrent(openDetails)
                            },
                            onOpenTorrentDetails = { id ->
                                navController.navigate(Routes.torrentDetails(id))
                            }
                        )
                    }

                    composable(
                        route = Routes.TORRENT_DETAILS,
                        arguments = listOf(navArgument("torrentId") { type = NavType.StringType })
                    ) { entry ->
                        val torrentId = entry.arguments?.getString("torrentId").orEmpty()
                        val entity by viewModel.observeTorrent(torrentId).collectAsStateWithLifecycle(initialValue = null)
                        val files = remember(entity?.filesJson) {
                            entity?.let { viewModel.decodeTorrentFiles(it.filesJson) } ?: emptyList()
                        }
                        TorrentDetailsScreen(
                            entity = entity,
                            files = files,
                            onBack = { navController.popBackStack() },
                            onToggleSeeding = viewModel::setTorrentSeeding,
                            onDownloadWebSeed = { seedUrl ->
                                viewModel.analyzeUrl(seedUrl)
                                navController.navigate(Routes.ANALYZER)
                            },
                            onRemove = viewModel::removeTorrent
                        )
                    }

                    composable(Routes.FILES) {
                        FilesScreen(
                            files = localFiles,
                            selectedCategory = selectedCategory,
                            fileRepository = viewModel.getFileRepository(),
                            onCategoryChange = viewModel::setCategoryFilter,
                            onRefresh = viewModel::refreshFilesAndStorage,
                            onRename = viewModel::renameFile,
                            onDelete = viewModel::deleteFile
                        )
                    }

                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            settings = settings,
                            storageStats = storageStats,
                            readableDestination = viewModel.readableDestination(settings.safTreeUri),
                            onThemeChange = viewModel::setTheme,
                            onLanguageChange = viewModel::setLanguage,
                            onMaxConcurrentChange = viewModel::setMaxConcurrent,
                            onWifiOnlyChange = viewModel::setWifiOnly,
                            onMobileWarningChange = viewModel::setMobileDataWarning,
                            onSpeedLimitChange = viewModel::setGlobalSpeedLimit,
                            onUploadLimitChange = viewModel::setTorrentUploadLimitGlobal,
                            onNotificationsChange = viewModel::setNotificationsEnabled,
                            onCrashOptInChange = viewModel::setFirebaseCrashOptIn,
                            onDestinationPicked = { uri: Uri -> viewModel.setSafDestination(uri) },
                            onClearTempFiles = viewModel::clearTempFiles,
                            onClearBrowserHistory = viewModel::clearBrowserHistory
                        )
                    }
                }
            }
        }
    }
}
