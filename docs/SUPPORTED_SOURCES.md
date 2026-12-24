# DownloadX — Supported Sources & Limitations Matrix

| Source / Protocol | Support Status in v1.0.0 | Notes |
|---|---|---|
| Direct HTTP/HTTPS files | **Supported** | Streaming disk writes, SSRF redirect checks, safe Range/206 resume with ETag/Last-Modified validation, real SpeedLimiter, Wi-Fi-only policy. |
| Non-DRM HLS (`.m3u8`) | **Supported** | Pure-Kotlin master/media playlist parser, real rendition selection, segment-by-segment download and atomic concatenation. |
| Encrypted / DRM HLS (`#EXT-X-KEY` != `NONE`) | **Blocked (Honest)** | Marked `DRM_UNSUPPORTED`. No key extraction or decryption attempted. |
| Non-DRM DASH (`.mpd`) | **Partial** | XML manifest parsed and representations listed; `<ContentProtection>` DRM flagged unsupported. Multi-track video+audio muxing is planned for a future release. |
| Magnet URIs & `.torrent` files | **Metadata Only** | Real pure-Kotlin Magnet (hex/base32) + Bencode `.torrent` parser with SHA-1 info-hash, file list, trackers, Room persistence, Web Seed HTTP download hand-off, and external torrent client hand-off. Full P2P swarming requires a native engine (`libtorrent4j`) not bundled in v1. |
| Built-in Browser downloads | **Supported** | Hardened WebView + standard `DownloadListener` opens confirmation sheet before queueing. |
| Google Drive / Dropbox / OneDrive | **Adapter Detection** | Recognizes official share links, avoids bypassing login/quotas/virus-scan pages, directs users to Browser for official authorized download. |
| Streaming Webpages (e.g., MovieBox share pages) | **Webpage Only** | Accurately reported as `WEBPAGE_ONLY` with Open in Browser / Copy / Share actions. |
| APK files | **Ordinary File Download** | Local metadata inspection (`PackageManager.getPackageArchiveInfo`), explicit safety warning, user-controlled Android installer. Never auto-installed. |
