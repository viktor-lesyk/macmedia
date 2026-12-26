# MacMedia Development Plan

## Phase 0 — Research, Architecture & Protocol (DONE)
- **Scope:** Prior-art survey (`macremote`, `media-control`, CmdPalm, Soduto), macOS 15.4+/Tahoe/27 MediaRemote analysis, Wear OS HID research, MIT license, monorepo structure, Protocol v1 JSON Schemas, ADRs.
- **Verified:** All 5 schemas pass validation in `scripts/test_protocol.py`.

## Phase 1 — macOS Companion & Command Server (VERIFIED ON HARDWARE — v0.2.3)
- **Scope:** Zero-dependency SwiftPM package (`MacMediaCore` + `MacMediaApp`), menu-bar app, `NWListener` WebSocket (`:8787`), embedded HTTP Web Remote (`:8788`), Bonjour (`_macmedia._tcp`), 6-digit pairing + SHA-256 token store, native CoreAudio volume/mute, permissions UI, diagnostics, `XCTest` suite, app icon (`.icns`).
- **Verified:** Built on `macos-15` arm64 runner, XCTests passing, running on MacBook Pro M1.

## Phase 2 — Android Connection & Pairing (VERIFIED ON HARDWARE — v0.2.3)
- **Scope:** `:shared-protocol` + `:app` Gradle setup, `NsdManager` discovery, QR scan (`zxing-android-embedded`) + manual IP/Tailscale connect, `OkHttp` WS client with backoff reconnect & heartbeat, DataStore persistence.
- **Verified:** `:shared-protocol` JUnit tests passing; permanently signed APK running on Pixel 6.

## Phase 3 — Presentation MVP & Advanced Controls (VERIFIED ON HARDWARE — v0.2.3)
- **Scope:** Capability-based `PresentationAdapter` with isolated native apps (`PowerPoint`, `Keynote`, `Preview`, `Acrobat`, `LibreOffice`) + `Google Slides` DOM walker & direct Presenter View buttons; dynamic 30/30/30 UI (`Preview · Notes · Pointer · Buttons`), optional Screen Recording slide preview with big-left/small-right promotion carousel, hardware volume-key navigation, timer + Reset, blank/black toggle, laser toggle (`L`/`Ctrl+L`), virtual touchpad, and zero-permission gyroscope/accelerometer Air Mouse.
- **Verified:** Working on MacBook Pro M1 + Pixel 6 (`v0.2.0`–`v0.2.3`).

## Phase 4 — Media MVP (VERIFIED ON HARDWARE — v0.1.1+)
- **Scope:** Multi-layer `MediaAggregator` combining `media-control` (`stream --micros`), direct Google Chrome YouTube/YouTube Music AppleScript/JS adapter (title/playing-tab targeting, visible/enabled button check + `Shift+N`/`Shift+P` fallback), Spotify/Apple Music native AppleScript fallback, native CoreAudio system volume.
- **Verified:** Play/pause, instant volume slider (`10 → 50`), and Next/Previous track working on Chrome YouTube from Pixel 6.

## Phase 5 — Android Media3 MediaSession (VERIFIED ON HARDWARE — v0.1.1+)
- **Scope:** `RemoteMediaPlayer : SimpleBasePlayer` (3-item virtual playlist centered at index 1 + `PLAYBACK_TYPE_REMOTE` device volume) + `MacMediaSessionService` (`addSession` + `DefaultMediaNotificationProvider` + `MediaController.Builder` binding).
- **Verified:** Notification card visible on Pixel 6; OnePlus Watch 3 Mode A sees media, controls volume instantly, and switches tracks.

## Phase 6 — Ongoing Polish (In Progress)
- **Security (NEXT):** Self-signed TLS/WSS (`wss://`) with SHA-256 certificate fingerprint pinning in QR code (safe on conference/hotel Wi-Fi without external CA).
- **macOS onboarding & zero-Homebrew (NEXT):** Visual permission setup guide (Accessibility, Screen Recording with Sequoia+ monthly re-prompt notice, Automation), plus bundling `ungive/mediaremote-adapter` (`BSD-3-Clause`) inside `MacMedia.app` so users don't need `brew install media-control`.
- **Countdown warning haptics & ongoing UX polish** from daily dogfooding.

## Phase 7 — Wear OS Dedicated App (BUILT — Pending watch sideload smoke test)
- **Scope:** `:wear` Compose for Wear OS app (Media page + Presentation page + live timer + haptic feedback) relayed through Pixel 6 via `MessageClient`/`DataClient`, signed with matching release keystore.

