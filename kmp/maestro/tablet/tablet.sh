#!/bin/bash
# Tablet wrapper for emulator-5556 (VAL-TAB-022). See README.md in this directory.
#
#   tablet.sh on [landscape|portrait]      fix the rotation (default landscape); remembers the settings it found
#   tablet.sh off                          put the remembered settings back
#   tablet.sh with landscape|portrait <command…>   fix the rotation, run the command, put the settings back
#   tablet.sh signin <key file> [fresh|switch]     sign in through render-smoke.sh (the key is never printed)
#   GT_OUT=<dir> GT_KEY_FILE=<key file> GT_PLANT=<name> [GT_PLANT_ID=<id>] [GT_DELETE_PLANT=<name>] tablet.sh core
#       two panes, a rotation keeps the selection, Back clears it, a deep link selects (needs GT_PLANT_ID),
#       deleting the selected plant clears the pane (needs GT_DELETE_PLANT, a plant that may be deleted)
#
# The script takes /tmp/gt-gradle.lock for each adb/Maestro command itself: do NOT start it under lockf.
# `with` and `core` restore the rotation settings in a trap; this tablet is never resized, so there is no
# `wm size` or `wm density` to reset here (orientation-check.sh and cutout-check.sh reset their own).
set -uo pipefail

DEV="emulator-5556"
PKG="com.greenthumbplantcare.debug"
ACTIVITY="$PKG/com.greenthumbplantcare.MainActivity"
ADB="/Users/ray/Library/Android/sdk/platform-tools/adb"
MAESTRO="/opt/homebrew/bin/maestro"
HERE="$(cd "$(dirname "$0")" && pwd)"
STATE="/tmp/gt-tablet-rotation.state"
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home

a() { lockf -k -t 1800 /tmp/gt-gradle.lock "$ADB" -s "$DEV" "$@"; }
number_or() { case "$1" in ''|*[!0-9]*) echo "$2" ;; *) echo "$1" ;; esac; } # `settings get` prints "null" for an unset key
stop_driver() {
    # A Maestro driver that dies later puts back the rotation it saw when it connected.
    a shell am force-stop dev.mobile.maestro.test >/dev/null 2>&1
    a shell am force-stop dev.mobile.maestro >/dev/null 2>&1
    sleep 1
}
rotation_now() { a shell dumpsys window | grep -o 'mCurrentRotation=ROTATION_[0-9]*' | head -1 | sed 's/.*ROTATION_//'; }
remember() { # keeps the first settings seen, so `on` twice still restores the original ones
    [ -f "$STATE" ] && return 0
    echo "$(number_or "$(a shell settings get system accelerometer_rotation | tr -d '\r')" 1) $(number_or "$(a shell settings get system user_rotation | tr -d '\r')" 0)" > "$STATE"
}
turn() { # turn landscape|portrait: this tablet is landscape at rotation 0
    local want
    case "$1" in
        landscape) want=0 ;;
        portrait) want=1 ;;
        *) echo "rotation must be landscape or portrait, got '$1'" >&2; return 2 ;;
    esac
    stop_driver
    a shell settings put system accelerometer_rotation 0
    a shell settings put system user_rotation "$want"
    sleep 4
    local got; got="$(rotation_now)"
    if [ "$got" != "$(( want * 90 ))" ]; then echo "FAIL rotation is $got, wanted $(( want * 90 )) ($1)" >&2; return 1; fi
    echo "rotation $1 (ROTATION_$got)"
}
restore() {
    [ -f "$STATE" ] || { echo "nothing to restore"; return 0; }
    local accel rot
    read -r accel rot < "$STATE"
    stop_driver
    a shell settings put system user_rotation "$rot" >/dev/null 2>&1
    # Auto-rotate switched on while the display still turns back is switched off again by the system.
    sleep 3
    a shell settings put system accelerometer_rotation "$accel" >/dev/null 2>&1
    sleep 1
    if [ "$(a shell settings get system accelerometer_rotation | tr -d '\r')" != "$accel" ]; then
        echo "FAIL accelerometer_rotation did not go back to $accel; $STATE is kept, run '$0 off' again" >&2
        return 1
    fi
    rm -f "$STATE"
    echo "restored: user_rotation $(a shell settings get system user_rotation | tr -d '\r') accelerometer_rotation $(a shell settings get system accelerometer_rotation | tr -d '\r')"
}
signin() { # signin <key file> [fresh|switch]
    [ -r "${1:-}" ] || { echo "usage: $0 signin <key file> [fresh|switch]" >&2; return 2; }
    GT_FLOW=tablet/two-pane-signin.yaml GT_STEP="${2:-fresh}" GT_KEY_FILE="$1" GT_DEVICE="$DEV" \
        lockf -k -t 1800 /tmp/gt-gradle.lock bash "$HERE/../render-smoke.sh" run
}

