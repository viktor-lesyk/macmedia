#!/usr/bin/env bash
set -euo pipefail

if [[ $# -lt 1 ]]; then
  echo "Usage: $0 <path-to-phone-apk> [path-to-wear-apk]" >&2
  exit 1
fi

PHONE_APK="$1"
WEAR_APK="${2:-}"

if ! command -v adb >/dev/null 2>&1; then
  echo "Error: adb not found. Install Android Platform Tools (brew install --cask android-platform-tools)." >&2
  exit 1
fi

echo "==> Connected ADB devices:"
adb devices -l

echo "==> Installing phone APK (${PHONE_APK})..."
adb install -r "$PHONE_APK"

if [[ -n "$WEAR_APK" ]]; then
  echo "==> Note: make sure your watch is connected via 'adb connect <watch-ip>:<port>'."
  echo "    Pass watch serial via ANDROID_SERIAL=<serial> if multiple devices are attached."
  adb install -r "$WEAR_APK"
fi

echo "==> Done."
