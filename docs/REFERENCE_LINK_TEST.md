# DownloadX Reference Link Compatibility Test

**Tested URL:** `https://v.moviebox.ph/QwlOJOd9CY8`  
**Tested Date (UTC):** `2026-12-24T06:25:05Z`  
**App / Build Version:** `DownloadX 1.0.0 (versionCode 1)`  
**Result Status:** `WEBPAGE_ONLY — No direct downloadable media file exposed in public HTML response`

## Test Procedure

1. Performed a standard `HEAD` request following up to 10 redirects with a mobile Chrome User-Agent.
2. Because `HEAD` returned `404`, performed a bounded `GET` request with `Range: bytes=0-8191` (mirroring `RedirectResolver.kt`'s exact fallback logic).
3. Inspected the public HTML response strictly in memory (123,035 bytes) for `<video>`, `<source>`, and direct `.mp4` / `.m3u8` / `.mpd` / `.webm` / `.mkv` URLs.
4. No DRM bypass, login bypass, undocumented API extraction, or anti-bot circumvention was attempted.
5. No media file was downloaded or retained.

## Observed Network Outcome

### 1. HEAD Request
- **Status:** `HTTP/2 404`
- **Content-Type:** `text/plain; charset=utf-8`
- **Content-Length:** `19`
- **Server:** `istio-envoy` via CloudFront
- **Takeaway:** This endpoint does not resolve the share redirect on `HEAD`. DownloadX's `RedirectResolver` therefore falls back to a bounded `GET` range request.

### 2. Bounded GET Request (`Range: bytes=0-8191`)
- **Hop 1 (`301`):** `https://v.moviebox.ph/QwlOJOd9CY8` → `https://movie-box.co/detail/eetha-hindi-cam-mdHvI4iADn5?[query redacted]`
- **Hop 2 (`301`):** `https://movie-box.co/detail/eetha-hindi-cam-mdHvI4iADn5?[query redacted]` → `https://moviebox01.com/detail/eetha-hindi-cam-mdHvI4iADn5?[query redacted]`
- **Final Status:** `HTTP/2 206`
- **Final Content-Type:** `text/html;charset=utf-8`
- **Content-Range:** `bytes 0-8191/123059`
- **Framework:** Nuxt SSR HTML webpage (`<!DOCTYPE html>...`)

### 3. Public HTML Inspection (In-Memory Only)
- **Bytes read:** `123,035` (HTML document only)
- **`<video>` / `<source>` tags found:** `0`
- **Direct `.mp4` / `.m3u8` / `.mpd` / `.webm` / `.mkv` URLs found:** `0`

## Transfer Initiation & Cancellation Confirmation

- **Was a downloadable media file exposed?** **No.**
- **Was any video/movie transfer initiated?** **No.** Only an 8 KB HTML range probe was read to confirm the response headers and HTML signature.
- **Partial data cleanup:** Temporary probe file `/tmp/mb_sample.bin` (8,192 bytes of HTML CSS/markup) was immediately deleted right after inspection. Zero media bytes were retained.

## App Behavior for This Link

When a user pastes `https://v.moviebox.ph/QwlOJOd9CY8` into DownloadX:
- `LinkAnalyzer` follows both `301` redirects safely (using GET fallback after HEAD returns `404`).
- `ResourceClassifier` accurately classifies the final response as **`WEBPAGE`** (`text/html`).
- Status shown: **`WEBPAGE_ONLY`** — *"This page does not expose a supported downloadable file."* / *"Ye link webpage kholta hai; direct downloadable file nahi mili."*
- Available user actions: **Open in Browser**, **Copy Link**, and **Share Link**. No automatic download occurs.
