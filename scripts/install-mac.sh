#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APP_SRC="$ROOT_DIR/macos/build/MacMedia.app"
APP_DST="/Applications/MacMedia.app"

if [[ "$(uname -s)" != "Darwin" ]]; then
  echo "Error: install-mac.sh must be run on macOS." >&2
  exit 1
fi

echo "==> Checking Xcode Command Line Tools (swift)..."
if ! command -v swift >/dev/null 2>&1; then
  echo "Swift toolchain not found. Triggering xcode-select --install..."
  xcode-select --install || true
  echo "Re-run ./scripts/install-mac.sh once Command Line Tools finish installing."
  exit 1
fi

echo "==> Checking media-control CLI (recommended for Chrome YouTube on macOS 15.4+/Tahoe)..."
if command -v media-control >/dev/null 2>&1; then
  echo "    media-control already installed: $(command -v media-control)"
elif command -v brew >/dev/null 2>&1; then
  echo "    Installing media-control via Homebrew..."
  brew install media-control || echo "    Warning: brew install media-control failed; Chrome AppleScript fallback still available."
else
  echo "    Homebrew not found. Optional: install Homebrew then run 'brew install media-control' for best YouTube/Chrome metadata."
fi

echo "==> Building MacMedia.app..."
"$ROOT_DIR/scripts/build-macos.sh"

echo "==> Installing to ${APP_DST}..."
pkill -x MacMediaApp 2>/dev/null || true
rm -rf "$APP_DST"
cp -R "$APP_SRC" "$APP_DST"

echo "==> Launching MacMedia..."
open "$APP_DST"

cat <<'EOF'

MacMedia is installed and running in your macOS menu bar (top-right)!

Next steps:
  1. Click the MacMedia menu-bar icon.
  2. Switch QR Mode to "Web Remote (Instant)" and scan with your Pixel 6 camera.
     -> Works immediately in Chrome with zero APK install!
  3. Optional: For multi-tab YouTube targeting even when Spotify is active:
     In Chrome menu bar: View -> Developer -> Allow JavaScript from Apple Events
  4. Optional: For presentation keyboard control (Google Slides / Keynote / PPT):
     System Settings -> Privacy & Security -> Accessibility -> enable MacMedia.
EOF
