# MacMedia Architecture

```text
┌────────────────────────────────────────────────────────────────────────┐
│                           macOS Companion                              │
│  SwiftUI Menu Bar (LSUIElement) · zero external Swift dependencies     │
│                                                                        │
│  ┌─────────────────────┐  ┌─────────────────────┐  ┌────────────────┐  │
│  │ NWListener WS :8787 │  │ NWListener HTTP:8788│  │ Bonjour mDNS   │  │
│  │ NWProtocolWebSocket │  │ Embedded Web Remote │  │ _macmedia._tcp │  │
│  └──────────┬──────────┘  └─────────────────────┘  └────────────────┘  │
│             ▼                                                          │
│  ┌──────────────────────────────────────────────────────────────────┐  │
│  │ CommandRouter + DeviceStore (6-digit pair code → SHA-256 token)  │  │
│  └───┬────────────────────────┬─────────────────────────┬───────────┘  │
│      ▼                        ▼                         ▼              │
│  ┌────────────────┐  ┌────────────────────┐  ┌──────────────────────┐  │
│  │ MediaAggregator│  │ PresentationAdapter│  │ SystemAdapter        │  │
│  │ • media-control│  │ • Frontmost detect │  │ • CoreAudio / osascr │  │
│  │ • Chrome YT JS │  │ • Keynote / PPT    │  │ • Volume / Mute      │  │
│  │ • Spotify/Music│  │ • CGEvent fallback │  │ • Lock / Sleep       │  │
│  └────────────────┘  └────────────────────┘  └──────────────────────┘  │
└───────────────▲────────────────────────────────▲───────────────────────┘
                │ JSON v1 over WebSocket         │ LAN / Tailscale
     ┌──────────┴────────────┐        ┌──────────┴─────────────┐
     │ Android App (Pixel 6) │        │ Pixel 6 Chrome (Backup)│
     │ Kotlin + Compose      │        │ Zero-install Web Remote│
     │ • NsdManager          │        └────────────────────────┘
     │ • OkHttp WebSocket    │
     │ • Media3 SimpleBase   │
     │   Player + Service    ├──► System Media Notification & Lock Screen
     │ • PhoneWearBridgeSvc  ├──► Mode A: OnePlus Watch 3 Native Media
     └──────────┬────────────┘
                │ Wearable Data Layer (MessageClient / DataClient)
     ┌──────────▼────────────┐
     │ Wear OS (Watch 3)     │
     │ Mode B: Dedicated App │
     │ Media + Slides + Timer│
     └───────────────────────┘
```

## Module Boundaries

1. **Protocol (`protocol/schemas/`):** Single contract across Swift, Kotlin (`:shared-protocol`), Python mock/tests, and Web Remote JS.
2. **`MacMediaCore` (macOS library):** Pure Foundation/CryptoKit/CoreGraphics logic separated from SwiftUI/AppKit so pairing, auth, routing, and JSON parsing are unit-testable with `swift test`.
3. **`MacMediaApp` (macOS executable):** Menu-bar shell, `Network.framework` servers, Bonjour advertiser, `CIQRCodeGenerator`, `PermissionsManager`, `SMAppService` login item.
4. **`:shared-protocol` (Android JVM library):** Pure Kotlin `@Serializable` models, pairing URI parser/builder, and Wear Data Layer path constants.
5. **`:app` (Android phone app):** OkHttp WS client, NSD discovery, DataStore persistence, Media3 `MediaSessionService` backed by `RemoteMediaPlayer : SimpleBasePlayer`, Wear OS bridge service, and Material 3 Jetpack Compose UI.
6. **`:wear` (Wear OS app):** Minimal round-screen Compose for Wear OS app communicating exclusively through the Pixel 6 via `MessageClient`/`DataClient`.

## Security & Privacy Boundaries

- No listening on public internet; intended for trusted LAN Wi-Fi or Tailscale private mesh (`100.64.0.0/10`).
- Every connection must complete `auth.hello` (version negotiation) followed by `auth.pair` (one-time 6-digit code) or `auth.authenticate` (revocable token) before any `media.*`, `presentation.*`, or `system.*` command is executed.
- Tokens are stored only as SHA-256 hashes on macOS (`~/.config/macmedia/devices.json` with `0600` permissions).
- Transport encryption: plaintext `ws://` is allowed strictly on LAN/Tailscale MVP networks (Tailscale provides WireGuard end-to-end encryption natively!). Optional TLS/WSS is scheduled in Phase 10 / ADR-0002.

## Event Flow

- `media-control stream --micros` emits newline-delimited JSON whenever playback state, track metadata, artwork, or timeline updates.
- `MediaAggregator` coalesces rapid updates (throttled to ~250 ms for timeline ticks, immediate for play/pause/track changes) and broadcasts `media.state` events to all authenticated WebSocket clients.
- On Android, `RemoteRepository` updates `StateFlow` (UI), `RemoteMediaPlayer` (Media3 `MediaSession` -> lock screen & Watch 3 native media), and pushes compact JSON over `MessageClient` to the Wear OS app if connected.
