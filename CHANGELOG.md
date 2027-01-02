# Changelog

All notable changes to MacMedia are documented in this file.

## [0.3.4] - 2027-01-02

### Fixed
- **Google Slides & PowerPoint slide counter + live sync (`PresentationAdapter.swift`, `CommandRouter.swift`, `AppController.swift`, `NetworkServer.swift`):**
  - Rewrote Google Slides DOM scanning to check `iframe.punch-present-iframe` and other same-origin iframes *before* the outer `/edit` document, read `textContent` on auto-hidden fullscreen toolbar selectors, match active `[role="option"]` items, and skip outer filmstrip `idx` when fullscreen iframe is open. Added unit-tested `mergeGoogleSlidesChunks(_:)` so Presenter View / active slideshow tabs always win over frozen `/edit` tabs.
  - Fixed PowerPoint slideshow index query (`slide index of slide of slide show view of slide show window 1` with `current show position` fallback), wrapped AppleScript fields individually so errors don't return `nil`, surfaced an Automation permission hint on `-1743`, and fast-pathed frontmost PowerPoint `NEXT_SLIDE`/`PREV_SLIDE` arrow keys (removing the ~400 ms AppleScript delay).
  - Added a lightweight `PresentationWatcher` (1.5s interval, runs only when clients are authenticated and a presentation app is active/running) so moving slides directly on the MacBook updates both Phone and Watch automatically.
- **Aligned volume steps to `5%` everywhere (`CommandRouter.swift`, `MediaAggregator.swift`, `RemoteRepository.kt`, `RemoteMediaPlayer.kt`, `WearApp.kt`):** Changed all remaining `±6%` button/MediaSession steps to `±5%` to match the watch scroll wheel.

### Added & Changed
- **Wear OS 2D vertical settings drawers (`WearApp.kt`):** Added a swipe-up `VerticalPager` drawer on **Media** (Seek step, Refresh media) and **Slides** (Lock controls, End presentation, Crown changes slides toggle, Sync slides) so the global **Settings** page stays focused on app-level options (`Keep screen on`, `Connection / Sync`, `No-Server (BT)`, `End session`).
- **Larger Wear OS slide controls & tap/double-tap timer (`WearApp.kt`):** Decluttered the active Slides screen to keep only the slide count, timer (single tap starts/pauses with live dot indicator, double tap pauses & resets to `00:00`), oversized `Prev` / `NEXT →` buttons (`84dp` tall), **Laser pointer**, and **Show/Hide screen**.
- **Watch wrist laser pointer (`WearPaths.kt`, `PhoneWearBridgeService.kt`, `WearBridgeClient.kt`, `WearApp.kt`):** Added 1-tap toggle wrist-motion Laser pointer using fused gyroscope + accelerometer (with tilt fallback), batched `MOVE_CURSOR:dx,dy` relay over Bluetooth → Phone → Mac (`~22 Hz`, cached node IDs), forced screen-on while active, and automatic laser-off when leaving Slides / locking / entering Ambient.
- **Safe crown slide nav & secondary hardware button (`WearApp.kt`, `WearMainActivity.kt`):** Added high-detent crown slide stepping (`650 ms` cooldown, toggleable in Slide settings) and `KEYCODE_STEM_1` / `KEYCODE_STEM_2` handling when Slides mode is armed.

## [0.3.3] - 2027-01-02

### Fixed
- **OnePlus Watch 3 scrollwheel volume control (`WearMainActivity.kt`, `WearApp.kt`):** Captured `InputDevice.SOURCE_ROTARY_ENCODER` events at the Activity level (`dispatchGenericMotionEvent`) and routed them through a single `SharedFlow` instead of unreliable `FocusRequester` modifiers inside `HorizontalPager`, so turning the crown reliably adjusts volume (with full 360° green arc HUD), live-seeks in the Scrubber, and scrolls Settings.
- **Wear OS foreground persistence (`WearSessionService.kt`, `WearMainActivity.kt`):** Added a `mediaPlayback` foreground service bound to Wear OS `OngoingActivity` (`androidx.wear:wear-ongoing:1.1.0`) so Wear OS returns straight to MacMedia when waking the watch, plus an **"End session"** chip in Watch Settings to stop it cleanly.
- **Google Slides fullscreen iframe slide counter (`PresentationAdapter.swift`):** Updated `slidesJS` to scan accessible same-origin iframes (including `iframe.punch-present-iframe` launched from `/edit`) and `.docs-material-menu-button-flat-default-caption`.

