#!/usr/bin/env bash
set -euo pipefail

KEYSTORE_DIR="${HOME}/.config/macmedia/signing"
KEYSTORE_PATH="${KEYSTORE_DIR}/macmedia-release.jks"
ALIAS="macmedia"
REPO="${1:-viktor-lesyk/macmedia}"

if ! command -v keytool >/dev/null 2>&1; then
  echo "Error: keytool not found (install JDK 17, e.g. 'brew install openjdk@17' or 'sudo apt install openjdk-17-jre-headless')." >&2
  exit 1
fi

mkdir -p "$KEYSTORE_DIR"
chmod 700 "$KEYSTORE_DIR"

if [[ -f "$KEYSTORE_PATH" ]]; then
  echo "Keystore already exists at ${KEYSTORE_PATH}. Refusing to overwrite." >&2
  exit 1
fi

read -rsp "Choose a strong keystore password (remember it / save in password manager): " KS_PASS
echo ""
if [[ "${#KS_PASS}" -lt 8 ]]; then
  echo "Error: password must be at least 8 characters." >&2
  exit 1
fi

keytool -genkeypair -v \
  -keystore "$KEYSTORE_PATH" \
  -alias "$ALIAS" \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -storepass "$KS_PASS" \
  -keypass "$KS_PASS" \
  -dname "CN=MacMedia Personal Release, O=MacMedia"

chmod 600 "$KEYSTORE_PATH"
echo "Generated keystore at ${KEYSTORE_PATH} (keep a backup — NEVER commit this file!)."

if command -v gh >/dev/null 2>&1; then
  echo "==> Uploading encrypted secrets to GitHub Actions for ${REPO}..."
  if base64 --help 2>&1 | grep -q -- '-w'; then
    base64 -w0 "$KEYSTORE_PATH" | gh secret set ANDROID_KEYSTORE_BASE64 -R "$REPO"
  else
    base64 -i "$KEYSTORE_PATH" | tr -d '\n' | gh secret set ANDROID_KEYSTORE_BASE64 -R "$REPO"
  fi
  printf '%s' "$KS_PASS" | gh secret set ANDROID_KEYSTORE_PASSWORD -R "$REPO"
  printf '%s' "$ALIAS" | gh secret set ANDROID_KEY_ALIAS -R "$REPO"
  printf '%s' "$KS_PASS" | gh secret set ANDROID_KEY_PASSWORD -R "$REPO"
  echo "Done! Future 'v*' release tags will produce consistently signed APKs for seamless in-place updates."
else
  echo "gh CLI not installed; add ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS, ANDROID_KEY_PASSWORD manually in GitHub repo Settings -> Secrets -> Actions."
fi
