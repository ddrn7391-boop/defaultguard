#!/usr/bin/env bash
# Only on the disposable emulator created in this CI job.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "$(adb shell getprop ro.kernel.qemu)" == 1 ]]
[[ "$(adb shell id -u)" == 2000 ]]
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
for pkg in io.defaultguard io.defaultguard.test; do
  apk=$(adb shell pm path "$pkg" | head -1 | cut -d: -f2)
  cp_list="${cp_list:+$cp_list:}$apk"
done
for mime in application/pdf video/mp4 video/x-matroska text/plain; do
  intent=(-a android.intent.action.VIEW -d content://io.defaultguard.probe/sample -t "$mime")
  resolve() { adb shell cmd package resolve-activity --brief --query-flags 65536 "${intent[@]}" | tail -1; }
  mapfile -t candidates < <(adb shell cmd package query-activities --components --query-flags 65536 "${intent[@]}")
  echo "BEFORE $mime $(resolve)"
  for phase in SET RESTORE; do
    adb shell "CLASSPATH=$cp_list" app_process /system/bin io.defaultguard.ShellProbe "$mime" "${candidates[@]}"
    actual=$(resolve)
    echo "$phase $mime $actual"
    [[ "$actual" == "io.fixture.first/io.fixture.Reader" ]]
    adb shell cmd package clear-package-preferred-activities io.fixture.first
    actual=$(resolve)
    echo "CLEARED $mime $actual"
    [[ "$actual" != "io.fixture.first/io.fixture.Reader" ]]
  done
done
echo "ORIGINAL_BROWSER $(adb shell cmd role get-role-holders --user 0 android.app.role.BROWSER)"
for phase in SET RESTORE; do
  adb shell cmd role add-role-holder --user 0 android.app.role.BROWSER io.fixture.second
  echo "BROWSER_BEFORE $(adb shell cmd role get-role-holders --user 0 android.app.role.BROWSER)"
  adb shell "CLASSPATH=$cp_list" app_process /system/bin io.defaultguard.ShellProbe https io.fixture.first/io.fixture.Reader
  echo "BROWSER_$phase $(adb shell cmd role get-role-holders --user 0 android.app.role.BROWSER)"
  [[ "$(adb shell cmd role get-role-holders --user 0 android.app.role.BROWSER)" == "io.fixture.first" ]]
done
