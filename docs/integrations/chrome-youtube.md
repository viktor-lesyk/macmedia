# Chrome & YouTube / YouTube Music Integration Guide

MacMedia supports Chrome media playback without forcing a custom browser extension:

| Layer | Requirement | What Works | Trade-off |
|---|---|---|---|
| **Tier 1: `media-control`** | `brew install media-control` | YouTube, YouTube Music, Spotify web, Netflix, Twitch, etc. Event-driven metadata, artwork, play/pause, next/prev, seek | Targets whichever app/tab owns macOS Now Playing |
| **Tier 2: Chrome AppleScript + JS** | Chrome menu: *View → Developer → Allow JavaScript from Apple Events* | Finds **every** open `youtube.com` / `music.youtube.com` tab; pick a specific tab even when Spotify is active; exact position/duration/seek/volume | Optional Chrome setting grants Automation apps JS execution in Chrome |
| **Tier 3: Media Keys** | macOS Accessibility permission | Play/Pause, Next, Previous fallback | Blind (no metadata, targets active system session) |

## Recommended setup for tomorrow morning

1. Install `media-control` (`./scripts/install-mac.sh` does this automatically).
2. Play a YouTube video in Chrome. It appears in macOS Control Center → **Now Playing**.
3. MacMedia immediately streams track title, channel/artist, thumbnail artwork, duration, and playback position to your Pixel 6 and Watch 3.
4. Only turn on Chrome's **Allow JavaScript from Apple Events** if you also want to control a specific YouTube tab while another media app is active.

## Limitations documented honestly

- Chrome reports `duration` and `artwork` differently for live streams vs standard VODs (live streams omit or report 0 duration).
- YouTube Shorts and embedded iframes sometimes expose limited `next-track`/`previous-track` actions via MediaSession.
- No YouTube OAuth or Google API keys are required.
