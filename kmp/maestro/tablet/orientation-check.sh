#!/bin/bash
# Orientation policy checks on the mission emulators (VAL-TAB-001, 002, 004).
#
#   GT_OUT=<evidence dir> [GT_PLANT="Orient Fern"] bash maestro/tablet/orientation-check.sh phone|tablet
#
# phone  (emulator-5554, Android 14): portrait on a cold start while rotation is locked to landscape, one
#        onCreate in that launch, portrait under Maestro LANDSCAPE_LEFT on three screens; then the Android 15
#        and older tablet path: `wm density 320` makes the display 720dp wide, the app asks for FULL_USER and
#        rotates; with GT_PLANT_ID=<id of GT_PLANT> a cold start by deep link while held in landscape (gravity
#        sensor, two onCreate) still opens the plant; the density reset recreates the live Activity to portrait.
# tablet (emulator-5556, Android 16): no letterbox and a cold start in both rotations, then a rotation there
#        and back on five screens with the same process and no crash.
#
# Before the run: staging APK installed, app signed in, English, the account has a due plant named GT_PLANT.
# The script takes /tmp/gt-gradle.lock for each adb/Maestro command itself: do NOT start it under lockf.
# Every device setting it changes (rotation lock, user rotation, density, gravity sensor) is restored in a trap.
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

number_or() { case "$1" in ''|*[!0-9]*) echo "$2" ;; *) echo "$1" ;; esac; } # `settings get` prints "null" for an unset key
ACCEL_BEFORE="$(number_or "$(a shell settings get system accelerometer_rotation | tr -d '\r')" 1)"
USER_ROT_BEFORE="$(number_or "$(a shell settings get system user_rotation | tr -d '\r')" 0)"
# Empty when the device runs at its physical density.
DENSITY_OVERRIDE_BEFORE="$(a shell wm density | tr -d '\r' | awk '/Override density/ {print $3}')"
restore() {
    # A Maestro driver that dies after this point would put back the rotation it saw when it connected.
    a shell am force-stop dev.mobile.maestro.test >/dev/null 2>&1
    a shell am force-stop dev.mobile.maestro >/dev/null 2>&1
    sleep 1
    if [ "$MODE" = phone ]; then
        a emu sensor set acceleration 0:9.81:0 >/dev/null 2>&1
        a shell wm density "${DENSITY_OVERRIDE_BEFORE:-reset}" >/dev/null 2>&1
    fi
    a shell settings put system user_rotation "$USER_ROT_BEFORE" >/dev/null 2>&1
    # Auto-rotate switched on while the display still turns back is switched off again by the system.
    sleep 3
    a shell settings put system accelerometer_rotation "$ACCEL_BEFORE" >/dev/null 2>&1
    rm -rf "$DEBUG_OUT"
    echo "restored: density $(a shell wm density | tr -d '\r' | tr '\n' ' ')user_rotation $(a shell settings get system user_rotation | tr -d '\r') accelerometer_rotation $(a shell settings get system accelerometer_rotation | tr -d '\r')" | tee -a "$SUMMARY"
}
trap restore EXIT

