# Security & Privacy Policy Notes

- **Local-First:** No login or cloud account required. Downloaded files, history, and tasks remain on the device.
- **TLS & Network Security:** `network_security_config.xml` enforces system TLS trust anchors and blocks cleartext HTTP by default. OkHttp never trusts all certificates.
- **SSRF Protection:** `UrlValidator` rejects dangerous schemes (`javascript:`, `file:`, `content:`, `intent:`, `data:`) and blocks loopback (`127.0.0.1`, `::1`, `localhost`), RFC1918 private ranges, link-local (`169.254.0.0/16` metadata), multicast, and carrier-grade NAT addresses on both initial URLs and every redirect hop.
- **Redaction:** `Redaction.kt` masks tokens, signatures, keys, cookies, and query strings in diagnostic UI views and logs.
- **Permissions:** Minimum permissions only (`INTERNET`, `ACCESS_NETWORK_STATE`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`). Uses MediaStore Downloads (Android 10+) and SAF — no broad storage, contacts, SMS, location, camera, mic, VPN, or Accessibility permissions.
- **APKs:** Treated as untrusted files. Never auto-installed. Explicit warning shown before launching Android's package installer.
- **Ads:** Completely disabled (`AdsManager.ADS_ENABLED = false`) with no ad SDK included.
- **Firebase:** Optional only; never uploads downloaded files, browsing history, cookies, full URLs, or credentials.
