# Auto-Update Guide

MacMedia ships built-in **GitHub Releases** updaters for both **macOS** and **Android** (no Xcode or Android Studio needed for updates).

## How releases work

1. Push a SemVer tag (e.g. `./scripts/release.sh 0.2.0` → pushes `v0.2.0`).
2. `.github/workflows/release.yml` runs all tests (`test_protocol.py`, `swift test`, `:shared-protocol:test`), stamps the exact version into `Info.plist` and Gradle, builds:
   - `macmedia-macos.zip` (arm64 `MacMedia.app`)
   - `macmedia-android.apk` (Pixel 6)
   - `macmedia-wear.apk` (OnePlus Watch 3)
   and publishes them as a GitHub Release.

## Updating on macOS

- MacMedia checks for updates automatically ~5s after launch, or manually via **Menu bar → Check updates**.
- When a newer version exists, click **Update vX.Y.Z**. MacMedia downloads the zip from GitHub (HTTPS host-verified), unzips with `ditto`, strips Gatekeeper quarantine, quits, swaps `/Applications/MacMedia.app` atomically (with rollback on error), and relaunches itself.
- Paired devices in `~/.config/macmedia/devices.json` are preserved.
- **Persistent macOS Accessibility permission across updates:** Run `./scripts/setup-macos-signing.sh` **once** to generate a self-signed `.p12` certificate and upload `MACOS_CERT_P12_BASE64`, `MACOS_CERT_PASSWORD`, `MACOS_SIGN_IDENTITY` to GitHub Secrets. CI signs every release with that stable identity so macOS TCC pins to your certificate instead of changing ad-hoc hashes.

## Updating on Android (Pixel 6)

- Go to **Settings → Updates → Check for Updates**.
- Tap **Install vX.Y.Z** (Android asks once for **Install unknown apps** permission for MacMedia).
- **Important for seamless in-place updates:** Run `./scripts/setup-android-signing.sh` **once** (or configure `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` in GitHub Secrets). Without a persistent signing key, CI generates a random debug key each run and Android forces an uninstall before installing a new APK.

## Public vs Private repository

- **Public repo:** Zero setup — both apps check and download releases directly with no token.
- **Private repo:** Paste a read-only fine-grained GitHub PAT (`Contents: Read`) under **Token** (macOS menu bar) / **Repo / Token** (Android Settings). Stored only locally (`~/.config/macmedia/updater.json` `0600` on macOS, DataStore on Android).

## Updating Wear OS (`:wear`)

Wear OS restricts silent self-updates outside Google Play, so install `macmedia-wear.apk` from the release page via `./scripts/install-android-adb.sh` whenever watch code changes.
