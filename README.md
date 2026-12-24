# MacMedia

Open-source, local-first universal remote control for **macOS**, **Android**, and **Wear OS** — built so you can control **YouTube in Chrome**, media apps, and presentations from your phone or smartwatch without mandatory accounts, subscriptions, or cloud servers.

## Fastest way to control YouTube tomorrow morning

1. On your **MacBook**, clone or copy this repo and run:
   ```bash
   ./scripts/install-mac.sh
   ```
   This installs `media-control` via Homebrew (if available), builds the native Swift menu-bar app (`MacMedia.app`), installs it to `/Applications/MacMedia.app`, and opens it.
2. Click the **MacMedia** icon in the macOS menu bar.
3. **Option A — Zero-install instant control (10 seconds):**  
   Switch the QR tab to **Web Remote** and scan it with your **Pixel 6 Camera**. Chrome opens a touch-friendly remote paired via a one-time 6-digit code. You can play/pause, skip, seek ±10s, scrub, change volume, switch YouTube tabs, and advance slides immediately.
4. **Option B — Native Android app + Media3 lock-screen & OnePlus Watch 3 media controls:**  
   Open `android/` in Android Studio (or push to GitHub to build via `.github/workflows/build-android.yml`), install the APK on your Pixel 6, and scan the **Android App** QR code. Active Mac media is published via AndroidX Media3 `MediaSessionService`, so lock-screen controls, notifications, and **OnePlus Watch 3 native media controls** work automatically.
5. **Option C — Dedicated Wear OS app (optional):**  
   Install the `:wear` APK on your OnePlus Watch 3 for swipeable Media + Presentation controls with a live timer and haptic feedback, relayed through the Pixel 6.

See [docs/INSTALL_TOMORROW_MORNING.md](docs/INSTALL_TOMORROW_MORNING.md) for the complete step-by-step walkthrough and troubleshooting guide.

## Repository layout

| Path | Purpose |
|---|---|
| `protocol/schemas/` | Language-independent JSON Schemas (Draft 2020-12) for Protocol v1 |
| `macos/` | Native Swift menu-bar app (`MacMediaCore` + `MacMediaApp` + XCTest suite), zero external Swift dependencies |
| `android/` | Gradle multi-module Kotlin project: `:shared-protocol`, `:app` (Pixel 6 + Media3), `:wear` (OnePlus Watch 3) |
| `scripts/` | One-command macOS installer/uninstaller, ADB sideloader, Python mock server, E2E protocol tests |
| `docs/` | Protocol spec, ADRs, integration guides (Chrome YouTube, presentations, Tailscale), morning install checklist |
| `.github/workflows/` | CI pipelines for macOS app build, Android/Wear APKs, and protocol schema/E2E tests |

## MVP status & honest platform notes

Built & verified **on Linux**:
- Protocol v1 JSON Schemas validated programmatically.
- Embedded **Mobile Web Remote PWA** JS syntax validated via `node --check`.
- End-to-end WebSocket protocol suite (`scripts/test_protocol.py`) verified live against `scripts/mock_mac_server.py`.
- All Android XML manifests/resources and Swift/Kotlin structural checks verified.

**Requires native toolchain tomorrow morning (or GitHub Actions runners):**
- `macos/` SwiftPM compile & `XCTest` (needs macOS + Xcode Command Line Tools).
- `android/` `:app` & `:wear` Gradle assemble & JUnit tests (needs JDK 17 + Android SDK).

See [CHANGELOG.md](CHANGELOG.md), [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md), and [docs/decisions/](docs/decisions/) for details and trade-offs.

## License

[MIT](LICENSE)
