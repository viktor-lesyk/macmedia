# MacMedia Protocol v1

Transport:
- **Recommended (Android app):** **TLS WebSocket** (`wss://<host>:8789`, UTF-8 JSON text frames) using a self-signed certificate persisted on the Mac and **pinned by exact SHA-256 DER fingerprint** carried in the pairing QR URI (no CA or cloud required).
- **Legacy / Browser Remote (home Wi-Fi only):** Plain **WebSocket** (`ws://<host>:8787`) and HTTP Web Remote (`http://<host>:8788`), gated by the macOS menu-bar toggle **"Allow Browser Remote (Home Wi-Fi only)"**. Turning that toggle off stops `:8787` and `:8788` and drops unencrypted clients while keeping `wss://:8789` active.

Discovery: **Bonjour / mDNS** service type `_macmedia._tcp` (TXT records: `v=1`, `name=<MacName>`, `tls=1`, `wssPort=8789`, `fp=<64-hex-sha256>`; when Browser Remote is enabled, also `wsPort=8787`, `httpPort=8788`).  
Schemas: [`protocol/schemas/`](../protocol/schemas/).

## Envelope

Every frame is a JSON object matching `envelope.schema.json`:

```json
{
  "v": 1,
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "kind": "command",
  "type": "media.command",
  "ts": 1735078800000,
  "payload": { "action": "PLAY_PAUSE" }
}
```

- `kind`: `"command"` | `"response"` | `"event"` | `"heartbeat"` | `"error"`
- Responses mirror `replyTo: <request.id>` and include `status: "ok" | "error"`.
- Errors include `error: { code, message, retryable, hint }`.

## Connection & Auth Lifecycle

1. Client connects to `wss://<host>:8789` (pinning the leaf certificate's SHA-256 DER fingerprint from the pairing QR) or legacy `ws://<host>:8787` when paired without TLS.
2. Client sends `auth.hello`:
   ```json
   { "protocolVersions": [1], "clientName": "Pixel 6", "clientType": "android", "appVersion": "0.1.0" }
   ```
   Server replies with negotiated `protocolVersion: 1`, `serverName`, `authRequired: true`.
3. Client either:
   - **Pairs (first time):** `auth.pair` with `{ code: "123456", deviceName: "Pixel 6", deviceType: "android" }`.  
     Server replies with `{ deviceId, token, serverName, serverVersion, protocolVersion }`.
   - **Authenticates (returning):** `auth.authenticate` with `{ token: "<bearer>" }`.
4. Upon auth success, server pushes:
   - `capabilities.snapshot` (event)
   - `media.state` (event)
   - `presentation.state` (event)
5. Client sends `system.ping` heartbeats every ~20s; server replies `system.pong`.

## Command Namespaces

- **Media (`media.command`):** `PLAY`, `PAUSE`, `PLAY_PAUSE`, `STOP`, `NEXT_TRACK`, `PREVIOUS_TRACK`, `SEEK_FORWARD`, `SEEK_BACKWARD`, `SEEK_TO`, `SET_VOLUME`, `VOLUME_UP`, `VOLUME_DOWN`, `TOGGLE_MUTE`, `SELECT_SOURCE`, `REFRESH`.
- **Presentation (`presentation.command`):** `NEXT_SLIDE`, `PREV_SLIDE`, `START`, `END`, `BLACK_SCREEN`, `WHITE_SCREEN`, `PAUSE_RESUME`, `FIRST_SLIDE`, `LAST_SLIDE`, `GOTO_SLIDE`, `CUSTOM_SHORTCUT`.
- **System (`system.command`):** `SET_VOLUME`, `VOLUME_UP`, `VOLUME_DOWN`, `TOGGLE_MUTE`, `LOCK_SCREEN`, `SLEEP_DISPLAY`, `PRESS_KEY`.
- **Discovery (`capabilities.get`):** Returns current adapters, capabilities, and macOS permission state.

## Pairing QR URI Format

- **Native Android App (TLS-pinned default):**  
  `macmedia://pair?host=192.168.1.42&port=8789&httpPort=8788&code=482913&name=My%20MacBook&v=1&tls=1&fp=<64-lowercase-hex-sha256>`
  *(Legacy clients without `tls=1` / `fp` continue to use `ws://<host>:8787`; parsers must fail closed if `tls=1` is present without a valid 64-hex `fp`.)*
- **Instant Mobile Web Remote (home Wi-Fi only):**  
  `http://192.168.1.42:8788/?code=482913&wsPort=8787`
