# DownloadX

Local-first Android download manager built with **Kotlin + Jetpack Compose + Material 3**, supporting Roman Urdu and English, dark and light themes, direct HTTP/HTTPS downloads with safe Range resume, non-DRM HLS stream downloads, hardened built-in browser hand-off, Magnet & `.torrent` metadata parsing, and local file management.

## Requirements
- Android 7.0+ (`minSdk = 24`)
- Target SDK `37`
- JDK 17 / Gradle Kotlin DSL

## Key Capabilities
- **Link Analyzer:** SSRF-safe validation, HEAD → bounded Range-GET redirect fallback, MIME/Content-Disposition classification, honest webpage & DRM detection.
- **Download Engine:** Streaming OkHttp transfers, token-bucket `SpeedLimiter`, Wi-Fi-only policy, configurable concurrency, Room persistence, WorkManager & `dataSync` foreground service notifications.
- **Built-in Browser:** Hardened WebView with standard `DownloadListener` confirmation sheet.
- **Torrent Metadata:** Pure-Kotlin Magnet URI & Bencode `.torrent` parser (file list, trackers, SHA-1 info-hash, web-seed download, external client launch). Full P2P swarming engine is planned for a future release.
- **Ads:** Strictly disabled in v1.0.0 (`ads/AdsManager.kt`).

## Build & Test
```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

See `docs/` for architecture, supported sources matrix, reference link test evidence, security/privacy notes, and GitHub release instructions.
