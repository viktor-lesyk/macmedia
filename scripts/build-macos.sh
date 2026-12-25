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

SIGN_ID="${MACOS_SIGN_IDENTITY:--}"
if [[ "$SIGN_ID" == "-" ]]; then
  echo "==> Ad-hoc code signing (Accessibility TCC may reset across updates)..."
  codesign --force --deep --sign - "$APP_BUNDLE"
else
  echo "==> Signing with stable identity: ${SIGN_ID}..."
  if [[ -n "${MACOS_KEYCHAIN_PATH:-}" ]]; then
    codesign --force --deep --options runtime --keychain "$MACOS_KEYCHAIN_PATH" --sign "$SIGN_ID" "$APP_BUNDLE"
  else
    codesign --force --deep --options runtime --sign "$SIGN_ID" "$APP_BUNDLE"
  fi
fi

echo "==> Designated Requirement:"
codesign -d -r- "$APP_BUNDLE" 2>&1 || true

echo "==> Built successfully: ${APP_BUNDLE}"
