#!/usr/bin/env bash
set -euo pipefail
./gradlew :fixture:assembleDebug
for flavor in first second; do
  adb install -r "fixture/build/outputs/apk/$flavor/debug/fixture-$flavor-debug.apk"
done
./gradlew :app:connectedDebugAndroidTest
