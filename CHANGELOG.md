# Changelog

## v1.0.0 (2026-12-24)
- Initial real implementation of DownloadX (Kotlin + Jetpack Compose + Material 3).
- Added all 11 dedicated screens (`HomeScreen`, `LinkAnalyzerScreen`, `DownloadsScreen`, `DownloadDetailsScreen`, `BrowserScreen`, `TorrentAddScreen`, `TorrentDetailsScreen`, `FilesScreen`, `SettingsScreen`, `OnboardingScreen`, `PermissionRationaleScreen`).
- Added Room database (`DownloadXDatabase`), Preferences DataStore (`SettingsDataStore`), Roman Urdu + English instant localization, and dark/light/system themes.
- Implemented SSRF-safe `UrlValidator`, HEAD/Range-GET `RedirectResolver`, `ResourceClassifier`, `HlsParser`, `DashParser`, `StreamDownloadCoordinator`, `HttpDownloadEngine`, `ResumeManager`, `SpeedLimiter`, `NetworkConstraintMonitor`, `DownloadCoordinator`, `DownloadForegroundService`, and `DownloadWorker`.
- Implemented pure-Kotlin `TorrentParser` (Magnet + Bencode `.torrent`) and honest P2P engine status notice.
- Isolated disabled ads in `AdsManager.kt` (`ADS_ENABLED = false`).
- Added unit tests, local HTTP server integration tests, Robolectric tests, persistent release keystore metadata, documentation, and `.github/workflows/android-release.yml`.