### Added
- **Watch fallback slide counter (`WearApp.kt`):** When a presentation app doesn't expose slide numbers (e.g., PDFs or Canva), the Watch displays a relative `#1`, `#2`, … counter that increments/decrements on `NEXT_SLIDE`/`PREV_SLIDE` (tap to reset to `#1`).

## [0.3.2] - 2027-01-01

### Fixed
- **Google Slides counter & multi-tab merge (`PresentationAdapter.swift`):** Merged JSON state across all Google Slides tabs instead of letting a later tab overwrite Presenter View data; added robust slide index/total extraction for Presenter View, Slideshow nav labels/options, and Edit-mode filmstrip thumbnails.
- **Wear OS volume ring & scrubbing (`WearApp.kt`):** Fixed the green volume HUD arc to sweep the full 360° circle (`startAngle = 270f, endAngle = 270f` so `100%` fills the whole ring) and replaced the coarse `InlineSlider` with a live, tappable/draggable straight seek bar + thumb handle and 4 fixed-step live buttons (`-30s / -10s / +10s / +30s`, scaling to `60s` when seek step is `30s`) plus debounced rotating-crown live seeking.

### Changed
- **Wear OS playback/audio separation & cleanup (`WearApp.kt`):** Removed the non-interactive outer blue playback ring and grouped `-Xs · timeline · +Xs` together above the transport row (`Prev / Play-Pause / Next`), with a dedicated audio-only capsule (`Vol− · %/Muted · Vol+`, tap `%` to mute) at the bottom.
- **Keep Watch app in foreground (`WearMainActivity.kt`, `WearApp.kt`):** Added Always-On `AmbientLifecycleObserver` support (`WAKE_LOCK`, burn-in-safe pure-black minimal monochrome Ambient screen) so waking the watch returns straight to MacMedia, plus an optional **"Keep screen on"** toggle in Watch Settings.
- **Faster Chrome slide switching (`PresentationAdapter.swift`):** Skipped redundant `focusChromePresentationTab()` AppleScript loops when Google Chrome is already frontmost (~500ms faster).

## [0.3.1] - 2027-01-01

### Changed
- **Wear OS dark-glass expressive redesign (3-page pager):**
  - **Ambient artwork backdrop:** Pixel 6 now downscales and caches track artwork (`160×160` JPEG, `<= 28 KB`) in `WearCompactState` and Wear renders it full-bleed behind the Media controls with conditional Gaussian blur (API 31+) and a true-black AMOLED radial vignette (indigo/cyan ambient glow when absent).
  - **MacMedia dark-glass palette & motion:** Cohesive midnight glass pills with `1dp` translucent borders and electric cyan accents matching the Option A app icon, morphing Play/Pause shape (`circle` paused ↔ `rounded squircle` playing), lower dark-glass capsule for `-Xs · Vol− · Vol+ · +Xs`, and tabular numerals (`tnum`) on all timestamps, volume `%`, slide counters, and presentation timer.
  - **Media controls:** Full track/video title with `basicMarquee()` auto-scroll (removed the opaque bundle-ID subtitle), live-ticking outer circular progress ring, tappable timeline bar opening a full-screen `InlineSlider` + rotating-crown scrub overlay, `Prev / Play / Next` main row, configurable `-${seekStepSec}s` / `+${seekStepSec}s` seek buttons, and rotating-crown volume control with an animated volume arc and auto-fading `%` HUD pill.
  - **Spacious Slides cockpit:** Starts in **Standby** with a live connection badge and unlock-only **Enable Slides** button (never enters fullscreen automatically or accidentally turns pages in open PDFs); Active mode shows a top dark-glass slide/timer pill (shifts amber at 15m, coral at 30m), asymmetric dominant **`NEXT →`** pill (`104×68dp`) + circular **`←`** button (`48dp`), and 3 compact dark-glass circular icon-only buttons (`Timer`, `Black screen`, `Lock`).
  - **Native curved Settings (`ScalingLazyColumn` + `PositionIndicator`):** Rotary-scrollable settings list for `Seek step` (`5s/10s/15s/30s`), connection status & manual sync, and `No-Server (BT)` moved off the Slides screen.
