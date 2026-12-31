#!/usr/bin/env bash
# Run Android unit tests, verify screen snapshots, and build a debug APK.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
bash "$(dirname "$0")/test-apk-cert-sha256.sh"

sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$sdk" ] && [ -d /home/ubuntu/Android/Sdk ]; then
  sdk=/home/ubuntu/Android/Sdk
fi
if [ -z "$sdk" ] && [ -d /home/circleci/android-sdk ]; then
  sdk=/home/circleci/android-sdk
fi
if [ -z "$sdk" ] || [ ! -d "$sdk" ]; then
  echo "Android SDK not found. Set ANDROID_HOME to the SDK directory." >&2
  exit 1
fi

export ANDROID_HOME="$sdk"
export ANDROID_SDK_ROOT="$sdk"

# CI checkouts are not always writable by the image user. Build in /tmp when needed.
work="$root"
if [ ! -w "$root" ]; then
  work="$(mktemp -d /tmp/alpha-android.XXXXXX)"
  cp -a "$root"/. "$work"/
  chmod -R u+w "$work"
fi
cd "$work"

if [ -w "$work" ]; then
  printf 'sdk.dir=%s\n' "$sdk" > local.properties
fi

if [ ! -w "${HOME:-/}" ]; then
  export GRADLE_USER_HOME="${GRADLE_USER_HOME:-/tmp/gradle-home}"
  mkdir -p "$GRADLE_USER_HOME"
fi

./gradlew --no-daemon :app:testDebugUnitTest :app:verifyPaparazziDebug --rerun-tasks
./gradlew --no-daemon :app:assembleDebug

apk="app/build/outputs/apk/debug/app-debug.apk"
if [ ! -f "$apk" ]; then
  echo "Debug APK was not produced at $apk" >&2
  exit 1
fi

# A read-only checkout cannot receive the APK. The build itself already succeeded.
if [ "$work" != "$root" ] && [ -w "$root" ]; then
  mkdir -p "$root/app/build/outputs/apk/debug"
  cp "$apk" "$root/app/build/outputs/apk/debug/app-debug.apk"
  apk="$root/app/build/outputs/apk/debug/app-debug.apk"
elif [ "$work" != "$root" ]; then
  echo "Checkout is read-only; leaving the APK at $work/$apk"
  apk="$work/$apk"
fi

echo "Debug APK: $apk"
ls -lh "$apk"

aapt="$(find "$sdk/build-tools" -name aapt -type f | sort | tail -n 1 || true)"
if [ -n "$aapt" ]; then
  "$aapt" dump badging "$apk" | sed -n '1,3p'
fi
