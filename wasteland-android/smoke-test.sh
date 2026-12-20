#!/usr/bin/env bash
set -euo pipefail

apk="${1:-wasteland-android/build/outputs/apk/debug/wasteland-android-debug.apk}"
package=com.arena.wasteland
component="$package/.MainActivity"
adb install -r "$apk"
# Cold-start without data left over from a prior run.
adb shell pm clear "$package"
launch=$(adb shell am start -W -n "$component" | tr -d '\r')
printf '%s\n' "$launch"
grep -q '^Status: ok$' <<< "$launch"
# Wait for the Compose screen rather than just accepting a launched process.
for attempt in {1..12}; do
    if adb shell uiautomator dump /sdcard/wasteland-smoke.xml >/dev/null &&
        adb shell cat /sdcard/wasteland-smoke.xml | grep -F 'Begin your adventure' >/dev/null; then
        echo 'Native start screen verified.'
        exit 0
    fi
    sleep 1
done
adb logcat -d -s AndroidRuntime:E >&2
exit 1
