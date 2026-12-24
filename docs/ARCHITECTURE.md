# DownloadX Architecture

- **UI Layer:** Jetpack Compose + Material 3, edge-to-edge, adaptive `NavigationBar` (phones) / `NavigationRail` (tablets >= 600dp). Every screen lives in its own file named exactly for that screen (`HomeScreen.kt`, `LinkAnalyzerScreen.kt`, `DownloadsScreen.kt`, `DownloadDetailsScreen.kt`, `BrowserScreen.kt`, `TorrentAddScreen.kt`, `TorrentDetailsScreen.kt`, `FilesScreen.kt`, `SettingsScreen.kt`, `OnboardingScreen.kt`, `PermissionRationaleScreen.kt`).
- **Localization:** Resource-backed English (`res/values/strings.xml`) and Roman Urdu (`res/values-ur/strings.xml`) with instant runtime switching via `ProvideAppLanguage` (LTR layout preserved for Latin-script Roman Urdu).
- **Theme:** Custom palette (`Color.kt`), locally bundled Google Fonts (`Space Grotesk`, `Inter`, `JetBrains Mono`), persisted System / Light / Dark preference in DataStore.
- **Data Layer:** Local-first Room database (`DownloadXDatabase`) storing `download_tasks`, `torrent_tasks`, `browser_history`, and `speed_samples`. Preferences stored in DataStore (`SettingsDataStore`).
- **Download Engine:** `HttpDownloadEngine` (OkHttp streaming, manual SSRF-checked redirects, `ResumeManager`, token-bucket `SpeedLimiter`), `StreamDownloadCoordinator` (non-DRM HLS), `DownloadCoordinator` (queue, concurrency, Wi-Fi-only, exponential backoff retries, startup reconciliation), `DownloadForegroundService` (`dataSync`), and `DownloadWorker` (WorkManager).
- **Resolver Pipeline:** `UrlValidator` → `CloudProviderAdapter` checks → `RedirectResolver` (HEAD with bounded Range-GET fallback) → `ResourceClassifier` → `HlsParser` / `DashParser` → typed `AnalysisResult`.
- **Browser:** Hardened `WebView` (`BrowserSecurityConfig`) with local file/content access disabled, mixed content blocked, Safe Browsing enabled, third-party cookies disabled, and standard `BrowserDownloadListener`.
- **Torrent:** Pure-Kotlin `TorrentParser` (Magnet + Bencode `.torrent`) and `TorrentRepository`. Zero bundled unknown native binaries.
- **Ads Isolation:** `ads/AdsManager.kt` with `ADS_ENABLED = false`, zero ad SDK dependencies, zero network calls.
- **Firebase:** Optional `FirebaseInitializer.kt` operating cleanly in local-only mode without `google-services.json`.
