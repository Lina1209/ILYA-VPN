#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST_DIR="$ROOT_DIR/app/libs"
DEST_FILE="$DEST_DIR/libv2ray.aar"
TMP_FILE="$(mktemp)"

trap 'rm -f "$TMP_FILE"' EXIT
mkdir -p "$DEST_DIR"

curl --fail --location --retry 3 \
  "https://github.com/2dust/AndroidLibXrayLite/releases/download/v26.11.9/libv2ray.aar" \
  --output "$TMP_FILE"

EXPECTED_SHA256="cdfef146218233a31a8b52c8b1016557730d3b63fc121d4c84cacea50e669155"
ACTUAL_SHA256="$(sha256sum "$TMP_FILE" | awk '{print $1}')"

if [[ "$ACTUAL_SHA256" != "$EXPECTED_SHA256" ]]; then
  echo "Xray AAR checksum mismatch; refusing to install dependency." >&2
  exit 1
fi

mv "$TMP_FILE" "$DEST_FILE"
trap - EXIT
echo "Verified AndroidLibXrayLite v26.11.9 at $DEST_FILE"
