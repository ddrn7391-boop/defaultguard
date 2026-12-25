#!/usr/bin/env bash
set -euo pipefail
./gradlew :fixture:assembleDebug
for flavor in first second; do
  adb install -r "fixture/build/outputs/apk/$flavor/debug/fixture-$flavor-debug.apk"
done
if [[ "${GITHUB_ACTIONS:-}" == true ]]; then
  ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.disposable=true
else
  ./gradlew :app:connectedDebugAndroidTest
fi
