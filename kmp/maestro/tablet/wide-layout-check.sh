#!/bin/bash
# Wide-window layout checks on the tablet emulator (VAL-TAB-015, 016, 017, 020).
#
#   GT_OUT=<evidence dir> [GT_LANG=en|ru] [GT_PLANT="Wide Monstera"] [GT_DUE_PLANT="Wide Fern"] \
#     bash maestro/tablet/wide-layout-check.sh pages|keyboard|signed-out
#
# pages       every signed-in screen in landscape and portrait: screenshot, `uiautomator dump`, measured bounds
#             (readable column, grid cells, cards, detail header). GT_LANG=ru switches the app language first
#             and back to English at the end.
# keyboard    landscape, keyboard open: the typed text and its save button are above the keyboard (both save
#             controls of the name and place sheet, each at full height); the text is still there after a
#             rotation to portrait with the keyboard open.
# signed-out  CLEARS THE APP DATA. Login choice, create and key entry in both rotations, and the key field's
#             keyboard check. Sign in again afterwards (tablet/two-pane-signin.yaml).
#
# Before `pages` and `keyboard`: staging APK installed, app signed in, the account has GT_PLANT (with a photo,
# not due) and GT_DUE_PLANT (due today or overdue, for the postpone sheet).
# The script takes /tmp/gt-gradle.lock for each adb/Maestro command itself: do NOT start it under lockf.
# The rotation settings it changes are restored in a trap. A screenshot is evidence for the eye (clipped text,
# overlaps); the PASS/FAIL lines come from the dump bounds only.
set -uo pipefail

MODE="${1:-}"
case "$MODE" in
    pages|keyboard|signed-out) ;;
    *) echo "usage: GT_OUT=<dir> $0 pages|keyboard|signed-out" >&2; exit 2 ;;
esac
DEV="emulator-5556"
OUT="${GT_OUT:?set GT_OUT to the evidence directory}"
LANG_TAG="${GT_LANG:-en}"
PLANT="${GT_PLANT:-Wide Monstera}"
DUE_PLANT="${GT_DUE_PLANT:-Wide Fern}"
ADB="/Users/ray/Library/Android/sdk/platform-tools/adb"
MAESTRO="/opt/homebrew/bin/maestro"
HERE="$(cd "$(dirname "$0")" && pwd)"
FLOW="$HERE/wide-layout.yaml"
DEBUG_OUT="$OUT/.maestro-debug"
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
mkdir -p "$OUT"
SUMMARY="$OUT/summary-$MODE-$LANG_TAG.txt"
: > "$SUMMARY"
FAILED=0

a() { lockf -k -t 1800 /tmp/gt-gradle.lock "$ADB" -s "$DEV" "$@"; }
say() { echo "$*" | tee -a "$SUMMARY"; }
fail() { say "FAIL $*"; FAILED=1; }

number_or() { case "$1" in ''|*[!0-9]*) echo "$2" ;; *) echo "$1" ;; esac; }
ACCEL_BEFORE="$(number_or "$(a shell settings get system accelerometer_rotation | tr -d '\r')" 1)"
USER_ROT_BEFORE="$(number_or "$(a shell settings get system user_rotation | tr -d '\r')" 0)"
stop_driver() {
    # A Maestro driver that dies later puts back the rotation it saw when it connected.
    a shell am force-stop dev.mobile.maestro.test >/dev/null 2>&1
    a shell am force-stop dev.mobile.maestro >/dev/null 2>&1
    sleep 1
}
restore() {
    stop_driver
    a shell settings put system user_rotation "$USER_ROT_BEFORE" >/dev/null 2>&1
    a shell settings put system accelerometer_rotation "$ACCEL_BEFORE" >/dev/null 2>&1
    rm -rf "$DEBUG_OUT"
    echo "restored: user_rotation $(a shell settings get system user_rotation | tr -d '\r') accelerometer_rotation $(a shell settings get system accelerometer_rotation | tr -d '\r')" | tee -a "$SUMMARY"
}
trap restore EXIT

rotate() { # rotate <0|1>: 0 = landscape, 1 = portrait on this tablet
    stop_driver
    a shell settings put system accelerometer_rotation 0
    a shell settings put system user_rotation "$1"
    sleep 4
    local got
    got="$(a shell dumpsys window | grep -o 'mCurrentRotation=ROTATION_[0-9]*' | head -1)"
    [ "$got" = "mCurrentRotation=ROTATION_$(( $1 * 90 ))" ] || fail "rotation: got '$got' for user_rotation $1"
}
flow() { # flow <step> <plant> [text]
    lockf -k -t 1800 /tmp/gt-gradle.lock "$MAESTRO" test --udid "$DEV" --no-ansi --debug-output "$DEBUG_OUT" \
        -e "STEP=$1" -e "PLANT=$2" -e "TEXT=${3:-}" "$FLOW" > "$OUT/maestro-$LANG_TAG-$1.log" 2>&1
    local rc=$?
    [ "$rc" = 0 ] || fail "maestro $1: exit $rc"
    return "$rc"
}
snapshot() { # snapshot <name>: screenshot + UI dump into $OUT
    a exec-out screencap -p > "$OUT/$1.png"
    # Without the rm a failed dump would leave the last stage's file to be measured under this name.
    a shell rm -f /sdcard/gt-wide.xml
    a shell uiautomator dump /sdcard/gt-wide.xml > /dev/null 2>&1
    a exec-out cat /sdcard/gt-wide.xml > "$OUT/$1.xml" 2>/dev/null
    grep -q '<node' "$OUT/$1.xml" || { fail "$1: no UI dump"; return 1; }
}
ime_top() { a shell dumpsys window | tr -d '\r' | sed -n 's/.*InsetsSource id=[0-9]* type=ime frame=\[0,\([0-9]*\)\].*visible=true.*/\1/p' | head -1; }
measure() { # measure <kind> <name> [more args]: PASS/FAIL lines from the dump
    local kind="$1" name="$2"; shift 2
    local lines
    lines="$(python3 "$HERE/wide-layout-measure.py" "$kind" "$OUT/$name.xml" "$@" 2>&1)" || FAILED=1
    echo "$lines" | sed "s/^/[$name] /" | tee -a "$SUMMARY"
}
orientation_name() { if [ "$1" = 0 ]; then echo landscape; else echo portrait; fi; }

