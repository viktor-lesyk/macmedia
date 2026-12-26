#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MACOS_DIR="$ROOT_DIR/macos"
BUILD_OUT="$MACOS_DIR/.build/release"
APP_BUNDLE="$MACOS_DIR/build/MacMedia.app"

if [[ "$(uname -s)" != "Darwin" ]]; then
  echo "Error: build-macos.sh must be run on macOS." >&2
  exit 1
fi

echo "==> Building MacMedia (Swift release)..."
(cd "$MACOS_DIR" && swift build -c release)

echo "==> Creating app bundle at ${APP_BUNDLE}..."
rm -rf "$APP_BUNDLE"
mkdir -p "$APP_BUNDLE/Contents/MacOS" "$APP_BUNDLE/Contents/Resources"
cp "$BUILD_OUT/MacMediaApp" "$APP_BUNDLE/Contents/MacOS/MacMediaApp"
cp "$MACOS_DIR/Info.plist" "$APP_BUNDLE/Contents/Info.plist"
chmod +x "$APP_BUNDLE/Contents/MacOS/MacMediaApp"

ICON_SRC="$MACOS_DIR/Resources/AppIcon-1024.png"
if [[ -f "$ICON_SRC" ]]; then
  echo "==> Building AppIcon.icns..."
  ICONSET="$MACOS_DIR/build/AppIcon.iconset"
  rm -rf "$ICONSET"
  mkdir -p "$ICONSET"
  for sz in 16 32 128 256 512; do
    sips -z "$sz" "$sz" "$ICON_SRC" --out "$ICONSET/icon_${sz}x${sz}.png" >/dev/null
    sz2=$((sz * 2))
    sips -z "$sz2" "$sz2" "$ICON_SRC" --out "$ICONSET/icon_${sz}x${sz}@2x.png" >/dev/null
  done
  iconutil -c icns "$ICONSET" -o "$APP_BUNDLE/Contents/Resources/AppIcon.icns"
  rm -rf "$ICONSET"
fi

SIGN_ID="${MACOS_SIGN_IDENTITY:--}"
if [[ "$SIGN_ID" == "-" ]]; then
  echo "==> Ad-hoc code signing (Accessibility TCC may reset across updates)..."
  codesign --force --deep --sign - "$APP_BUNDLE"
else
  echo "==> Signing with stable identity: ${SIGN_ID}..."
  if [[ -n "${MACOS_KEYCHAIN_PATH:-}" ]]; then
    codesign --force --deep --keychain "$MACOS_KEYCHAIN_PATH" --sign "$SIGN_ID" "$APP_BUNDLE"
  else
    codesign --force --deep --sign "$SIGN_ID" "$APP_BUNDLE"
  fi
fi

echo "==> Designated Requirement:"
codesign -d -r- "$APP_BUNDLE" 2>&1 || true

echo "==> Built successfully: ${APP_BUNDLE}"
