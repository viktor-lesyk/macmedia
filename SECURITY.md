# Security Policy & Threat Model

MacMedia is designed for **local, private-network control** (home Wi-Fi or private Tailscale mesh).

## Protections Implemented in MVP

1. **No public exposure / no cloud:** No accounts, no external relays, no analytics, no telemetry.
2. **Pairing & Authentication:**
   - One-time 6-digit pairing code generated via CSPRNG (`SecRandomCopyBytes` / `secrets.randbelow`), expires after **5 minutes**, and is invalidated after successful pairing (or regenerated from the menu bar).
   - Brute-force protection: repeated invalid pairing attempts trigger temporary rate limiting (5 failed attempts -> 60s lockout).
   - Successful pairing issues a 256-bit CSPRNG bearer token.
   - macOS persists only the **SHA-256 hash** of each device token in `~/.config/macmedia/devices.json` with `0600` file permissions.
   - Every paired device can be revoked individually from the Mac menu bar, immediately disconnecting its active WebSocket session.
3. **Fail-closed authorization:** No `media.*`, `presentation.*`, or `system.*` command executes before `auth.pair` or `auth.authenticate` succeeds.
4. **Least-privilege macOS permissions:**
   - Accessibility is requested only for CGEvent keyboard/media injection.
   - Chrome "Allow JavaScript from Apple Events" is strictly optional (only needed for Tier-2 multi-tab YouTube targeting and precise seeking).
   - No SIP disabling, no kernel extensions, no hidden background agents.
5. **Android backup disabled (`allowBackup="false"`):** Paired bearer tokens are not auto-backed up to cloud storage.

## Known MVP Trade-offs

- **Cleartext `ws://` & `http://` on LAN:** On trusted home Wi-Fi, MVP traffic is unencrypted WebSocket/HTTP. On untrusted Wi-Fi (coffee shops, hotels, conferences), **use Tailscale** (which wraps traffic in WireGuard encryption) or wait for Phase 10 pinned self-signed TLS/WSS.
- **No `network_security_config` restriction:** Android permits cleartext LAN/Tailscale traffic strictly because local Mac servers do not have CA-signed certificates in MVP.
- **Chrome Apple Events JS:** Enabling *View → Developer → Allow JavaScript from Apple Events* allows any macOS app with Automation permission for Chrome to execute JS in tabs. Only enable it if you want Tier-2 multi-tab YouTube targeting; Tier-1 (`media-control`) does **not** require it.

## Reporting Vulnerabilities

Open a private security advisory or issue in the repository maintainer's fork. Do not commit `devices.json`, bearer tokens, or local pairing QR screenshots.
