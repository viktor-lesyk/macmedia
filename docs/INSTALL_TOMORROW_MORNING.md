# Tomorrow Morning Install Checklist

Everything you need to control **YouTube in Chrome on your MacBook** from your **Pixel 6** (and optionally **OnePlus Watch 3**).

---

## Step 1 — MacBook (2–5 minutes)

Open Terminal on your MacBook, navigate to the `macmedia` folder, and run:

```bash
chmod +x scripts/*.sh
./scripts/install-mac.sh
```

What it does automatically:
1. Checks for Xcode Command Line Tools (`swift`). If missing, triggers `xcode-select --install`.
2. Checks for Homebrew & installs `media-control` (`brew install media-control`) — this is the **secret sauce** that makes Chrome YouTube playback + track title + artwork + play/pause/skip/seek work reliably on modern macOS (15.4+ Sequoia and Tahoe) **without** disabling SIP or installing a Chrome extension.
3. Compiles the native Swift menu-bar app (`MacMedia.app`) in release mode (zero external Swift dependencies, fast build).
4. Installs it to `/Applications/MacMedia.app`, ad-hoc signs it, and launches it.

When it starts:
- Look for the **remote/play icon** in your macOS menu bar (top-right).
- If macOS asks **"Allow incoming network connections"**, click **Allow**.
- **Optional (for multi-tab YouTube targeting & exact scrubbing even if Spotify is open):**  
  In Google Chrome menu bar: **View → Developer → Allow JavaScript from Apple Events**.  
  (Skip this if you only care about the active Now Playing tab — `media-control` already handles that!)
- **Optional (for presentations & media-key fallback):**  
  Open **System Settings → Privacy & Security → Accessibility** and toggle **MacMedia** ON.

---

## Step 2 — Pixel 6 Instant Control (10 seconds, NO APK needed!)

1. Make sure your Pixel 6 is on the **same Wi-Fi** (or **Tailscale**) as your MacBook.
2. Open a YouTube video in Chrome on your MacBook and press play once.
3. Click the **MacMedia** menu-bar icon → select **Web Remote QR**.
4. Scan the QR code with your **Pixel 6 Camera** → tap the link.
5. Done! You get big thumb-friendly Play/Pause, ±10s Seek, Previous/Next, Volume slider, source switcher, and Presentation buttons right in Chrome.
   - Tip: tap Chrome menu **⋮ → Add to Home screen** to pin it like a native app.

---

## Step 3 — Pixel 6 Native Android App + Watch 3 Native Media (Mode A)

To get **lock-screen media controls**, **media notifications**, AND **automatic OnePlus Watch 3 native media controls**:

### Build the APK (pick whichever is easier)
- **Option A — Android Studio:** Open `android/` in Android Studio → wait for Gradle sync → plug in Pixel 6 (USB debugging ON) → Run `:app`.
- **Option B — GitHub Actions:** Push this repo to a private/public GitHub repo → open the **Actions** tab → run **Build Android & Wear APKs** → download the `macmedia-apks` artifact.
- **Option C — CLI sideload (once APKs are downloaded):**
  ```bash
  ./scripts/install-android-adb.sh path/to/app-debug.apk
  ```

### Pair & test
1. Open **MacMedia** on your Pixel 6.
2. Allow **Notifications** (required for the Media3 lock-screen media card) and **Camera** (for QR scan).
3. Tap **Scan QR** (or pick your Mac from the auto-discovered list and type the 6-digit code shown in the Mac menu bar).
4. Start a YouTube video in Chrome on your MacBook.
5. Lock your Pixel 6 → you should see the YouTube title/channel/artwork & Play/Pause/Seek controls!
6. Raise your **OnePlus Watch 3** → open the watch's built-in **Media Controls** app/tile → you can pause, resume, skip, and adjust volume on your Mac from your wrist! *(No watch app required for Mode A!)*

---

## Step 4 — OnePlus Watch 3 Dedicated App (Mode B — Optional)

Gives you a dedicated wrist app with **both** Media controls and **Presentation remote (Next/Prev/Black screen + live timer + haptic feedback)**!

1. On OnePlus Watch 3: **Settings → System → About** → tap Build number 7 times → enable **ADB debugging** and **Wireless debugging**.
2. On your computer:
   ```bash
   adb connect <watch-ip>:<port>
   ./scripts/install-android-adb.sh path/to/app-debug.apk path/to/wear-debug.apk
   ```
3. Open **MacMedia** on the watch → swipe between **Media** and **Present** pages.

---

## Troubleshooting

- **Web Remote QR doesn't load on Pixel 6:** Check you're on the same Wi-Fi (not Guest Wi-Fi with AP isolation), or enter your Mac's Tailscale IP (`100.x.y.z`) in the MacMedia menu-bar IP selector.
- **macOS firewall blocks connection:** System Settings → Network → Firewall → Options → allow `MacMedia.app`.
- **YouTube not detected:** Verify `media-control get` returns JSON in Terminal on your MacBook. If `media-control` wasn't installed, run `brew install media-control` and restart MacMedia.
- **Android doesn't show lock-screen card:** Verify Notification permission is granted for MacMedia on Pixel 6 and battery optimization is set to **Unrestricted**.
- **OnePlus Watch 3 doesn't mirror Mac media:** Ensure the watch's OHealth/Wear OS companion link to Pixel 6 is active and system media controls work for Spotify/YouTube on the phone itself.
