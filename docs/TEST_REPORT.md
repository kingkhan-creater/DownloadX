# DownloadX Test Report

**Build:** `DownloadX v1.0.0 (versionCode 1)`  
**Date (UTC):** `2026-12-24`  
**Debug Compile (`compile_applet`):** PASS  
**Unit, Integration & Robolectric Tests (`:app:testDebugUnitTest`):** PASS (12/12 executed)

## Verified Automated Suites

1. **`DownloadXCoreUnitTest` (PASS):**
   - `urlValidator_rejectsDangerousSchemesAndSsrfTargets`
   - `filenameSanitizer_preventsTraversalAndHandlesContentDisposition`
   - `resourceClassifier_detectsDirectHlsDashApkAndWebpage`
   - `resumeManager_validatesPartialRangeAndEtagMatch`
   - `hlsAndDashParsers_detectVariantsAndDrm`
   - `torrentParser_decodesMagnetAndBencodeTorrentFile`
   - `redactionAndWifiPolicy_workCorrectly`
2. **`DownloadIntegrationTest` (PASS — real local JDK `HttpServer`):**
   - `directDownloadAndRangeResume_matchExactBytes` (64 KB full transfer + HTTP 206 resume from byte 10,000 verified byte-for-byte)
   - `linkAnalyzer_handlesHead404FallbackAndWebpageClassification` (direct attachment classification + HEAD 404 → GET 301 redirect → `WEBPAGE_ONLY`)
3. **`ExampleRobolectricTest` (PASS — `@Config(sdk = [36])`):**
   - `appNameAndAdsDisabledAreVerified`
   - `romanUrduResourcesLoadProperly`

## Live Reference Link Test
See `docs/REFERENCE_LINK_TEST.md` for full factual evidence on `https://v.moviebox.ph/QwlOJOd9CY8`.

## Not Verified in Container Environment
- Real device / emulator interactive UI testing (no Android emulator or ADB available in this build environment).
- GitHub Actions workflow execution on a live remote GitHub repository (requires user pushing the repo and adding GitHub Secrets).
- Full P2P BitTorrent swarming (pure-Kotlin metadata parser is implemented and verified; native P2P engine such as `libtorrent4j` is not bundled in v1.0.0).
