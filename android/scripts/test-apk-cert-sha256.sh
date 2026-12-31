#!/usr/bin/env bash
# Check that the release certificate parser accepts both apksigner label formats.
set -euo pipefail

script="$(cd "$(dirname "$0")" && pwd)/apk-cert-sha256.sh"
expected="51ae10b24e4b01edafdc57f9dfa793807658d8b4be3cc3b614725b93d1838e95"
other="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"

parse() {
  printf '%s\n' "$1" | bash "$script"
}

expect_digest() {
  local name="$1" input="$2" actual
  actual="$(parse "$input")"
  if [ "$actual" != "$expected" ]; then
    echo "$name: got ${actual:-missing}, expected $expected" >&2
    exit 1
  fi
}

expect_reject() {
  local name="$1" input="$2"
  if parse "$input" >/dev/null 2>&1; then
    echo "$name: parser accepted an ambiguous or missing certificate" >&2
    exit 1
  fi
}

expect_digest "signer number" "Signer #1 certificate DN: CN=Alpha Remote
Signer #1 certificate SHA-256 digest: $expected
Signer #1 certificate SHA-1 digest: 1e0580db2efdf0d84120c08dd61ddcaed2b4d4e2"

expect_digest "scheme label" "V2 Signer: certificate DN: CN=Alpha Remote
V2 Signer: certificate SHA-256 digest: ${expected^^}
V2 Signer: public key SHA-256 digest: $other"

expect_digest "same certificate on two schemes" "V2 Signer: certificate SHA-256 digest: $expected
V3.1 Signer: certificate SHA-256 digest: $expected"

expect_digest "source stamp is a different certificate" "V2 Signer: certificate SHA-256 digest: $expected
Source Stamp Signer: certificate SHA-256 digest: $other"

expect_reject "missing digest" "V2 Signer: certificate DN: CN=Alpha Remote"
expect_reject "two signer certificates" "Signer #1 certificate SHA-256 digest: $expected
Signer #2 certificate SHA-256 digest: $other"

echo "Release certificate parser checks passed."
