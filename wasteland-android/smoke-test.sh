#!/usr/bin/env bash
set -euo pipefail

apk="${1:-wasteland-android/build/outputs/apk/debug/wasteland-android-debug.apk}"
original_pack=${2:-}
original_assets=${3:-}
if [[ -n $original_assets ]]; then
    if [[ -z $original_pack || -n ${GITHUB_ACTIONS:-} ]]; then
        echo 'Original media smoke requires a story pack and a local Android device.' >&2
        exit 2
    fi
    test -s "$original_assets/img/events/cover.png"
    test -s "$original_assets/audio/ghost_town.mp3"
fi
if [[ -n $original_pack && -n ${GITHUB_ACTIONS:-} ]]; then
    echo 'Original pack smoke must not run on hosted CI.' >&2
    exit 2
fi
package=com.arena.wasteland
component="$package/.MainActivity"
ui_file=/sdcard/wasteland-smoke.xml
report=${GITHUB_STEP_SUMMARY:-/dev/null}
trap 'status=$?; if ((status)); then printf "\nAndroid smoke failed (exit %s).\n" "$status" >> "$report"; fi' EXIT
if [[ ${WASTELAND_OFFLINE_SMOKE:-0} == 1 ]]; then
    echo 'Disabling Android network connectivity.'
    adb shell cmd connectivity airplane-mode enable
    adb shell svc wifi disable
    adb shell svc data disable
    if [[ $(adb shell settings get global airplane_mode_on | tr -d '\r') != 1 ]]; then
        echo '::error::Android emulator did not enter airplane mode.'
        exit 1
    fi
fi
adb install -r "$apk"
permissions=$(adb shell dumpsys package "$package")
if grep -Fq android.permission.INTERNET <<< "$permissions"; then
    echo 'Offline prototype unexpectedly requests INTERNET permission.' >&2
    exit 1
fi
if [[ -z $original_pack ]]; then
    adb shell pm clear "$package"
else
    test -f "$original_pack"
    adb push "$original_pack" /sdcard/Download/wasteland-story.json
    if [[ -n $original_assets ]]; then
        destination=/sdcard/Download/WastelandOriginalAssets
        adb shell mkdir -p "$destination/img/events" "$destination/audio"
        adb push "$original_assets/img/events/cover.png" "$destination/img/events/cover.png"
        adb push "$original_assets/audio/ghost_town.mp3" "$destination/audio/ghost_town.mp3"
    fi
    adb shell am force-stop "$package"
fi
launch=$(adb shell am start -W -n "$component" | tr -d '\r')
printf '%s\n' "$launch"
grep -q '^Status: ok$' <<< "$launch"

find_label() {
    local label=$1 mode=${2:-exact} xml
    adb shell rm -f "$ui_file" >/dev/null || return 1
    adb shell uiautomator dump "$ui_file" >/dev/null || return 1
    xml=$(adb shell cat "$ui_file") || return 1
    python3 -c '
import re, sys
from xml.etree import ElementTree as ET
for node in ET.fromstring(sys.stdin.read()).iter("node"):
    text = node.get("text", "") or node.get("content-desc", "")
    if (sys.argv[2] == "contains" and sys.argv[1] in text) or text.casefold() == sys.argv[1].casefold():
        coords = list(map(int, re.findall(r"\d+", node.get("bounds", ""))))
        if len(coords) == 4 and coords[2] > coords[0] and coords[3] > coords[1]:
            print((coords[0] + coords[2]) // 2, (coords[1] + coords[3]) // 2)
            break
else:
    sys.exit(1)
' "$label" "$mode" <<< "$xml"
}

scroll_view() {
    local width height size from=3 to=1
    if [[ ${1:-down} == up ]]; then from=1; to=3; fi
    size=$(adb shell wm size | tr -d '\r' | tail -1)
    if [[ $size =~ ([0-9]+)x([0-9]+) ]]; then
        width=${BASH_REMATCH[1]}
        height=${BASH_REMATCH[2]}
        adb shell input swipe "$((width * 3 / 4))" "$((height * from / 4))" \
            "$((width * 3 / 4))" "$((height * to / 4))" 300
    fi
}

wait_for_label() {
    local label=$1 direction=${2:-} mode=${3:-exact} attempts=${4:-8} position
    printf '\nLooking for `%s`.\n' "$label" >> "$report"
    for ((attempt = 1; attempt <= attempts; attempt++)); do
        if position=$(find_label "$label" "$mode"); then
            printf 'Found `%s`.\n' "$label" >> "$report"
            printf '%s\n' "$position"
            return 0
        fi
        if [[ $direction == scroll ]] && (( attempt == 3 )); then scroll_view; fi
        if [[ $direction == down || $direction == up ]] && (( attempt % 2 == 0 )); then scroll_view "$direction"; fi
        sleep 1
    done
    printf 'Label not visible: %s\n' "$label" >&2
    if [[ -n ${GITHUB_ACTIONS:-} && -z $original_pack ]]; then
        printf '::error::Android smoke could not find: %s\n' "$label"
    fi
    adb logcat -d -s AndroidRuntime:E >&2
    return 1
}

tap_label() {
    local position x y
    position=$(wait_for_label "$1" "${2:-}" exact 22)
    read -r x y <<< "$position"
    adb shell input tap "$x" "$y"
}

if [[ -n $original_pack ]]; then
    printf '%s\n' 'In the app, open Import story pack (preview) and choose Download/wasteland-story.json.'
    wait_for_label '2119 passages · preview (state is not saved)' '' exact 60 >/dev/null
    if [[ -n $original_assets ]]; then
        printf '%s\n' 'With Wi-Fi and mobile data disabled, select Download/WastelandOriginalAssets as the Assets folder.'
        wait_for_label 'cover' down exact 60 >/dev/null
        if ! find_label 'Mute story audio' >/dev/null; then
            tap_label 'Enable story audio' up
        fi
        wait_for_label 'Playing audio: ghost_town' down exact 22 >/dev/null
        echo 'Original cover rendered and ghost_town playback started on Android.'
    fi
    tap_label 'Click here to begin your adventures in the wasteland' down
    wait_for_label 'Dexterity: 5' up contains 18 >/dev/null
    tap_label 'Increase Dexterity' down
    wait_for_label 'Dexterity: 6' up contains 24 >/dev/null
    wait_for_label 'Remaining Points: 4' up contains 16 >/dev/null
    echo 'Original opening, imported character screen, and attribute allocation verified on Android.'
    exit 0
fi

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

# Exercise the real document picker with synthetic data; never upload the original pack to CI.
adb push wasteland-android/test-fixtures/picker-smoke.json /sdcard/Download/picker-smoke.json
tap_label 'Import story pack (preview)' up
if ! find_label 'picker-smoke.json' >/dev/null; then
    # Let DocumentsUI settle before looking for the download on the current screen.
    sleep 2
fi
tap_label 'picker-smoke.json' down
wait_for_label 'Picked story' down >/dev/null
tap_label 'Check imported route' down
wait_for_label 'Document picker import verified.' down >/dev/null
wait_for_label 'Select Assets to load image: Smoke fixture image' up >/dev/null
echo 'Document picker, JSON decoder and imported navigation verified.'

# Generate a small valid PNG without fetching or packaging original game media.
fixture=$(mktemp)
python3 - "$fixture" <<'PYPNG'
import struct, sys, zlib

def chunk(kind, data):
    return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))

