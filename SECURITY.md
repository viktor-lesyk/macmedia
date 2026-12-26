# Security Policy & Threat Model

MacMedia is designed for **local, private-network control** (home Wi-Fi or private Tailscale mesh).

## Protections Implemented

1. **No public exposure / no cloud:** No accounts, no external relays, no analytics, no telemetry.
2. **QR-pinned self-signed TLS/WSS (`:8789`):**
   - On first run, macOS generates a self-signed RSA-2048 certificate and PKCS#12 identity via `/usr/bin/openssl` and stores `tls-identity.p12`, `tls-cert.pem`, and a random `tls-password` under `~/.config/macmedia/` with `0600` permissions (the temporary `tls-key.pem` is removed immediately after export).
   - Android pairing QR URIs include `tls=1&fp=<sha256-hex>` (DER leaf certificate SHA-256 fingerprint).
   - The Android client fails closed if `tls=1` lacks a valid 64-character hex fingerprint, uses a single-leaf pinning `X509TrustManager` + `HostnameVerifier` with constant-time `MessageDigest.isEqual` comparison, and refuses to blindly downgrade to cleartext `ws://`.
   - On untrusted hotel, coffee-shop, or conference Wi-Fi, turn off **"Allow Browser Remote (Home Wi-Fi only)"** in the Mac menu bar to shut down `:8787` (`ws://`) and `:8788` (`http://`) while keeping encrypted `wss://:8789` active.
3. **Pairing & Authentication:**
   - One-time 6-digit pairing code generated via CSPRNG (`SecRandomCopyBytes` / `secrets.randbelow`), expires after **5 minutes**, and is invalidated after successful pairing (or regenerated from the menu bar).
   - Brute-force protection: repeated invalid pairing attempts trigger temporary rate limiting (5 failed attempts -> 60s lockout).
   - Successful pairing issues a 256-bit CSPRNG bearer token.
   - macOS persists only the **SHA-256 hash** of each device token in `~/.config/macmedia/devices.json` with `0600` file permissions.
   - Every paired device can be revoked individually from the Mac menu bar, immediately disconnecting its active WebSocket session.
4. **Fail-closed authorization:** No `media.*`, `presentation.*`, or `system.*` command executes before `auth.pair` or `auth.authenticate` succeeds.
5. **Least-privilege macOS permissions:**
   - Accessibility is requested only for CGEvent keyboard/media injection.
   - Screen Recording is optional (slide preview only); macOS Sequoia+ asks to re-allow it roughly once a month.
   - Chrome "Allow JavaScript from Apple Events" is strictly optional (only needed for Tier-2 multi-tab YouTube targeting and Google Slides Presenter View notes).
   - No SIP disabling, no kernel extensions, no hidden background agents.
6. **Android backup disabled (`allowBackup="false"`):** Paired bearer tokens and TLS pins are not auto-backed up to cloud storage.

## Known Trade-offs

- **Optional cleartext Web Remote (`http://:8788` & legacy `ws://:8787`):** Enabled by default solely for instant zero-install browser pairing on trusted home Wi-Fi and backwards compatibility with older paired clients. Disable **"Allow Browser Remote (Home Wi-Fi only)"** in the Mac menu bar on public/conference Wi-Fi (or use Tailscale, which wraps all traffic in WireGuard encryption).
- **Global `usesCleartextTraffic="true"` on Android:** Retained while legacy `ws://` home-Wi-Fi pairing remains supported; future Play Store builds will narrow this with `network_security_config.xml` (see `DEVELOPMENT_PLAN.md`).
- **Chrome Apple Events JS:** Enabling *View → Developer → Allow JavaScript from Apple Events* allows any macOS app with Automation permission for Chrome to execute JS in tabs. Only enable it if you want Tier-2 multi-tab YouTube targeting or Google Slides Presenter View notes; Tier-1 (`media-control`) does **not** require it.

## Reporting Vulnerabilities

Open a private security advisory or issue in the repository maintainer's fork. Do not commit `devices.json`, `tls-identity.p12`, `tls-password`, bearer tokens, or local pairing QR screenshots.
