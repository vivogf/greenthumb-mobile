#!/bin/bash
# Orientation policy checks on the mission emulators (VAL-TAB-001, 002, 004).
#
#   GT_OUT=<evidence dir> [GT_PLANT="Orient Fern"] bash maestro/tablet/orientation-check.sh phone|tablet
#
# phone  (emulator-5554, Android 14): portrait on a cold start while rotation is locked to landscape, one
#        onCreate in that launch, portrait under Maestro LANDSCAPE_LEFT on three screens; then the Android 15
#        and older tablet path: `wm density 320` makes the display 720dp wide, the app asks for FULL_USER and
#        rotates, and after the reset it is portrait again.
# tablet (emulator-5556, Android 16): no letterbox and a cold start in both rotations, then a rotation there
#        and back on five screens with the same process and no crash.
#
# Before the run: staging APK installed, app signed in, English, the account has a due plant named GT_PLANT.
# The script takes /tmp/gt-gradle.lock for each adb/Maestro command itself: do NOT start it under lockf.
# Every device setting it changes (rotation lock, user rotation, density) is restored in a trap.
set -uo pipefail

MODE="${1:-}"
case "$MODE" in
    phone) DEV="emulator-5554" ;;
    tablet) DEV="emulator-5556" ;;
    *) echo "usage: GT_OUT=<dir> $0 phone|tablet" >&2; exit 2 ;;
esac
OUT="${GT_OUT:?set GT_OUT to the evidence directory}"
PLANT="${GT_PLANT:-Orient Fern}"
PKG="com.greenthumbplantcare.debug"
ACTIVITY="$PKG/com.greenthumbplantcare.MainActivity"
ADB="/Users/ray/Library/Android/sdk/platform-tools/adb"
MAESTRO="/opt/homebrew/bin/maestro"
FLOW="$(cd "$(dirname "$0")" && pwd)/orientation.yaml"
DEBUG_OUT="$OUT/.maestro-debug"
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
mkdir -p "$OUT"
SUMMARY="$OUT/summary-$MODE.txt"
: > "$SUMMARY"
FAILED=0

a() { lockf -k -t 1800 /tmp/gt-gradle.lock "$ADB" -s "$DEV" "$@"; }
say() { echo "$*" | tee -a "$SUMMARY"; }
check() { # check <name> <actual> <expected>
    if [ "$2" = "$3" ]; then say "PASS $1: $2"; else say "FAIL $1: got '$2', expected '$3'"; FAILED=1; fi
}

ACCEL_BEFORE="$(a shell settings get system accelerometer_rotation | tr -d '\r')"
USER_ROT_BEFORE="$(a shell settings get system user_rotation | tr -d '\r')"
restore() {
    a shell wm density reset >/dev/null 2>&1
    a shell settings put system user_rotation "${USER_ROT_BEFORE:-0}" >/dev/null 2>&1
    a shell settings put system accelerometer_rotation "${ACCEL_BEFORE:-1}" >/dev/null 2>&1
    rm -rf "$DEBUG_OUT"
    echo "restored: density $(a shell wm density | tr -d '\r' | tr '\n' ' ')user_rotation $(a shell settings get system user_rotation | tr -d '\r') accelerometer_rotation $(a shell settings get system accelerometer_rotation | tr -d '\r')" | tee -a "$SUMMARY"
}
trap restore EXIT

flow() { # flow <step>
    lockf -k -t 1800 /tmp/gt-gradle.lock "$MAESTRO" test --udid "$DEV" --no-ansi --debug-output "$DEBUG_OUT" \
        -e "STEP=$1" -e "PLANT=$PLANT" "$FLOW" > "$OUT/maestro-$MODE-$1.log" 2>&1
    check "maestro $1" "$?" "0"
}
rotate() { a shell settings put system user_rotation "$1"; sleep 4; }
rotation() { a shell dumpsys window | grep -o 'mCurrentRotation=ROTATION_[0-9]*' | head -1; }
app_record() { # the MainActivity record of the debug package in `dumpsys activity activities`
    a shell dumpsys activity activities | awk '/\* Hist/ { f = ($0 ~ /com\.greenthumbplantcare\.debug\//) } f'
}
field() { app_record | tr -d '\r' | grep -o "$1=[A-Za-z_0-9]*" | head -1; }
shape() { # shape <png>: portrait | landscape
    local w h
    w="$(sips -g pixelWidth "$1" | awk '/pixelWidth/ {print $2}')"
    h="$(sips -g pixelHeight "$1" | awk '/pixelHeight/ {print $2}')"
    if [ "$h" -gt "$w" ]; then echo "portrait ${w}x${h}"; else echo "landscape ${w}x${h}"; fi
}
snapshot() { # snapshot <name>: screenshot + dumpsys lines into $OUT, prints nothing
    a exec-out screencap -p > "$OUT/$1.png"
    {
        echo "# $1 $(date '+%Y-%m-%d %H:%M:%S')"
        rotation
        a shell dumpsys window | tr -d '\r' | grep -E 'mUserRotation='
        app_record | tr -d '\r' | grep -E 'Hist|requestedOrientation|areBoundsLetterboxed|letterboxReason'
        echo "pid=$(a shell pidof "$PKG" | tr -d '\r')"
        echo "screenshot=$(shape "$OUT/$1.png")"
    } > "$OUT/$1.txt"
}
cold_start() {
    a shell am force-stop "$PKG"
    a logcat -b events -c
    a shell am start -W -n "$ACTIVITY" > /dev/null
    sleep 6
}
creates() { a logcat -b events -d | grep -c 'wm_on_create_called.*com.greenthumbplantcare.MainActivity'; }