flow() { # flow <step>
    lockf -k -t 1800 /tmp/gt-gradle.lock "$MAESTRO" test --udid "$DEV" --no-ansi --debug-output "$DEBUG_OUT" \
        -e "STEP=$1" -e "PLANT=$PLANT" "$FLOW" > "$OUT/maestro-$MODE-$1.log" 2>&1
    check "maestro $1" "$?" "0"
}
hold() { # hold landscape|portrait: auto-rotate on, the emulator's gravity sensor turned like a held device
    # At 720dp a rotation lock is no stand-in for this: an app start in portrait rewrites the locked rotation to 0.
    a shell settings put system accelerometer_rotation 1
    if [ "$1" = landscape ]; then a emu sensor set acceleration 9.81:0:0 > /dev/null; else a emu sensor set acceleration 0:9.81:0 > /dev/null; fi
    sleep 4
}
user_rotation() { a shell dumpsys window | tr -d '\r' | grep -o 'mUserRotationMode=[A-Z_]* mUserRotation=ROTATION_[0-9]*' | head -1; }
rotate() { # rotate <0|1>: lock the device rotation and prove the lock took effect
    # A Maestro driver left from the last flow puts back the rotation it saw when it connected at the moment
    # it dies (UiAutomation does that on disconnect), which can be seconds later. Stop it before the change.
    a shell am force-stop dev.mobile.maestro.test
    a shell am force-stop dev.mobile.maestro
    sleep 1
    a shell settings put system accelerometer_rotation 0
    a shell settings put system user_rotation "$1"
    sleep 4
    check "device rotation lock" "$(user_rotation)" "mUserRotationMode=USER_ROTATION_LOCKED mUserRotation=ROTATION_$(( $1 * 90 ))"
}
rotation() { a shell dumpsys window | grep -o 'mCurrentRotation=ROTATION_[0-9]*' | head -1; }
app_record() { # the MainActivity record of the debug package in `dumpsys activity activities`
    a shell dumpsys activity activities | awk '/\* Hist/ { f = ($0 ~ /com\.greenthumbplantcare\.debug\//) } f'
}
field() { app_record | tr -d '\r' | grep -o "$1=[A-Za-z_0-9]*" | head -1; }
shape() { # shape <png>: portrait | landscape
    local w h
    w="$(sips -g pixelWidth "$1" | awk '/pixelWidth/ {print $2}')"
    h="$(sips -g pixelHeight "$1" | awk '/pixelHeight/ {print $2}')"
    case "$w" in ''|*[!0-9]*) echo "unknown"; return ;; esac
    case "$h" in ''|*[!0-9]*) echo "unknown"; return ;; esac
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
    rotate 1
    cold_start
    check "rotation lock still on after the start" "$(user_rotation)" "mUserRotationMode=USER_ROTATION_LOCKED mUserRotation=ROTATION_90"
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

    say "== 720dp, device held in landscape: the launch recreates the Activity; the density reset puts the live Activity back to portrait =="
    hold landscape
    a shell am force-stop "$PKG"
    a logcat -b events -c
    if [ -n "${GT_PLANT_ID:-}" ]; then
        a shell am start -W -n "$ACTIVITY" --es plant_id "$GT_PLANT_ID" > /dev/null
        sleep 8
        a logcat -b events -d | grep -E 'wm_on_create_called|wm_relaunch' > "$OUT/phone-density320-deeplink-events.txt"
        check "onCreate count in the deep-link launch held in landscape" "$(creates)" "2"
        flow check-detail
        snapshot phone-density320-deeplink-landscape
    else
        say "FAIL deep link at 720dp: GT_PLANT_ID is not set, the step was skipped"
        FAILED=1
        a shell am start -W -n "$ACTIVITY" > /dev/null
        sleep 8
    fi
    check "rotation at 720dp held in landscape" "$(rotation)" "mCurrentRotation=ROTATION_90"
    a shell wm density "${DENSITY_OVERRIDE_BEFORE:-reset}"
    sleep 6
    snapshot phone-density-reset-live
    check "requested orientation after the live reset" "$(field requestedOrientation)" "requestedOrientation=SCREEN_ORIENTATION_PORTRAIT"
    check "rotation after the live reset, still held in landscape" "$(rotation)" "mCurrentRotation=ROTATION_0"
    hold portrait
    cold_start
    snapshot phone-density-reset-start
    check "requested orientation after the reset and a cold start" "$(field requestedOrientation)" "requestedOrientation=SCREEN_ORIENTATION_PORTRAIT"
}

tablet() {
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
        check "$screen app process is running" "$([ -n "$pid_before" ] && echo yes || echo no)" "yes"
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
    check "crash buffer was read" "$?" "0"
    check "crash buffer lines naming the app" "$(grep -c "$PKG" "$OUT/tablet-crash-buffer.txt")" "0"
}

"$MODE"
if [ "$FAILED" = 0 ]; then say "RESULT $MODE: all checks passed"; else say "RESULT $MODE: FAILED"; fi
exit "$FAILED"
