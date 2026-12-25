# MacMedia Development Plan

## Phase 0 — Research, Architecture & Protocol (DONE)
- **Scope:** Prior-art survey (`macremote`, `media-control`, CmdPalm, Soduto), macOS 15.4+/Tahoe/27 MediaRemote analysis, Wear OS HID research, MIT license, monorepo structure, Protocol v1 JSON Schemas, ADRs.
- **Verified:** All 5 schemas pass validation in `scripts/test_protocol.py`.

## Phase 1 — macOS Companion & Command Server (VERIFIED ON HARDWARE — v0.1.1)
- **Scope:** Zero-dependency SwiftPM package (`MacMediaCore` + `MacMediaApp`), menu-bar app, `NWListener` WebSocket (`:8787`), embedded HTTP Web Remote (`:8788`), Bonjour (`_macmedia._tcp`), 6-digit pairing + SHA-256 token store, native CoreAudio volume/mute, permissions UI, diagnostics, `XCTest` suite.
- **Verified:** Built on `macos-15` arm64 runner, 5/5 XCTests passing, running on MacBook Pro M1 (macOS 27.2.1).

## Phase 2 — Android Connection & Pairing (VERIFIED ON HARDWARE — v0.1.1)
- **Scope:** `:shared-protocol` + `:app` Gradle setup, `NsdManager` discovery, QR scan (`zxing-android-embedded`) + manual IP/Tailscale connect, `OkHttp` WS client with backoff reconnect & heartbeat, DataStore persistence.
- **Verified:** `:shared-protocol` JUnit tests passing; permanently signed APK running on Pixel 6.

## Phase 3 — Presentation MVP (PARTIAL — NEEDS GOOGLE SLIDES FIX)
- **Scope:** Capability-based `PresentationAdapter`, frontmost app bundle detection, `CGEvent` keyboard injection, volume-button navigation option on Android, presentation timer + haptics.
- **Known issue:** Google Slides tab navigation reported non-working after updates — likely ad-hoc Accessibility TCC hash invalidation and/or unfocused Slides tab. Next: dedicated Chrome Google Slides AppleScript/JS adapter + Accessibility trust check.

## Phase 4 — Media MVP (VERIFIED ON HARDWARE — v0.1.1)
- **Scope:** Multi-layer `MediaAggregator` combining `media-control` (`stream --micros`), direct Google Chrome YouTube/YouTube Music AppleScript/JS adapter (title/playing-tab targeting, visible/enabled button check + `Shift+N`/`Shift+P` fallback), Spotify/Apple Music native AppleScript fallback, native CoreAudio system volume.
- **Verified:** Play/pause, instant volume slider (`10 → 50`), and Next/Previous track working on Chrome YouTube from Pixel 6.

## Phase 5 — Android Media3 MediaSession (VERIFIED ON HARDWARE — v0.1.1)
- **Scope:** `RemoteMediaPlayer : SimpleBasePlayer` (3-item virtual playlist centered at index 1 + `PLAYBACK_TYPE_REMOTE` device volume) + `MacMediaSessionService` (`addSession` + `DefaultMediaNotificationProvider` + `MediaController.Builder` binding).
- **Verified:** Notification card visible on Pixel 6; OnePlus Watch 3 Mode A sees media, controls volume instantly, and switches tracks.

## Phase 6 — Advanced Presentation Integrations (Post-MVP)
- Dedicated Chrome Google Slides tab targeting (focus/advance without relying purely on frontmost `CGEvent`); Keynote/PowerPoint AppleScript slide count/current slide/notes; countdown warning haptics.

## Phase 7 — Wear OS Dedicated App (BUILT — Pending watch sideload smoke test)
- **Scope:** `:wear` Compose for Wear OS app (Media page + Presentation page + live timer + haptic feedback) relayed through Pixel 6 via `MessageClient`/`DataClient`, signed with matching release keystore.

## Phase 8 — Direct Bluetooth HID Research (RESEARCH COMPLETE — Deferred)
- **Outcome:** See [ADR-0005](docs/decisions/0005-wear-os-and-bluetooth-hid-research.md). `BluetoothHidDevice` on Wear OS OEM builds (including OnePlus Watch 3) is typically restricted/disabled; Mode A + Mode B phone relay is the reliable path.

## Phase 9 — Computer Remote (Placeholder scaffolded)
- **Scope:** Separate `input.*` / `system.*` namespace & Accessibility permission gate for trackpad, scroll, keyboard/text input, brightness, custom macro deck.

## Phase 10 — Packaging, Auto-Updates & Release (DONE FOR v0.1.1; TLS/WSS pending)
- **Done:** Public repo (`viktor-lesyk/macmedia`), noreply commit history, persistent Android release keystore in GitHub Secrets, CI-gated `release.yml`, macOS & Android in-app GitHub Releases auto-updaters (`v0.1.0` → `v0.1.1` verified!).
- **Next:** Optional stable local/Developer ID macOS code signing (stops TCC Accessibility reset on updates!), optional self-signed TLS/WSS pinning for untrusted Wi-Fi, app icon.