with open(sys.argv[1], 'wb') as out:
    out.write(b'\x89PNG\r\n\x1a\n')
    out.write(chunk(b'IHDR', struct.pack('>IIBBBBB', 2, 2, 8, 2, 0, 0, 0)))
    out.write(chunk(b'IDAT', zlib.compress((b'\x00' + b'\x2a\x8f\x80' * 2) * 2)))
    out.write(chunk(b'IEND', b''))
PYPNG
adb shell mkdir -p /sdcard/Download/WastelandSmokeAssets/img
adb push "$fixture" /sdcard/Download/WastelandSmokeAssets/img/smoke.png
rm -f "$fixture"
if ! command -v ffmpeg >/dev/null; then
    echo 'Synthetic media smoke requires FFmpeg with libmp3lame.' >&2
    exit 2
fi
mp3=$(mktemp)
ffmpeg -nostdin -hide_banner -loglevel error -y -f lavfi \
    -i 'sine=frequency=440:sample_rate=44100:duration=1' \
    -c:a libmp3lame -b:a 64k -f mp3 "$mp3"
adb shell mkdir -p /sdcard/Download/WastelandSmokeAssets/audio
adb push "$mp3" /sdcard/Download/WastelandSmokeAssets/audio/smoke.mp3
rm -f "$mp3"
tap_label 'Select Assets folder' up
if ! wait_for_label 'WastelandSmokeAssets' down exact 6 >/dev/null; then
    # Some system picker versions ignore the initial folder and start at the storage root.
    tap_label 'Download' down
fi
tap_label 'WastelandSmokeAssets' down
tap_label 'Use this folder'
tap_label 'Allow'
wait_for_label 'Smoke fixture image' down >/dev/null
echo 'Android folder selection and native image rendering verified.'

tap_label 'Enable story audio' up
wait_for_label 'Playing audio: fixture' down >/dev/null
adb shell input keyevent KEYCODE_HOME
adb shell am start -W -n "$component" >/dev/null
wait_for_label 'Playing audio: fixture' down >/dev/null
printf '\nAudio resumed after leaving and returning to the app.\n' >> "$report"
tap_label 'Mute story audio' up
wait_for_label 'Enable story audio' up >/dev/null
echo 'Native MediaPlayer started and the mute control responded.'

# Restart the activity process and verify saved document grants without selecting files again.
adb shell am force-stop "$package"
adb shell am start -W -n "$component" >/dev/null
tap_label 'Open last imported pack'
wait_for_label 'Picked story' down >/dev/null
wait_for_label 'Change Assets folder' up >/dev/null
tap_label 'Check imported route' down
wait_for_label 'Smoke fixture image' down >/dev/null
echo 'Saved story and asset permissions survive an app restart.'

# A completed non-looping cue must not restart when the same activity resumes.
tap_label 'Return to entry' up
tap_label 'Check one-shot audio' down
tap_label 'Enable story audio' up
wait_for_label 'Audio finished: fixture' down >/dev/null
adb shell input keyevent KEYCODE_HOME
adb shell am start -W -n "$component" >/dev/null
wait_for_label 'One-shot audio' up >/dev/null
find_label 'Audio finished: fixture' >/dev/null
tap_label 'Mute story audio' up

# Confirm a selected folder with a missing file reports a different error from no selection.
adb shell rm /sdcard/Download/WastelandSmokeAssets/img/smoke.png
tap_label 'Return to entry' up
tap_label 'Check imported route' down
wait_for_label 'Image unavailable: Smoke fixture image' down >/dev/null

# Missing audio is distinct from a pending lookup or a muted player.
adb shell rm /sdcard/Download/WastelandSmokeAssets/audio/smoke.mp3
tap_label 'Enable story audio' up
wait_for_label 'Audio file not available: fixture' down >/dev/null