- **Phone ↔ Watch bridge (`WearPaths.kt`, `RemoteRepository.kt`, `PhoneWearBridgeService.kt`):** Extended `WearCompactState` with playback timeline, mute, artwork, and presentation metadata, and added `WearCommandCodec` for parameterized `SEEK_FORWARD`, `SEEK_BACKWARD`, `SEEK_TO`, and `SET_VOLUME` commands plus instant optimistic volume pushes.
- **Apple Silicon CI reliability:** Added `concurrency` (`cancel-in-progress: true`) on push workflows, removed `needs: test-protocol` from `build-macos` and `build-android` in `release.yml` so macOS starts immediately in parallel, and added a `macos_runner` dispatch selector (`macos-latest` vs `macos-15`, both arm64).

### Fixed
- **Chrome PWA random-ID app name (`MediaControlAdapter.swift`):** Normalized `com.google.Chrome.*` (plus Brave, Edge, and Safari) bundle prefixes and mapped opaque `>= 20`-char alphanumeric trailing IDs to `"Media"` instead of leaking raw web-app IDs.

## [0.3.0] - 2026-12-26

*(Combines all changes below with the unreleased `0.2.4` fixes — GitHub `macos-15` runner timeouts prevented `v0.2.4` from publishing separately.)*

### Added
- **QR-pinned self-signed TLS/WSS (`:8789`):**
  - macOS generates and persists a self-signed RSA-2048 certificate and PKCS#12 identity under `~/.config/macmedia/` (`0600`) using `/usr/bin/openssl` (zero third-party Swift deps), serves `wss://` on port `8789` via `NWProtocolTLS.Options`, advertises `tls=1`, `wssPort=8789`, and `fp=<sha256-hex>` via Bonjour, and embeds `tls=1&fp=<sha256-hex>` in the Android pairing QR URI.
  - Added plain-English **"Allow Browser Remote (Home Wi-Fi only)"** toggle in the Mac menu bar to shut down legacy `ws://:8787` and `http://:8788` (dropping unencrypted clients) on hotel/conference Wi-Fi while keeping encrypted `wss://:8789` running.
  - Extended Android (`:shared-protocol`, `:app`) to parse/normalize/persist `tlsEnabled` and `certFingerprint`, fail closed when `tls=1` lacks a valid 64-hex SHA-256 digest, pin the exact leaf certificate in OkHttp (`X509TrustManager` + `HostnameVerifier` + `MessageDigest.isEqual`), stop blind retries on certificate mismatch, and remain compatible with legacy `ws://` pairings.
- **Visual macOS Setup Guide (`SetupGuideView`):** Reachable from the menu bar with live green/orange status badges (`X/4`), numbered step-by-step instructions, and direct actions for Accessibility, Screen Recording (including the macOS Sequoia+ monthly re-allow heads-up), Chrome *Allow JavaScript from Apple Events*, and a copyable `brew install media-control` command.
- **Simplified "No-Server" Bluetooth HID Mode:**
  - Android `:app`: added `BluetoothHidController` (`BluetoothHidDevice`, API 28+, conditional API 31+ `BLUETOOTH_CONNECT`/`BLUETOOTH_ADVERTISE` runtime permissions) with a composite Keyboard + Consumer Control + Mouse descriptor, plus `NoServerHidPanel` inside `Remote` (`Wi-Fi Mac` | `No-Server (Bluetooth)`) and a quick-launch card on `Home`.
  - Wear OS `:wear`: added a simple **"No-Server"** button on the Presentation page backed by `WearHidController`; if watch firmware disables/rejects `BluetoothProfile.HID_DEVICE`, shows *"Direct Bluetooth remote isn't supported by this watch — use Mode A/B via your phone."*

## [0.2.4] - 2026-12-26

### Fixed
- **Wear OS black screen:** Switched `WearApp` from `Column { TimeText(); HorizontalPager }` (where `TimeText` expanded vertically and pushed the pager completely off-screen) to Wear Compose `Scaffold(timeText = ..., pageIndicator = ...)`, added explicit white text contrast, and switched the slide action chips to `CompactChip` for round watch screens.
- **Google Slides speaker notes spacing & paragraphs:** Replaced raw `nodeValue` DOM traversal with paragraph/bullet (`p`, `li`) `innerText` extraction (handling nested `<li><p>` and `<ol>`/`<ul>` indentation) and `innerText` fallback so spaces, paragraphs, and bullets stay intact.

