# ADR-0004: Android MediaSession Strategy (Media3 `SimpleBasePlayer`)

- **Status:** Accepted
- **Date:** 2026-12-24

## Context

The Pixel 6 should display Mac playback in the system media notification, lock screen, and **OnePlus Watch 3 native media controls (Mode A)** without streaming actual audio to the phone.

## Decision

- Implement `RemoteMediaPlayer : androidx.media3.common.SimpleBasePlayer` inside a `MediaSessionService` (`android:foregroundServiceType="mediaPlayback"`, `android:exported="true"`).
- Mirror remote track title, artist, album, artwork bitmap (decoded safely with size cap), playback state, duration, and position from `RemoteRepository`.
- Translate `handleSetPlayWhenReady`, `handleSeek`, `handleSetMediaItems` / media commands into outgoing WebSocket `media.command` messages to the MacBook.
- Keep `allowBackup="false"` and declare `POST_NOTIFICATIONS` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK` properly for Android 14–16.

## Consequences

- No dummy silent MP3 loop needed!
- Native lock-screen, Bluetooth headset, and Wear OS Mode A controls work through standard Android Media3 plumbing.
- Note: On some OEM Android/Wear builds, verify during tomorrow's smoke test whether `STATE_READY` + `playWhenReady=true` surfaces consistently on the watch media tile.
