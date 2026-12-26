# MacMedia

Open-source, local-first universal remote control for **macOS**, **Android**, and **Wear OS** — built to control **YouTube in Chrome**, media apps, and presentations from your phone or smartwatch without mandatory accounts, subscriptions, or cloud servers.

## Install (latest release — no Xcode or Android Studio needed)

Download from [**GitHub Releases (`latest`)**](https://github.com/viktor-lesyk/macmedia/releases/latest):

1. **MacBook:** Download & unzip `macmedia-macos.zip`, move `MacMedia.app` to `/Applications/`, then run:
   ```bash
   brew install media-control
   xattr -dr com.apple.quarantine /Applications/MacMedia.app
   open /Applications/MacMedia.app
   ```
   - Click the **MacMedia** icon in the macOS menu bar → **Allow** incoming network connections if prompted.
   - *(Optional, recommended for YouTube Next/Prev & multi-tab targeting)* In Chrome: **View → Developer → Allow JavaScript from Apple Events**.
   - *(Optional, for presentations)* **System Settings → Privacy & Security → Accessibility** → enable **MacMedia**.
2. **Pixel 6 — Instant (10 sec, no APK):** Menu bar → **Web Remote (Instant)** → scan with Camera.
3. **Pixel 6 — Native app + Watch 3 Mode A (Media + Volume + Next/Prev):**  
   Install `macmedia-android.apk`, grant **Notifications**, scan the **Android App** QR code. AndroidX Media3 mirrors playback to the lock screen, notification shade, and **OnePlus Watch 3 built-in Media Controls**.
4. **OnePlus Watch 3 — Mode B (optional dedicated app):**  
   Sideload `macmedia-wear.apk` via `./scripts/install-android-adb.sh` for swipeable Media + Presentation controls with timer and haptics.

### Auto-Updates
Both apps include built-in **GitHub Releases** updaters (no tokens needed on the public repo):
- **macOS:** Menu bar → **Check updates** → **Update vX.Y.Z** (swaps `/Applications/MacMedia.app` & relaunches).
- **Android:** **Settings → Updates → Check for Updates → Install vX.Y.Z** (in-place update, keeps pairing).

See [docs/AUTO_UPDATE.md](docs/AUTO_UPDATE.md) and [docs/INSTALL_TOMORROW_MORNING.md](docs/INSTALL_TOMORROW_MORNING.md) for details and troubleshooting.

## Verified Status (`v0.2.3`)

Tested live on **MacBook Pro M1 (macOS 27.2.1)** + **Pixel 6** + **OnePlus Watch 3**:
- Native Swift menu-bar app, Bonjour discovery, QR pairing, SHA-256 token storage, CoreAudio volume (`<0.2 ms`), custom app icon across macOS/Android/Wear OS.
- Pixel 6 Media3 notification & lock-screen card, instant `10 → 50` volume slider, play/pause, seek, next/previous track on Chrome YouTube / Spotify / Apple Music.
- OnePlus Watch 3 Mode A native media controls + volume + track switching.
- Dynamic 30/30/30 Presentation UI (`Preview · Notes · Pointer · Buttons`) with Google Slides + PowerPoint/Keynote native speaker notes, optional Screen Recording slide preview with promotion carousel, hardware volume keys, timer + Reset, blank/black screen, laser toggle (`L` / `Ctrl+L`), virtual touchpad, and zero-permission gyroscope/accelerometer Air Mouse.
- In-app auto-updater & consistently signed GitHub Releases (`v0.1.0` → `v0.2.3`).

See [CHANGELOG.md](CHANGELOG.md) for the full release history and [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md) for upcoming work (QR-pinned TLS/WSS, visual permission onboarding, bundled `media-control`, Bluetooth HID no-server mode, and public-release roadmap).

## Repository layout

| Path | Purpose |
|---|---|
| `protocol/schemas/` | Language-independent JSON Schemas (Draft 2020-12) for Protocol v1 |
| `macos/` | Native Swift menu-bar app (`MacMediaCore` + `MacMediaApp` + XCTest suite), zero external Swift dependencies |
| `android/` | Gradle multi-module Kotlin project: `:shared-protocol`, `:app` (Pixel 6 + Media3), `:wear` (OnePlus Watch 3) |
| `scripts/` | Build/install/uninstall helpers, persistent Android signing setup, tag release script, Python mock & E2E tests |
| `docs/` | Protocol spec, auto-update guide, ADRs, integration guides (Chrome YouTube, presentations, Tailscale) |
| `.github/workflows/` | CI pipelines for macOS, Android/Wear, protocol tests, and signed tag releases |

See [CHANGELOG.md](CHANGELOG.md), [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md), [ARCHITECTURE.md](ARCHITECTURE.md), and [SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE)
