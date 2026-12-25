#!/usr/bin/env bash
set -euo pipefail

CERT_DIR="${HOME}/.config/macmedia/signing"
KEY_PATH="${CERT_DIR}/macos-codesign.key"
CRT_PATH="${CERT_DIR}/macos-codesign.crt"
P12_PATH="${CERT_DIR}/macos-codesign.p12"
COMMON_NAME="MacMedia Self-Signed Code Signing"
REPO="${1:-viktor-lesyk/macmedia}"

if ! command -v openssl >/dev/null 2>&1; then
  echo "Error: openssl not found." >&2
  exit 1
fi

mkdir -p "$CERT_DIR"
chmod 700 "$CERT_DIR"

if [[ -f "$P12_PATH" ]]; then
  echo "Certificate already exists at ${P12_PATH}. Refusing to overwrite." >&2
  exit 1
fi

read -rsp "Choose a strong password for the macOS .p12 certificate (min 8 chars): " P12_PASS
echo ""
if [[ "${#P12_PASS}" -lt 8 ]]; then
  echo "Error: password must be at least 8 characters." >&2
  exit 1
fi

openssl req -x509 -newkey rsa:2048 -days 3650 \
  -keyout "$KEY_PATH" -out "$CRT_PATH" -nodes \
  -subj "/CN=${COMMON_NAME}" \
  -addext "keyUsage=critical,digitalSignature" \
  -addext "extendedKeyUsage=codeSigning"

# Use -legacy so macOS Keychain / `security import` accepts the PKCS#12 container cleanly.
openssl pkcs12 -export -legacy \
  -in "$CRT_PATH" -inkey "$KEY_PATH" \
  -out "$P12_PATH" \
  -name "$COMMON_NAME" \
  -password "pass:${P12_PASS}"

rm -f "$KEY_PATH" "$CRT_PATH"
chmod 600 "$P12_PATH"
echo "Generated stable macOS code-signing certificate at ${P12_PATH} (back this up — NEVER commit it!)."

if command -v gh >/dev/null 2>&1; then
  echo "==> Uploading encrypted macOS signing secrets to GitHub Actions (${REPO})..."
  if base64 --help 2>&1 | grep -q -- '-w'; then
    base64 -w0 "$P12_PATH" | gh secret set MACOS_CERT_P12_BASE64 -R "$REPO"
  else
    base64 -i "$P12_PATH" | tr -d '\n' | gh secret set MACOS_CERT_P12_BASE64 -R "$REPO"
  fi
  printf '%s' "$P12_PASS" | gh secret set MACOS_CERT_PASSWORD -R "$REPO"
  printf '%s' "$COMMON_NAME" | gh secret set MACOS_SIGN_IDENTITY -R "$REPO"
  echo "Done! Future macOS builds & releases will share a stable Designated Requirement so Accessibility permission persists across updates."
else
  echo "gh CLI not found. Upload MACOS_CERT_P12_BASE64, MACOS_CERT_PASSWORD, MACOS_SIGN_IDENTITY manually in GitHub Secrets."
fi