pages() {
    local rot o stage name kind plant
    if [ "$LANG_TAG" = ru ]; then rotate 0; flow lang-ru "$PLANT"; fi
    for rot in 0 1; do
        o="$(orientation_name "$rot")"
        say "== $LANG_TAG $o =="
        for stage in list card grid detail postpone addplant addplant-more profile progress key-qr delete-account export; do
            rotate "$rot"
            plant="$PLANT"; [ "$stage" = postpone ] && plant="$DUE_PLANT"
            flow "$stage" "$plant" || continue
            name="$LANG_TAG-$o-$stage"
            snapshot "$name"
            case "$stage" in
                list) kind=none ;;
                card|grid|detail) kind="$stage" ;;
                export|postpone) kind=dialog ;;
                *) kind=readable ;;
            esac
            [ "$kind" = none ] || measure "$kind" "$name"
        done
    done
    if [ "$LANG_TAG" = ru ]; then rotate 0; flow lang-en "$PLANT"; fi
}

keyboard_case() { # keyboard_case <stage> <plant> <text> <save regex or ''> [number of save controls, all whole]
    local stage="$1" text="$3" top
    rotate 0
    flow "$stage" "$2" "$text" || return
    top="$(ime_top)"
    snapshot "$LANG_TAG-keyboard-$stage"
    if [ -z "$top" ]; then fail "$stage: the keyboard is not shown"; return; fi
    measure keyboard "$LANG_TAG-keyboard-$stage" "$top" "$text" "$4" ${5:+"$5"}
    rotate 1
    snapshot "$LANG_TAG-keyboard-$stage-rotated"
    # A taller window lays the page out again, so the field can be below the fold: scroll the page to it.
    local scrolls=0 size w h
    size="$(a shell wm size | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\)$/\1 \2/p' | tail -1)"
    w="${size% *}"; h="${size#* }"
    while [ "$scrolls" -lt 8 ] && ! grep -q "text=\"[^\"]*$text" "$OUT/$LANG_TAG-keyboard-$stage-rotated.xml"; do
        a shell input swipe $(( h * 3 / 4 )) $(( w * 3 / 4 )) $(( h * 3 / 4 )) $(( w * 3 / 8 )) 400
        sleep 1
        scrolls=$(( scrolls + 1 ))
        snapshot "$LANG_TAG-keyboard-$stage-rotated"
    done
    [ "$scrolls" = 0 ] || say "[$stage] note: scrolled the page $scrolls time(s) after the rotation"
    measure kept "$LANG_TAG-keyboard-$stage-rotated" "$text"
    [ -n "$(ime_top)" ] && say "[$stage] keyboard still open after the rotation" || say "[$stage] note: the keyboard closed on rotation"
}

keyboard() {
    say "== keyboard, landscape =="
    keyboard_case search "$PLANT" "onst" ""
    keyboard_case detail-note "$PLANT" "Typednote" "Add note|Сохранить заметку"
    # The sheet has two: the tick in its header and the button under the fields.
    keyboard_case nameplace "$PLANT" "Typedname" "Save|Сохранить" 2
    keyboard_case addplant-name "$PLANT" "Typedplant" "Add|Добавить"
    keyboard_case addplant-notes "$PLANT" "Typednotes" "Add|Добавить"
}

signed_out() {
    local rot o stage
    for rot in 0 1; do
        o="$(orientation_name "$rot")"
        say "== signed out, $o =="
        for stage in login-choose login-create; do
            rotate "$rot"
            flow "$stage" "" || continue
            snapshot "$LANG_TAG-$o-$stage"
            measure readable "$LANG_TAG-$o-$stage"
        done
        rotate "$rot"
        # Not a key: the field is only measured, nothing is submitted.
        if flow login-key "" "abcd-1234"; then
            a shell input keyevent 111 # Escape hides the keyboard without the Back action
            sleep 2
            snapshot "$LANG_TAG-$o-login-key"
            measure readable "$LANG_TAG-$o-login-key"
        fi
    done
    say "== keyboard, landscape: login key field =="
    keyboard_case login-key "" "abcd-1234" "Sign In|Войти"
}

case "$MODE" in
    pages) pages ;;
    keyboard) keyboard ;;
    signed-out) signed_out ;;
esac
if [ "$FAILED" = 0 ]; then say "RESULT $MODE $LANG_TAG: all checks passed"; else say "RESULT $MODE $LANG_TAG: FAILED"; fi
exit "$FAILED"
