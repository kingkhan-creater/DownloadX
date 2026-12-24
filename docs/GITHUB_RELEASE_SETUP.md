# GitHub Secrets aur Release Setup (Roman Urdu Guide)

Is workflow file (`.github/workflows/android-release.yml`) se GitHub khud aapki signed APK build aur publish karega, aur sirf **latest 3 DownloadX APK releases** rakhega.

## Step 1: Keystore ko Base64 mein convert karein

Apne computer par terminal kholein aur `downloadx-release.jks` file ko base64 banayein:

```bash
base64 -w 0 release-secrets/downloadx-release.jks
```

*(macOS par: `base64 -i release-secrets/downloadx-release.jks | tr -d '\n'`)*

Jo lamba text output aaye use copy karein. **Keystore file ko GitHub repo mein kabhi commit na karein.**

## Step 2: GitHub Repository Secrets add karein

Apni GitHub repository kholein → **Settings** → **Secrets and variables** → **Actions** → **New repository secret**:

| Secret Name | Value |
|---|---|
| `DOWNLOADX_KEYSTORE_BASE64` | Base64 encoded keystore text |
| `DOWNLOADX_KEY_ALIAS` | `downloadx_release` |
| `DOWNLOADX_KEYSTORE_PASSWORD` | Aapka keystore password |
| `DOWNLOADX_KEY_PASSWORD` | Aapka key password |

## Step 3: Version update aur Release trigger karna

1. `app/build.gradle.kts` mein `versionCode` (har bar barhayein, maslan `2`) aur `versionName` (maslan `"1.0.1"`) update karein.
2. Git tag push karein:

```bash
git tag v1.0.1
git push origin v1.0.1
```

GitHub Actions khud:
- Unit tests aur lint chalayega
- Signed APK build aur verify karega
- SHA-256 checksum file banayega
- GitHub Release publish karega (`DownloadX-v1.0.1.apk`)
- Sirf aakhri 3 DownloadX APK releases rakh kar purani releases safely delete kar dega
