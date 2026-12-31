#!/usr/bin/env bash
# Build the signed release APK that GitHub releases publish for phone installs.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
signing_dir="${ALPHA_REMOTE_SIGNING_DIR:-$HOME/.android/alpha-remote-release}"
signing_env="${ALPHA_REMOTE_SIGNING_ENV:-$signing_dir/credentials.env}"

if [ -z "${ANDROID_KEYSTORE_PASSWORD:-}" ] || [ -z "${ANDROID_KEY_ALIAS:-}" ] || [ -z "${ANDROID_KEY_PASSWORD:-}" ]; then
  if [ -f "$signing_env" ]; then
    set -a
    # shellcheck disable=SC1090
    source "$signing_env"
    set +a
  fi
fi

if [ -z "${ANDROID_KEYSTORE_FILE:-}" ]; then
  ANDROID_KEYSTORE_FILE="$signing_dir/release.keystore"
  export ANDROID_KEYSTORE_FILE
fi

if [ ! -f "$ANDROID_KEYSTORE_FILE" ]; then
  echo "Release keystore not found at $ANDROID_KEYSTORE_FILE." >&2
  exit 1
fi
if [ -z "${ANDROID_KEYSTORE_PASSWORD:-}" ] || [ -z "${ANDROID_KEY_ALIAS:-}" ] || [ -z "${ANDROID_KEY_PASSWORD:-}" ]; then
  echo "Release signing passwords are missing. Set ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS, and ANDROID_KEY_PASSWORD." >&2
  exit 1
fi

sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$sdk" ] && [ -d /home/ubuntu/Android/Sdk ]; then
  sdk=/home/ubuntu/Android/Sdk
fi
if [ -z "$sdk" ] || [ ! -d "$sdk" ]; then
  echo "Android SDK not found. Set ANDROID_HOME to the SDK directory." >&2
  exit 1
fi
export ANDROID_HOME="$sdk"
export ANDROID_SDK_ROOT="$sdk"

cd "$root"
if [ -w "$root" ]; then
  printf 'sdk.dir=%s\n' "$sdk" > local.properties
fi

./gradlew --no-daemon :app:assembleRelease

apk="app/build/outputs/apk/release/app-release.apk"
if [ ! -f "$apk" ]; then
  echo "Signed release APK was not produced at $apk" >&2
  exit 1
fi

apksigner="$(find "$sdk/build-tools" -name apksigner -type f | sort | tail -n 1 || true)"
if [ -z "$apksigner" ]; then
  echo "apksigner not found under $sdk/build-tools" >&2
  exit 1
fi

certs="$("$apksigner" verify --print-certs "$apk")"
printf '%s\n' "$certs"
expected_sha256="51ae10b24e4b01edafdc57f9dfa793807658d8b4be3cc3b614725b93d1838e95"
# apksigner before build-tools 37 prints "Signer #1 certificate SHA-256 digest:".
# Build-tools 37 labels the same digest by scheme, for example "V2 Signer: certificate SHA-256 digest:".
actual_sha256="$(
  printf '%s\n' "$certs" \
    | sed -n 's/.*certificate SHA-256 digest: //p' \
    | tr '[:upper:]' '[:lower:]' \
    | sort -u
)"
digest_count="$(printf '%s\n' "$actual_sha256" | grep -c '^[0-9a-f]\{64\}$' || true)"
if [ "$digest_count" -ne 1 ] || [ "$actual_sha256" != "$expected_sha256" ]; then
  echo "Release APK certificate SHA-256 is ${actual_sha256:-missing}, expected $expected_sha256." >&2
  exit 1
fi

echo "Release APK: $root/$apk"
ls -lh "$apk"