### Changed
- **Reclaimed `Present` tab header:** Hid the global MacBook name `TopAppBar` on the `Present` tab to give controls more vertical room, enlarged the slide counter pill (`22sp` bold `X / Y`), and spread out the Play/Stop, Eye, Timer, Reset, and Refresh controls cleanly on their own row.
- **Swipeable slide preview & faster thumbnailing:** Made the preview card respond to left/right swipes to advance/go back, replaced the `/usr/bin/sips` subprocess with native in-memory `ImageIO` JPEG downscaling, and trimmed the post-slide settle delay from `0.16s` to `0.10s`.
- **Cleaner Air Mouse panel:** Removed the redundant `Click` button beside `Hold to aim` / `Lock` (tap-to-click remains in `Touchpad` mode).

## [0.2.3] - 2026-12-26

### Added
- **App icon across all platforms:** Added Option A ("Play + Signal Waves") icon as a macOS squircle `.icns` (built via `sips` + `iconutil`), Android adaptive/round launcher icons (including monochrome themed layer), Wear OS icons, and `512×512` / `1024×1024` masters in `assets/`.
- **Air Mouse pointer mode:** Optional zero-permission gyroscope air mouse (`Sensor.TYPE_GYROSCOPE` fused with gravity for natural yaw flat or upright, plus automatic `TYPE_ACCELEROMETER` tilt fallback) with hold-to-aim clutch, hands-free `Lock` toggle, and `Click` button inside the `Pointer` panel.
- **Big-left / small-right slide promotion carousel:** When `nextPreviewBase64` is provided, advancing slides smoothly moves and scales the right-hand thumbnail into the main left-hand slot.

### Changed
- **Presentation UI polish:** Reordered top toggle chips to `Preview · Notes · Pointer · Buttons` to match section order; showed cleaned presentation title (`activeTitle`) with `App · Slide X / Y` subtitle; added optimistic Play/Stop slideshow toggle with delayed server sync; made timer pill clearly tappable (`Play`/`Pause` icon) and moved the `Reset` button right next to the timer; kept the last captured slide preview visible instead of flashing `"Loading slide preview..."`.
- **Google Slides & native speaker notes fidelity:** Added DOM-structure walker for Google Slides Presenter View (`<p>`, `<div>`, `<br>`, `<ul>`/`<ol>` `<li>` bullets) instead of `innerText` word-splitting, normalized PowerPoint soft breaks (`\u000B`), preserved blank-line paragraphs and short talking-point lists, and added `PresentationAdapter.cleanTitle(_:)`.

## [0.2.2] - 2026-12-25

### Added
- **Dynamic 30/30/30 Presentation UI (`PresentationScreen`):** Equal-weight Preview, Notes, and Prev/NEXT button sections that automatically expand when any section is hidden.
- **Section toggles & auto-hide Notes:** Toggle chips for `Preview`, `Notes`, `Buttons` (hide buttons when using hardware volume keys!), and `Pointer`. Empty speaker notes auto-hide automatically unless manually forced open.
- **Compact icon toolbar:** Play/Stop slideshow icons and Eye open/closed icon (blank/black screen) moved into the top bar alongside the timer pill and refresh icon.
- **Smooth slide animation & next-slide slot:** Directional `AnimatedContent` crossfade/slide transition on slide preview updates; protocol & UI ready for `nextPreviewBase64` beside the current slide.
- **Virtual Pointer & Laser toggle:** Optional zero-drift touchpad panel (`MOVE_CURSOR` + `LEFT_CLICK` with zero snapshot polling overhead on macOS) plus `TOGGLE_LASER` (`L` on Google Slides, `Ctrl+L` on PowerPoint macOS).

## [0.2.1] - 2026-12-25

