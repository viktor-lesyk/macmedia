#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "Usage: $0 <version>  (e.g. $0 0.2.0)" >&2
  exit 1
fi

RAW_VER="${1#v}"
if [[ ! "$RAW_VER" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "Error: version must match MAJOR.MINOR.PATCH (e.g. 0.2.0)" >&2
  exit 1
fi

TAG="v${RAW_VER}"
git tag -a "$TAG" -m "Release ${TAG}"
git push origin "$TAG"
echo "Pushed tag ${TAG}. GitHub Actions 'Release MacMedia' will build and publish macOS + Android + Wear assets."