## Phase 8 — Simplified "No-Server" Bluetooth HID Mode (PLANNED — NEXT)
- **Context:** See [ADR-0005](docs/decisions/0005-wear-os-and-bluetooth-hid-research.md). One-way controls only (slide arrows, mouse/click, play/pause — no notes, previews, or metadata), useful on borrowed conference laptops where no companion app can be installed.
- **Scope:** Android phone `BluetoothHidDevice` (API 28+) No-Server mode + runtime `getProfileProxy(..., HID_DEVICE)` availability probe for `:wear` (enabled only if watch firmware exposes it).

## Phase 9 — Computer Remote (Partially shipped in v0.2.2–v0.2.3)
- **Scope:** Virtual touchpad + Air Mouse shipped inside Presentation `Pointer` panel; full keyboard/text input, brightness, and custom macro deck remain future scope.

## Phase 10 — Packaging, Auto-Updates & Personal Release (DONE FOR v0.2.3)
- **Done:** Public MIT repo (`viktor-lesyk/macmedia`), noreply commit history, persistent Android release keystore + optional self-signed macOS `.p12` cert in GitHub Secrets, CI-gated `release.yml`, macOS & Android in-app GitHub Releases auto-updaters, custom app icon across all platforms.
- **Now:** Continue sideloading and dogfooding daily before any store launch.

---

## Public Release Roadmap (Deferred Until Dogfooding & Reddit/GitHub Validation)

### P0 — Pre-Launch Validation (Free, $0)
- Record a short demo video (Mac + Pixel + Watch 3: YouTube→Watch Mode A + Slides notes/preview/air mouse).
- Share GitHub Release on Reddit (`r/macbook`, `r/googlepixel`, `r/WearOS`) / Show HN to validate real demand outside personal use.

### P1 — Rebrand, Licensing & Store Publishing
- **Rebrand off `"MacMedia"` (P1):** Apple trademark guidelines disallow `"Mac"` + generic `"Media"`. Pick a distinctive, cross-platform-ready name (avoid overly generic words like `Remotely`/`Remoted`/`Remoto` — check USPTO, EUIPO, Play Store, App Store, domains, and GitHub first).
- **License decision (P1):** Current repo (`v0.1.0`–`v0.2.3`) is MIT (sole author: Viktor Lesyk). Decide before public launch whether to stay MIT (charging for store convenience / Pro add-ons) or restart future versions under a new name/license.
- **Monetization model (P1):** Free base app + optional **one-time Pro IAP** (no subscription; covers presenter pro features / Wear Mode B).
- **Google Play publishing ($25 one-time, Personal account / Dutch `eenmanszaak`):**
  - *Note:* Dutch `eenmanszaak` typically registers as a **Personal** Play account (Organization usually requires a B.V. + corporate D-U-N-S).
  - EU DSA / Trader Status: public verified KVK address & phone accepted.
  - Run **12 testers / 14 consecutive days** Closed Test (shared `applicationId` lets phone testers satisfy both phone + Wear OS).
  - Play-specific build cleanup: unique `versionCode`s for `:app` vs `:wear`, Gradle `github` vs `play` flavor (strip `REQUEST_INSTALL_PACKAGES` on Play, use In-App Updates API), replace global `usesCleartextTraffic="true"` with `network_security_config.xml` (or WSS), `FOREGROUND_SERVICE_MEDIA_PLAYBACK` console declaration + demo video, Privacy Policy URL + Data Safety form, Wear OS App Quality audit (OLED black, visible time, ongoing activity chip, round clipping, scroll indicators), Play Billing (`15%` fee tier = 10% service + 5% billing under $1M/yr).
  - *Big UX win:* Play Store auto-installs the Wear OS companion app (eliminating ADB sideloading).
- **Apple Developer Program notarization ($99/yr — defer until validated):** Eliminates Gatekeeper "unidentified developer" hard block for non-developer Mac users and prevents TCC resets across updates.

### P2 — Cross-Platform Expansion
- **Windows Companion Server (P2):** Reuse Protocol v1 JSON schema so Android, Wear OS, and PWA work unchanged. Use Windows `GlobalSystemMediaTransportControls` (SMTC), `IAudioEndpointVolume`, `SendInput`, and PowerPoint COM; add a tiny Chrome extension if Google Slides notes / YouTube multi-tab targeting are needed on Windows (which can also replace Chrome's Apple Events JS toggle on macOS). *Deferred until access to a Windows machine/VM or beta tester for live verification.*