### Fixed
- **PowerPoint jumping to Google Slides (`PresentationAdapter`):** Isolated native presentation apps (`PowerPoint`, `Keynote`, `Preview`, `Acrobat`, `LibreOffice`) so failed AppleScript commands fall back to `CGEvent` inside that same app and never steal focus to Chrome. Added edit-mode slide stepping for PowerPoint when not in Slide Show view.
- **Google Slides notes formatting (`PresentationAdapter.normalizeNotes`):** Collapsed word-per-line Presenter View `innerText` spans into flowing sentences while preserving real paragraph breaks and bullet lists (unit-tested in `ProtocolAndAuthTests`).
- **Google Slides direct Presenter View buttons:** Clicks `[aria-label="Next slide"]` / `[aria-label="Previous slide"]` via Chrome JS when Presenter View is open (works even if Accessibility isn't granted), falling back to tab focus + `CGEvent`.

### Added
- **50/50 split Presentation UI (`PresentationScreen`):** Bottom half dedicated entirely to huge eyes-free `Prev` (34%) / `NEXT` (66%) buttons + horizontal swipe; top half holds slide counter, timer pill, speaker notes (`A-`/`A+`), and optional live **Slide Preview** toggle.
- **Optional live Slide Preview (macOS):** Behind a `Preview` toggle on the phone and `CGPreflightScreenCaptureAccess()` (never nags). Captures the active presentation window via `/usr/sbin/screencapture` + `sips` downscale (~20–45 KB JPEG) and adds a **Screen Recording (Optional)** grant row in the Mac menu bar.

## [0.2.0] - 2026-12-25

### Added
- **Ergonomic Presentation UI (Android & Web Remote):** Bottom thumb-zone eyes-free `NEXT` / `Prev` buttons (64%/36% split, 210 dp tall), horizontal swipe navigation, distinct haptic feedback (firm single pulse for Next, double-tick for Prev), `FLAG_KEEP_SCREEN_ON` while presenting, compact top timer pill, and scrollable **Speaker Notes** card with `A-`/`A+` font scaling.
- **Smart Presentation Adapters & Speaker Notes (`PresentationAdapter`):** Native AppleScript control + slide counters + real speaker/presenter notes for **Microsoft PowerPoint** and **Apple Keynote**; **Google Slides** auto-focuses deck tab in Chrome and extracts notes/slide numbers from Presenter View when open; **PDF presentations** detect & focus Chrome PDF tabs as well as Preview/Acrobat (`Cmd+L` for Acrobat, `Cmd+Ctrl+F` for Preview); honest `notesStatus` hints when notes aren't exposed.
- **Stable self-signed macOS code signing (`scripts/setup-macos-signing.sh`, `build-macos.sh`, CI workflows):** Optional persistent `.p12` certificate in GitHub Secrets so macOS Accessibility TCC trust survives auto-updates instead of resetting on ad-hoc hashes.

## [0.1.1] - 2026-12-25

### Fixed
- **Next / Previous track on Pixel 6 notification, Watch 3, and Chrome YouTube:**
  - `RemoteMediaPlayer`: switched from a 1-item playlist (where `BasePlayer.seekToNext()` silently drops Next!) to a 3-item virtual playlist centered at index `1` with `COMMAND_SEEK_TO_NEXT_MEDIA_ITEM`, `COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM`, and `maxSeekToPreviousPositionMs = Long.MAX_VALUE`.
  - `ChromeYouTubeAdapter` & `MediaAggregator`: targeted the active/playing Chrome YouTube/YT Music tab by title first, checked button visibility & `aria-disabled` (with `Shift+N` / `Shift+P` fallback on youtube.com), preferred direct Chrome tab control for `NEXT_TRACK`/`PREVIOUS_TRACK` (because Chrome often ignores `media-control next-track` while exiting 0), and fell back to `media-control` otherwise.

## [0.1.0-mvp] - 2026-12-24

### Added
- **In-app auto-updater (`UpdateManager`, `AppUpdater`, `release.yml`):** Added SemVer comparison + HTTPS GitHub-host validation on macOS and Android, automatic/manual update checks against GitHub Releases (supports both public repos with zero config and private repos via optional read-only token), atomic swap-and-relaunch installer on macOS, `FileProvider` APK installer on Android, consistent release-signing config for `:app` & `:wear`, `.github/workflows/release.yml`, `scripts/setup-android-signing.sh`, `scripts/release.sh`, and [docs/AUTO_UPDATE.md](docs/AUTO_UPDATE.md).

### Fixed
- **Pixel 6 / Watch 3 media notification (`MacMediaSessionService`):** Called `addSession(session)` on service creation, configured `DefaultMediaNotificationProvider` with dedicated monochrome vector icon (`ic_media_notification`), and bound via `MediaController.Builder` instead of raw `startForegroundService()` so the Media3 lock-screen/notification card and Wear OS Mode A controls appear reliably without `ForegroundServiceDidNotStartInTimeException`.
- **Volume speed & slider jumping (`SystemAdapter`, `MediaAggregator`, `RemoteRepository`, `MediaScreen`):** Switched macOS volume/mute from slow `osascript` subprocesses (~200–300 ms each) to native **CoreAudio** (`<0.2 ms`, with `osascript` fallback), skipped redundant Chrome/Spotify AppleScript polling on volume changes, added local `volumeDraft` + 60 ms throttling + optimistic updates on Android so tapping `10 → 50` applies instantly in one tap.

### Added
- **Media3 remote device volume (`RemoteMediaPlayer`):** Added `DeviceInfo.PLAYBACK_TYPE_REMOTE` (0–100) and `handleSetDeviceVolume` / `handleIncreaseDeviceVolume` / `handleDecreaseDeviceVolume` / `handleSetDeviceMuted` so OnePlus Watch 3 built-in Media Controls (Mode A) and Pixel 6 hardware volume keys control Mac volume directly.
- **Repository & Documentation:** Monorepo layout, MIT license, `PROJECT_SPEC.md`, `ARCHITECTURE.md`, `DEVELOPMENT_PLAN.md`, `SECURITY.md`, protocol spec (`docs/protocol.md`), 5 ADRs (`docs/decisions/`), integration guides (`docs/integrations/`), and `docs/INSTALL_TOMORROW_MORNING.md`.
- **Protocol v1 Schemas (`protocol/schemas/`):** Language-independent JSON Schema Draft 2020-12 definitions for envelope, pairing/auth/capabilities, media, presentation, and system commands.
- **macOS Companion (`macos/`):** Zero-dependency SwiftPM package (`MacMediaCore` + `MacMediaApp` + `MacMediaCoreTests`) with native menu-bar UI, `NWProtocolWebSocket` server (`:8787`), Bonjour advertisement (`_macmedia._tcp`), embedded zero-install Mobile Web Remote PWA (`:8788`), 6-digit pairing + SHA-256 token store, `media-control` CLI streaming adapter, direct Chrome YouTube/YouTube Music AppleScript/JS adapter, Spotify/Apple Music AppleScript adapter, CGEvent presentation adapter, system volume/lock adapter, Accessibility/Automation permission status, native QR generator, and Launch-at-Login (`SMAppService`).
- **Android & Wear OS (`android/`):** Multi-module Gradle Kotlin project (`:shared-protocol`, `:app`, `:wear`) with verified Maven coordinates (AGP 8.13.2, Gradle 8.14.9, Kotlin 2.2.21, Compose BOM 2025.10.00, Media3 1.8.0, Wear Compose 1.5.2), `NsdManager` discovery, QR pairing, OkHttp WebSocket client with auto-reconnect, DataStore persistence, Media3 `SimpleBasePlayer` + `MacMediaSessionService` (for Pixel 6 lock-screen + OnePlus Watch 3 Mode A native media controls), Wear OS Data Layer relay, and dedicated Compose for Wear OS app (Mode B).
- **Tooling & CI (`scripts/`, `.github/workflows/`):** One-command `scripts/install-mac.sh`, `scripts/build-macos.sh`, `scripts/uninstall-mac.sh`, `scripts/install-android-adb.sh`, zero-dependency Python mock server (`scripts/mock_mac_server.py`), automated E2E protocol verifier (`scripts/test_protocol.py`), and GitHub Actions workflows for macOS, Android/Wear, and protocol tests.

### Notes
- Linux build environment lacked Xcode/Swift and JDK/Android SDK, so native Swift and Gradle compilations are validated by CI / tomorrow morning on the user's MacBook and Android Studio. Protocol schemas, Web Remote JS, XML resources, and live WebSocket E2E protocol flows were executed and verified locally on Linux.
