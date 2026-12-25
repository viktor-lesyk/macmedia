# Quick Install Guide (MacBook + Pixel 6 + OnePlus Watch 3)

> Updated for **`v0.1.1`**: use the prebuilt GitHub Releases below (no Xcode or Android Studio needed).

## Step 1 — MacBook

1. Download `macmedia-macos.zip` from https://github.com/viktor-lesyk/macmedia/releases/latest, unzip it, and move `MacMedia.app` to `/Applications/`.
2. Run in Terminal:
   ```bash
   brew install media-control
   xattr -dr com.apple.quarantine /Applications/MacMedia.app
   open /Applications/MacMedia.app
   ```
3. Click the **MacMedia** icon in the menu bar → allow incoming network connections if prompted.
4. *(Recommended)* Chrome menu: **View → Developer → Allow JavaScript from Apple Events** (enables reliable YouTube Next/Prev & multi-tab targeting).
5. *(For slides)* **System Settings → Privacy & Security → Accessibility** → enable **MacMedia**. *(If updating from an older ad-hoc build and arrow keys stop working, remove `−` and re-add `+` MacMedia there.)*

## Step 2 — Pixel 6

- **Instant (no APK):** Menu bar → **Web Remote (Instant)** → scan with Camera.
- **Native app + Watch 3 Mode A:** Download & install `macmedia-android.apk` from https://github.com/viktor-lesyk/macmedia/releases/latest → grant **Notifications** → scan the **Android App** QR code.

## Step 3 — OnePlus Watch 3

- **Mode A (built-in Media Controls + volume + Next/Prev):** Works automatically once the Pixel 6 app mirrors playback.
- **Mode B (dedicated wrist app with Slides + Timer + Haptics):** Enable Wireless Debugging on the watch and sideload `macmedia-wear.apk`:
  ```bash
  adb connect <watch-ip>:<port>
  ./scripts/install-android-adb.sh macmedia-android.apk macmedia-wear.apk
  ```

## Updating later

- **Mac:** Menu bar → **Check updates** → **Update vX.Y.Z**.
- **Pixel 6:** **Settings → Updates → Check for Updates → Install vX.Y.Z** *(keeps your pairing intact)*.

See [AUTO_UPDATE.md](AUTO_UPDATE.md) for how releases & signing keys work.

## Troubleshooting

- **Google Slides doesn't advance:** Verify Accessibility trust is active (remove `−` and re-add `+` MacMedia after an ad-hoc update) and make sure the Google Slides tab/slideshow window has keyboard focus.
- **Web Remote QR doesn't load:** Ensure phone and Mac share the same Wi-Fi (not isolated guest Wi-Fi) or switch the menu-bar IP selector to Tailscale (`100.x.y.z`).
- **YouTube not detected:** Verify `media-control get` returns JSON in Terminal. If missing, run `brew install media-control` and restart MacMedia.
