# ADR-0005: Wear OS Architecture & Direct Bluetooth HID Feasibility

- **Status:** Accepted (HID deferred after feasibility research)
- **Date:** 2026-12-24

## Context

The spec asks for:
- Mode A: Native Wear OS media controls via Android `MediaSession`.
- Mode B: Dedicated MacMedia Wear OS app relayed via the Android phone.
- Investigation: Direct Bluetooth HID peripheral mode (`BluetoothHidDevice`) from OnePlus Watch 3 to MacBook without the phone.

## Findings (Verified against Android docs & Wear OS OEM reports)

1. **Android API exists (`BluetoothHidDevice`, API 28+):** Technically part of AOSP and present in Wear OS SDK headers.
2. **OEM stack restriction on Wear OS 5 / OnePlus Watch 3 (Snapdragon W5):** OnePlus does not officially support or document `BluetoothHidDevice` peripheral mode on Watch 3. On most mainstream Wear OS watches, `BluetoothAdapter.getProfileProxy(context, listener, BluetoothProfile.HID_DEVICE)` returns `false`/`null` or fails registration because the OEM Bluetooth stack disables the peripheral HID role to preserve companion-link stability and battery.
3. **Reliability vs complexity:** Even where HID works on select watches, it requires Bluetooth pairing directly to the Mac (competing with the watch-phone link), gives **zero** metadata feedback (no track title, artwork, position, or slide timer), and requires complex `BLUETOOTH_CONNECT` / `BLUETOOTH_ADVERTISE` permission flows.

## Decision

- **Ship Mode A (Media3 `MediaSession`) + Mode B (dedicated `:wear` app via `MessageClient`/`DataClient` relay through Pixel 6)** as the supported architecture.
- **Do NOT promise or ship direct Bluetooth HID in MVP.** Keep it documented as an optional Phase 8 hardware probe (a 20-line check calling `getProfileProxy(..., HID_DEVICE)` directly on the physical Watch 3) before investing in HID report descriptors.

## Consequences

- Reliable two-way state (track title, play/pause state, slide timer, haptics) on OnePlus Watch 3.
- Zero wasted effort fighting disabled OEM Bluetooth profiles.