phone() {
    say "== VAL-TAB-001: cold start while rotation is locked to landscape =="
    a shell settings put system accelerometer_rotation 0
    rotate 1
    cold_start
    snapshot phone-coldstart-landscape-lock
    a logcat -b events -d | grep -E 'wm_on_create_called|wm_relaunch' > "$OUT/phone-coldstart-events.txt"
    check "requested orientation" "$(field requestedOrientation)" "requestedOrientation=SCREEN_ORIENTATION_PORTRAIT"
    check "display rotation" "$(rotation)" "mCurrentRotation=ROTATION_0"
    check "MainActivity onCreate count in the launch" "$(creates)" "1"
    check "screenshot shape" "$(shape "$OUT/phone-coldstart-landscape-lock.png" | cut -d' ' -f1)" "portrait"

    say "== VAL-TAB-001: Maestro LANDSCAPE_LEFT keeps three screens portrait =="
    local screen
    for screen in dashboard detail addplant; do
        rotate 0
        flow "$screen"
        flow landscape
        flow "check-$screen"
        snapshot "phone-$screen-maestro-landscape"
        check "$screen rotation under LANDSCAPE_LEFT" "$(rotation)" "mCurrentRotation=ROTATION_0"
        check "$screen screenshot shape" "$(shape "$OUT/phone-$screen-maestro-landscape.png" | cut -d' ' -f1)" "portrait"
        flow portrait
    done

    say "== VAL-TAB-004: Android 14 with a 720dp display (wm density 320) =="
    rotate 0
    a shell wm density 320
    cold_start
    snapshot phone-density320-start
    check "requested orientation at 720dp" "$(field requestedOrientation)" "requestedOrientation=SCREEN_ORIENTATION_FULL_USER"
    flow check-dashboard
    flow landscape
    flow check-dashboard
    snapshot phone-density320-maestro-landscape
    check "rotation under LANDSCAPE_LEFT at 720dp" "$(rotation)" "mCurrentRotation=ROTATION_90"
    check "screenshot shape at 720dp" "$(shape "$OUT/phone-density320-maestro-landscape.png" | cut -d' ' -f1)" "landscape"
    flow portrait
    a shell wm density reset
    cold_start
    snapshot phone-density-reset-start
    check "requested orientation after the reset" "$(field requestedOrientation)" "requestedOrientation=SCREEN_ORIENTATION_PORTRAIT"
}

tablet() {
    a shell settings put system accelerometer_rotation 0
    a logcat -b crash -c
    local rot expect_rot expect_shape screen pid_before pid_after
    say "== VAL-TAB-002: cold start in each rotation, no letterbox =="
    for rot in 0 1; do
        if [ "$rot" = 0 ]; then expect_rot=ROTATION_0; expect_shape=landscape; else expect_rot=ROTATION_90; expect_shape=portrait; fi
        rotate "$rot"
        cold_start
        snapshot "tablet-coldstart-rot$rot"
        check "cold start rot$rot rotation" "$(rotation)" "mCurrentRotation=$expect_rot"
        check "cold start rot$rot letterbox" "$(field areBoundsLetterboxed)" "areBoundsLetterboxed=false"
        check "cold start rot$rot onCreate count" "$(creates)" "1"
        check "cold start rot$rot screenshot shape" "$(shape "$OUT/tablet-coldstart-rot$rot.png" | cut -d' ' -f1)" "$expect_shape"
    done

    say "== VAL-TAB-002: rotate there and back on each screen =="
    for screen in dashboard detail addplant profile camera; do
        rotate 0
        flow "$screen"
        pid_before="$(a shell pidof "$PKG" | tr -d '\r')"
        snapshot "tablet-$screen-rot0"
        check "$screen rot0 letterbox" "$(field areBoundsLetterboxed)" "areBoundsLetterboxed=false"
        check "$screen rot0 screenshot shape" "$(shape "$OUT/tablet-$screen-rot0.png" | cut -d' ' -f1)" "landscape"
        rotate 1
        flow "check-$screen"
        snapshot "tablet-$screen-rot90"
        check "$screen rot90 rotation" "$(rotation)" "mCurrentRotation=ROTATION_90"
        check "$screen rot90 letterbox" "$(field areBoundsLetterboxed)" "areBoundsLetterboxed=false"
        check "$screen rot90 screenshot shape" "$(shape "$OUT/tablet-$screen-rot90.png" | cut -d' ' -f1)" "portrait"
        rotate 0
        flow "check-$screen"
        snapshot "tablet-$screen-back-rot0"
        check "$screen back rot0 rotation" "$(rotation)" "mCurrentRotation=ROTATION_0"
        pid_after="$(a shell pidof "$PKG" | tr -d '\r')"
        check "$screen same process after two rotations" "$pid_after" "$pid_before"
    done
    a logcat -b crash -d > "$OUT/tablet-crash-buffer.txt"
    check "crash buffer lines naming the app" "$(grep -c "$PKG" "$OUT/tablet-crash-buffer.txt")" "0"
}

"$MODE"
if [ "$FAILED" = 0 ]; then say "RESULT $MODE: all checks passed"; else say "RESULT $MODE: FAILED"; fi
exit "$FAILED"
