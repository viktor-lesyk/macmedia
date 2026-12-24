# ADR-0002: Transport, Discovery, and Pairing Security

- **Status:** Accepted
- **Date:** 2026-12-24

## Context

We need reliable, low-latency, local-first communication between macOS and Android (plus optional Tailscale) with zero external servers and minimal macOS dependencies.

## Decision

- **Primary transport:** Versioned JSON over WebSocket (`ws://<host>:8787`) implemented on macOS using Apple's built-in `Network.framework` (`NWListener` + `NWProtocolWebSocket`) and on Android using `OkHttp` WebSocket.
- **Discovery:** Bonjour/mDNS `_macmedia._tcp` via `NWListener.Service` (macOS) and `NsdManager` (Android).
- **Backup zero-install client:** Embedded HTTP server on `:8788` serving a single-file Mobile Web Remote PWA that speaks the exact same WebSocket protocol.
- **Pairing:** One-time 6-digit CSPRNG code (5 min TTL, 5-attempt lockout) exchanged for a 256-bit revocable bearer token stored SHA-256 hashed on macOS.
- **Encryption:** LAN MVP uses `ws://`; remote/untrusted networks use Tailscale (WireGuard E2E encrypted). Optional pinned self-signed TLS/WSS is planned for Phase 10.

## Consequences

- Zero third-party Swift packages needed.
- Instant Pixel 6 browser remote works tomorrow morning even before compiling an APK.
- Clear upgrade path to WSS without breaking the JSON envelope.
