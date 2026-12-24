# MacMedia Protocol v1

Transport: **WebSocket** (`ws://<host>:8787`, UTF-8 JSON text frames).  
Discovery: **Bonjour / mDNS** service type `_macmedia._tcp` (TXT records: `v=1`, `name=<MacName>`, `httpPort=8788`).  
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

1. Client connects to `ws://<host>:8787`.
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

- **Native Android App:**  
  `macmedia://pair?host=192.168.1.42&port=8787&httpPort=8788&code=482913&name=My%20MacBook&v=1`
- **Instant Mobile Web Remote:**  
  `http://192.168.1.42:8788/?code=482913&wsPort=8787`
