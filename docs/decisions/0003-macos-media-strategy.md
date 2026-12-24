# ADR-0003: macOS Media Control Strategy (macOS 15.4+ & Tahoe)

- **Status:** Accepted
- **Date:** 2026-12-24

## Context

Since macOS 15.4 (Sequoia) and continuing into macOS Tahoe, `mediaremoted` enforces private entitlement checks that block direct third-party access to `MediaRemote.framework`. Relying on legacy `nowplaying-cli` builds or undocumented private APIs directly inside Swift breaks or requires disabling SIP.

## Decision

Implement a **three-tier capability-based `MediaAggregator`**:

1. **Tier 1 — `media-control` CLI (`brew install media-control`):** Wraps `ungive/mediaremote-adapter` (invoking entitled system `/usr/bin/perl`) and exposes event-driven `media-control stream --micros` NDJSON plus `play`, `pause`, `toggle-play-pause`, `next-track`, `previous-track`, `seek`. Works out of the box for Chrome YouTube, YouTube Music, Spotify, Apple Music, VLC, and Safari with no SIP changes or browser extensions.
2. **Tier 2 — Direct Google Chrome YouTube/YT Music AppleScript+JS adapter:** Finds all `youtube.com` and `music.youtube.com` tabs across Chrome windows, reports title/artist/state/position/duration, targets a specific tab even when another app owns Now Playing, and seeks accurately (requires optional Chrome setting *View → Developer → Allow JavaScript from Apple Events*).
3. **Tier 3 — Native AppleScript (`Spotify` & `Music`) + synthetic media keys (`CGEvent`)** fallback.

## Consequences

- Controlling YouTube in Chrome works reliably tomorrow morning even on the latest macOS.
- Clean degradation: if `media-control` isn't installed yet, AppleScript + media keys still function, and the menu bar clearly displays which adapters are active.
