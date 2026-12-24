#!/usr/bin/env bash
set -euo pipefail

echo "==> Stopping MacMedia..."
pkill -x MacMediaApp 2>/dev/null || true

echo "==> Removing /Applications/MacMedia.app..."
rm -rf /Applications/MacMedia.app

if [[ "${1:-}" == "--purge" ]]; then
  echo "==> Removing paired device store (~/.config/macmedia)..."
  rm -rf "$HOME/.config/macmedia"
else
  echo "Kept ~/.config/macmedia/devices.json (pass --purge to delete paired devices)."
fi

echo "==> Done."
