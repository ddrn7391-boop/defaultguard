#!/usr/bin/env bash
# Only install and grant on this workflow's disposable emulator.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "$(adb shell getprop ro.kernel.qemu)" == 1 ]]
[[ "$(adb shell id -u)" == 2000 ]]
file="$RUNNER_TEMP/shizuku.apk"
curl --retry 3 -fsSL https://github.com/RikkaApps/Shizuku/releases/download/v13.6.0/shizuku-v13.6.0.r1086.2650830c-release.apk -o "$file"
echo "6e273ab0e991c4e79bc8b1bbb9b9dd739ccac1a8712a541a214078886b7b790f  $file" | sha256sum -c -
adb install -r "$file"
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm grant io.defaultguard moe.shizuku.manager.permission.API_V23
apk=$(adb shell pm path moe.shizuku.privileged.api | head -1 | cut -d: -f2)
adb shell "${apk%/*}/lib/x86_64/libshizuku.so"
sleep 4
adb shell am instrument -w -e class io.defaultguard.RecoveryTest#realShizuku -e shizuku true io.defaultguard.test/androidx.test.runner.AndroidJUnitRunner | tee "$RUNNER_TEMP/guard-test.log"
grep -Fq 'OK (1 test)' "$RUNNER_TEMP/guard-test.log"
