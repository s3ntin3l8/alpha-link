#!/usr/bin/env bash
# Run Android unit tests, verify screen snapshots, and build a debug APK.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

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
printf 'sdk.dir=%s\n' "$sdk" > local.properties

# Rerun tests so a previous Gradle success cannot hide a stale snapshot.
./gradlew --no-daemon :app:testDebugUnitTest :app:verifyPaparazziDebug --rerun-tasks
./gradlew --no-daemon :app:assembleDebug

apk="app/build/outputs/apk/debug/app-debug.apk"
if [ ! -f "$apk" ]; then
  echo "Debug APK was not produced at $apk" >&2
  exit 1
fi

echo "Debug APK: $root/$apk"
ls -lh "$apk"

aapt="$(find "$sdk/build-tools" -name aapt -type f | sort | tail -n 1 || true)"
if [ -n "$aapt" ]; then
  "$aapt" dump badging "$apk" | sed -n '1,3p'
fi