core() {
    local out="${GT_OUT:?set GT_OUT to the evidence directory}" key="${GT_KEY_FILE:?set GT_KEY_FILE}" plant="${GT_PLANT:?set GT_PLANT}"
    local failed=0
    # Not local: the EXIT trap below runs after this function has returned.
    CORE_OUT="$out"; summary="$out/summary-core.txt"
    mkdir -p "$out"; : > "$summary"
    say() { echo "$*" | tee -a "$summary"; }
    check() { if [ "$2" = "$3" ]; then say "PASS $1: $2"; else say "FAIL $1: got '$2', expected '$3'"; failed=1; fi; }
    flow() { # flow <step> <log name> [plant]: screenshots land in $out/<log name>/
        mkdir -p "$out/$2"
        ( cd "$out/$2" && lockf -k -t 1800 /tmp/gt-gradle.lock "$MAESTRO" test --udid "$DEV" --no-ansi --debug-output "$out/.maestro-debug" \
            -e "STEP=$1" -e "PLANT=${3:-$plant}" "$HERE/two-pane.yaml" > maestro.log 2>&1 )
        check "maestro $1 ($2)" "$?" "0"
    }
    pid() { a shell pidof "$PKG" | tr -d '\r'; }
    rotate_to() { # a rotation that did not happen is a failed check, not a line on stderr
        turn "$1" 2>&1 | tee -a "$summary"
        check "rotation $1" "${PIPESTATUS[0]}" "0"
    }
    remember
    trap 'restore | tee -a "$CORE_OUT/summary-core.txt"; rm -rf "$CORE_OUT/.maestro-debug"' EXIT

    say "== sign in =="
    rotate_to landscape
    signin "$key" fresh > "$out/signin.log" 2>&1
    check "sign in" "$?" "0"

    say "== two panes =="
    flow start 01-landscape-start
    flow select 02-landscape-select

    say "== a rotation keeps the selection =="
    local pid_before; pid_before="$(pid)"
    rotate_to portrait
    flow selected 03-portrait-selected
    rotate_to landscape
    flow selected 04-landscape-selected
    check "same app process across the rotations" "$(pid)" "$pid_before"

    say "== Back clears the selection =="
    flow back 05-back

    say "== a deep link selects the plant =="
    if [ -n "${GT_PLANT_ID:-}" ]; then
        a shell am start -W -n "$ACTIVITY" --es plant_id "$GT_PLANT_ID" > /dev/null
        flow selected 06-deeplink-warm
        a shell am force-stop "$PKG"
        a shell am start -W -n "$ACTIVITY" --es plant_id "$GT_PLANT_ID" > /dev/null
        flow selected 07-deeplink-cold
        flow back 08-deeplink-back
    else
        say "SKIP deep link: GT_PLANT_ID is not set"
    fi

    say "== deleting the selected plant clears the pane =="
    if [ -n "${GT_DELETE_PLANT:-}" ]; then
        flow start 09-start
        flow select 10-select-to-delete "$GT_DELETE_PLANT"
        flow delete 11-delete "$GT_DELETE_PLANT"
    else
        say "SKIP delete: GT_DELETE_PLANT is not set"
    fi

    a logcat -b crash -d > "$out/crash-buffer.txt"
    check "crash buffer lines naming the app" "$(grep -c "$PKG" "$out/crash-buffer.txt")" "0"
    if [ "$failed" = 0 ]; then say "RESULT core: all checks passed"; else say "RESULT core: FAILED"; fi
    return "$failed"
}

case "${1:-}" in
    on)
        remember
        turn "${2:-landscape}"
        ;;
    off)
        restore
        ;;
    with)
        [ $# -ge 3 ] || { echo "usage: $0 with landscape|portrait <command…>" >&2; exit 2; }
        remember
        trap restore EXIT
        turn "$2" || exit 1
        shift 2
        "$@"
        ;;
    signin)
        signin "${2:-}" "${3:-fresh}"
        ;;
    core)
        core
        ;;
    *)
        sed -n '2,11p' "$0" | sed 's/^# \{0,1\}//' >&2
        exit 2
        ;;
esac
