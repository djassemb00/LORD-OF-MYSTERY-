#!/usr/bin/env bash
set -euo pipefail

apk="${1:-wasteland-android/build/outputs/apk/debug/wasteland-android-debug.apk}"
package=com.arena.wasteland
component="$package/.MainActivity"
ui_file=/sdcard/wasteland-smoke.xml
report=${GITHUB_STEP_SUMMARY:-/dev/null}
trap 'status=$?; if ((status)); then printf "\nAndroid smoke failed (exit %s).\n" "$status" >> "$report"; fi' EXIT
adb install -r "$apk"
adb shell pm clear "$package"
launch=$(adb shell am start -W -n "$component" | tr -d '\r')
printf '%s\n' "$launch"
grep -q '^Status: ok$' <<< "$launch"

find_label() {
    local label=$1 xml
    adb shell rm -f "$ui_file" >/dev/null || return 1
    adb shell uiautomator dump "$ui_file" >/dev/null || return 1
    xml=$(adb shell cat "$ui_file") || return 1
    python3 -c '
import re, sys
from xml.etree import ElementTree as ET
for node in ET.fromstring(sys.stdin.read()).iter("node"):
    if node.get("text") == sys.argv[1]:
        coords = list(map(int, re.findall(r"\d+", node.get("bounds", ""))))
        if len(coords) == 4 and coords[2] > coords[0] and coords[3] > coords[1]:
            print((coords[0] + coords[2]) // 2, (coords[1] + coords[3]) // 2)
            break
else:
    sys.exit(1)
' "$label" <<< "$xml"
}

scroll_view() {
    local width height size
    size=$(adb shell wm size | tr -d '\r' | tail -1)
    if [[ $size =~ ([0-9]+)x([0-9]+) ]]; then
        width=${BASH_REMATCH[1]}
        height=${BASH_REMATCH[2]}
        adb shell input swipe "$((width * 3 / 4))" "$((height * 3 / 4))" \
            "$((width * 3 / 4))" "$((height / 3))" 300
    fi
}

wait_for_label() {
    local label=$1 position
    printf '\nLooking for `%s`.\n' "$label" >> "$report"
    for attempt in {1..8}; do
        if position=$(find_label "$label"); then
            printf 'Found `%s`.\n' "$label" >> "$report"
            printf '%s\n' "$position"
            return 0
        fi
        if (( attempt == 3 )) && [[ ${2:-} == scroll ]]; then scroll_view; fi
        sleep 1
    done
    printf 'Label not visible: %s\n' "$label" >&2
    adb logcat -d -s AndroidRuntime:E >&2
    return 1
}

tap_label() {
    local position x y
    position=$(wait_for_label "$1" "${2:-}")
    read -r x y <<< "$position"
    adb shell input tap "$x" "$y"
}

wait_for_label 'Begin your adventure' >/dev/null
tap_label 'Run engine demo'
wait_for_label 'Engine check' >/dev/null
tap_label 'Advance the clock' scroll
wait_for_label 'Engine state verified.' scroll >/dev/null
wait_for_label 'Day 1 · 00:05' >/dev/null
tap_label 'Previous passage'
wait_for_label 'Engine check' >/dev/null
wait_for_label 'Day 1 · 00:00' >/dev/null
echo 'Native start screen, story-engine transition and history verified.'
