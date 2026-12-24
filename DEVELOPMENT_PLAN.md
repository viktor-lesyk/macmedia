# MacMedia Development Plan

## Phase 0 — Research, Architecture & Protocol (DONE)
- **Scope:** Prior-art survey (`macremote`, `media-control`, CmdPalm, Soduto), macOS 15.4+/Tahoe MediaRemote analysis, Wear OS HID research, MIT license, monorepo structure, Protocol v1 JSON Schemas, ADRs.
- **Acceptance:** Schemas validate cleanly; architecture and trade-offs documented.

## Phase 1 — macOS Companion & Command Server (MVP WRITTEN — Needs macOS compile test)
- **Scope:** SwiftPM package (`MacMediaCore` + `MacMediaApp`), menu-bar app, `NWListener` WebSocket (`:8787`), embedded HTTP Web Remote (`:8788`), Bonjour (`_macmedia._tcp`), 6-digit pairing + SHA-256 token store, permissions UI, diagnostics, `XCTest` unit tests.
- **Acceptance:** `swift test` passes; `MacMedia.app` launches in menu bar; QR code pairs Android/Web Remote; unauthenticated commands rejected.

## Phase 2 — Android Connection & Pairing (MVP WRITTEN — Needs JDK/SDK compile test)
- **Scope:** `:shared-protocol` + `:app` Gradle setup, `NsdManager` discovery, QR scan (`zxing-android-embedded`) + manual IP/Tailscale connect, `OkHttp` WS client with backoff reconnect & heartbeat, DataStore persistence.
- **Acceptance:** Pixel 6 discovers Mac, pairs via QR or 6-digit code, auto-reconnects after Wi-Fi blip, revoking device on Mac forces re-pair.

## Phase 3 — Presentation MVP (MVP WRITTEN)
- **Scope:** Capability-based `PresentationAdapter`, frontmost app detection (Keynote, PowerPoint, Chrome Google Slides/Canva/Gamma, Preview/PDF, LibreOffice Impress), CGEvent keyboard injection, volume-button navigation option on Android, presentation timer + haptics.
- **Acceptance:** Next/prev/start/end/black/white work reliably on Keynote, PowerPoint, Google Slides, and Preview PDF.

## Phase 4 — Media MVP (MVP WRITTEN)
- **Scope:** Multi-layer `MediaAggregator` combining `media-control` (`stream --micros`), direct Google Chrome YouTube/YouTube Music AppleScript/JS adapter (multi-tab selection & seeking), Spotify/Apple Music native AppleScript fallback, and synthetic media keys.
- **Acceptance:** Controlling a YouTube tab in Chrome works reliably with title/artist/state/position sync and seek ±10s.

## Phase 5 — Android Media3 MediaSession (MVP WRITTEN)
- **Scope:** `RemoteMediaPlayer : SimpleBasePlayer` + `MacMediaSessionService` (`foregroundServiceType="mediaPlayback"`), artwork bitmap decoding, notification + lock-screen controls, automatic Wear OS Mode A native media controls.
- **Acceptance:** Pixel 6 lock-screen card mirrors YouTube track info and play/pause/skip/seek work while screen is locked and from Watch 3 native media tile.

## Phase 6 — Advanced Presentation Integrations (Post-MVP)
- Keynote AppleScript slide count/current slide/notes; PowerPoint AppleScript slide index; Chrome Google Slides presenter-view inspection / optional companion helper; slide thumbnails; countdown warning haptics.

## Phase 7 — Wear OS Dedicated App (MVP WRITTEN — Needs JDK/SDK compile test)
- **Scope:** `:wear` Compose for Wear OS app (Media page + Presentation page + live timer + haptic feedback) relayed through Pixel 6 via `MessageClient`/`DataClient`.
- **Acceptance:** OnePlus Watch 3 controls playback and slides from the wrist via Pixel 6 relay with <300 ms perceived latency.

## Phase 8 — Direct Bluetooth HID Research (RESEARCH COMPLETE — Deferred)
- **Outcome:** See [ADR-0005](docs/decisions/0005-wear-os-and-bluetooth-hid-research.md). `BluetoothHidDevice` on Wear OS OEM builds (including OnePlus Watch 3) is frequently disabled/restricted; phone-relayed Mode A + Mode B is the reliable primary path. Future experimental probe can test `getProfileProxy(HID_DEVICE)` directly on the user's Watch 3.

## Phase 9 — Computer Remote (Placeholder scaffolded)
- **Scope:** Separate `input.*` / `system.*` namespace & Accessibility permission gate for trackpad, scroll, keyboard/text input, brightness, custom macro deck.

## Phase 10 — Packaging, WSS/TLS, Testing & Release
- GitHub Actions release binaries (`.dmg` / notarized or ad-hoc signed `.app`, signed APKs), optional self-signed TLS/WSS pinning during QR pairing, real-device compatibility matrix testing across macOS/Pixel 6/Watch 3.
