# MacMedia — Product Specification

> This file preserves the original product requirements and documents the pragmatic MVP refinements adopted for fast, reliable real-world control of YouTube in Chrome on macOS + Pixel 6 + OnePlus Watch 3.

## License Decision

Selected license: **MIT License** (see [LICENSE](../LICENSE) and [ADR-0001](docs/decisions/0001-license-and-monorepo.md)).

## MVP Refinements Over the Initial Draft

1. **Zero-dependency macOS network stack (`Network.framework`):**  
   Uses Apple's built-in `NWListener` + `NWProtocolWebSocket` (`:8787`) and native Bonjour (`_macmedia._tcp`), plus `CoreImage` (`CIQRCodeGenerator`) and `CryptoKit`. Zero third-party Swift packages means faster, offline-safe builds on any Mac with only Command Line Tools.
2. **Embedded Zero-Install Web Remote PWA (`:8788`):**  
   Served directly by `MacMedia.app` (and `scripts/mock_mac_server.py`), sharing the exact same one-time pairing code -> revocable bearer token flow and WebSocket protocol. Gives instant Pixel 6 control even before installing the Android APK.
3. **Three-tier YouTube-in-Chrome media adapter (macOS 15.4+ & Tahoe safe):**
   - **Tier 1:** `media-control` CLI (`brew install media-control`, event-driven `stream --micros`) — wraps macOS Now Playing safely via `/usr/bin/perl` adapter without disabling SIP.
   - **Tier 2:** Direct Google Chrome AppleScript/JS adapter targeting `youtube.com` / `music.youtube.com` tabs — supports multi-tab selection, accurate seeking, and control even when another app holds system Now Playing.
   - **Tier 3:** Synthetic media/keyboard events (`CGEvent`) as universal fallback.
4. **Prior art incorporated (`tejasnafde/macremote`, `ungive/media-control`, CmdPalm, Soduto):**
   - Borrowed `macremote`'s clarity around local/Tailscale dual operation and CI-gated APK releases, while upgrading from HTTP polling + Hammerspoon dependency to native Swift menu bar + WebSocket events + Media3 `MediaSession` + Wear OS support.
   - Reused `ungive/media-control` (BSD-3-Clause CLI via Homebrew) instead of bundling fragile private `MediaRemote.framework` bindings directly.

## Core Requirements Summary

- **macOS companion:** Native menu-bar app, no window required, WebSocket server, Bonjour discovery, QR pairing, permissions status, connected devices management, diagnostics, launch at login.
- **Android app:** Jetpack Compose UI (Home, Media, Present, Remote, Settings), NSD discovery, QR pairing, auto-reconnect, token persistence, Media3 `MediaSessionService`, Wear OS Data Layer relay.
- **Wear OS app:** Mode A via Android `MediaSession` (no watch app required for media control!) + Mode B dedicated Compose for Wear OS app (Media + Presentation + timer + haptics).
- **Presentation MVP:** Capability-based adapter architecture; Google Slides, PowerPoint, Keynote, PDF viewers, Canva, Gamma, LibreOffice Impress via keyboard injection + app detection.
- **Media MVP:** Chrome YouTube/YouTube Music, Spotify, Apple Music, VLC/Now Playing via `media-control`.
- **Security:** One-time 6-digit pairing code (TTL 5 min) exchanged for 256-bit CSPRNG bearer token, SHA-256 hashed at rest on macOS, revocable per device, no unauthenticated commands, no cloud, no telemetry.
- **Non-goals:** Cloud accounts, mandatory servers, remote desktop/video streaming, subscriptions, analytics, per-site browser extensions.
