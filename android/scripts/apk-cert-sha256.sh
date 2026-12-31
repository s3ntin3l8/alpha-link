#!/usr/bin/env bash
# Print the single APK signer certificate SHA-256 from `apksigner verify --print-certs`.
# Source-stamp certificates are a different key and are ignored.
set -euo pipefail

digests="$(
  sed '/^Source Stamp/d' \
    | sed -n 's/.*certificate SHA-256 digest: //p' \
    | tr '[:upper:]' '[:lower:]' \
    | sed 's/[[:space:]]*$//' \
    | sort -u
)"
digest_count="$(printf '%s\n' "$digests" | grep -c '^[0-9a-f]\{64\}$' || true)"
if [ "$digest_count" -ne 1 ]; then
  found="$(printf '%s' "${digests:-none}" | tr '\n' ' ' | sed 's/[[:space:]]*$//')"
  echo "Expected one signing certificate SHA-256, found: ${found:-none}." >&2
  exit 1
fi
printf '%s\n' "$digests"
