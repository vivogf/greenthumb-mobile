#!/bin/bash
# Side cutout check on the tablet emulator: list pane, detail pane, Add Plant form and Profile keep their
# content out of an emulated display cutout on the left and on the right edge of a landscape window.
#
#   GT_OUT=<evidence dir> [GT_PLANT="Wide Monstera"] bash maestro/tablet/cutout-check.sh
#
# The emulator's panel is landscape, and every cutout overlay sits on the panel's top edge, so in landscape the
# cutout would be at the top. The script swaps the display size (wm size 1600x2560): rotations 90 and 270 are
# then a 1280x800dp landscape window with the cutout on its left or right edge.
# Before: staging APK installed, app signed in, English UI, the account has GT_PLANT.
# The script takes /tmp/gt-gradle.lock for each adb/Maestro command itself: do NOT start it under lockf.
# Display size, density, cutout overlay and rotation settings are restored in a trap.
set -uo pipefail

DEV="emulator-5556"
OUT="${GT_OUT:?set GT_OUT to the evidence directory}"
PLANT="${GT_PLANT:-Wide Monstera}"
OVERLAY="com.android.internal.display.cutout.emulation.hole"
ADB="/Users/ray/Library/Android/sdk/platform-tools/adb"
MAESTRO="/opt/homebrew/bin/maestro"
HERE="$(cd "$(dirname "$0")" && pwd)"
DEBUG_OUT="$OUT/.maestro-debug"
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
mkdir -p "$OUT"
SUMMARY="$OUT/summary-cutout.txt"
: > "$SUMMARY"
FAILED=0

a() { lockf -k -t 1800 /tmp/gt-gradle.lock "$ADB" -s "$DEV" "$@"; }
say() { echo "$*" | tee -a "$SUMMARY"; }
fail() { say "FAIL $*"; FAILED=1; }
number_or() { case "$1" in ''|*[!0-9]*) echo "$2" ;; *) echo "$1" ;; esac; }
enabled_cutouts() { a shell cmd overlay list | tr -d '\r' | sed -n 's/^\[x\] \(com\.android\.internal\.display\.cutout\.emulation\..*\)$/\1/p'; }
override() { a shell wm "$1" | tr -d '\r' | sed -n 's/^Override [a-z]*: //p'; }
# An answer without the «Physical» line is not from wm (device offline, adb error). An override read from it
# would be empty, and restore() would then reset a real override.
wm_answers() { a shell wm "$1" | tr -d '\r' | grep -q "^Physical $1: "; }
for what in size density; do
    wm_answers "$what" || { say "ABORT: 'wm ${what}' on ${DEV} printed no «Physical ${what}» line; nothing was changed"; exit 2; }
done

ACCEL_BEFORE="$(number_or "$(a shell settings get system accelerometer_rotation | tr -d '\r')" 1)"
USER_ROT_BEFORE="$(number_or "$(a shell settings get system user_rotation | tr -d '\r')" 0)"
CUTOUTS_BEFORE="$(enabled_cutouts)"
SIZE_BEFORE="$(override size)"
DENSITY_BEFORE="$(override density)"
stop_driver() {
    # A Maestro driver that dies later puts back the rotation it saw when it connected.
    a shell am force-stop dev.mobile.maestro.test >/dev/null 2>&1
    a shell am force-stop dev.mobile.maestro >/dev/null 2>&1
    sleep 1
}
restore() {
    local o
    stop_driver
    a shell cmd overlay disable "$OVERLAY" >/dev/null 2>&1
    for o in $CUTOUTS_BEFORE; do a shell cmd overlay enable "$o" >/dev/null 2>&1; done
    if [ -n "$SIZE_BEFORE" ]; then a shell wm size "$SIZE_BEFORE"; else a shell wm size reset; fi >/dev/null 2>&1
    if [ -n "$DENSITY_BEFORE" ]; then a shell wm density "$DENSITY_BEFORE"; else a shell wm density reset; fi >/dev/null 2>&1
    a shell settings put system user_rotation "$USER_ROT_BEFORE" >/dev/null 2>&1
    a shell settings put system accelerometer_rotation "$ACCEL_BEFORE" >/dev/null 2>&1
    rm -rf "$DEBUG_OUT"
    say "restored: size override '$(override size)' (before '$SIZE_BEFORE'), density override '$(override density)' (before '$DENSITY_BEFORE'), cutout overlays '$(enabled_cutouts | tr '\n' ' ')' (before '$(echo $CUTOUTS_BEFORE)'), user_rotation $(a shell settings get system user_rotation | tr -d '\r'), accelerometer_rotation $(a shell settings get system accelerometer_rotation | tr -d '\r')"
}
trap restore EXIT

measure() { # measure <name> <cutout left px> <cutout right px>: every leaf of the app window is outside the cutout
    python3 - "$OUT/$1.xml" "$2" "$3" <<'PY' | sed "s/^/[$1] /" | tee -a "$SUMMARY"
import re, sys
import xml.etree.ElementTree as ET
path, left, right = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
bounds = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")
leaves = []
for node in ET.parse(path).getroot().iter("node"):
    match = bounds.match(node.get("bounds", ""))
    if node.get("package") != "com.greenthumbplantcare.debug" or len(node) or not match:
        continue
    l, t, r, b = map(int, match.groups())
    if r > l and b > t:
        leaves.append((l, r, node.get("text") or node.get("content-desc") or node.get("class")))
if not leaves:
    print("FAIL no app nodes in the dump")
    sys.exit(1)
first, last = min(leaves), max(leaves, key=lambda n: n[1])
inside = [n for n in leaves if n[0] < left or n[1] > right]
print(("FAIL " if inside else "PASS ") + f"{len(leaves)} leaf nodes span {first[0]}..{last[1]}px, allowed {left}..{right}px; "
      f"leftmost «{first[2]}», rightmost «{last[2]}»" + (f"; in the cutout: {inside[:5]}" if inside else ""))
sys.exit(1 if inside else 0)
PY
    [ "${PIPESTATUS[0]}" = 0 ] || FAILED=1
}

stop_driver
a shell settings put system accelerometer_rotation 0
a shell wm size 1600x2560
a shell wm density 320
a shell cmd overlay enable-exclusive --category "$OVERLAY"
for rot in 1 3; do
    stop_driver
    a shell settings put system user_rotation "$rot"
    sleep 5
    state="$(a shell dumpsys window | tr -d '\r')"
    got="$(echo "$state" | grep -o 'mCurrentRotation=ROTATION_[0-9]*' | head -1)"
    frame="$(echo "$state" | sed -n 's/.*type=displayCutout frame=\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\] visible=true.*sideHint=\([A-Z]*\).*/\1 \2 \3 \4 \5/p' | head -1)"
    read -r fl ft fr fb side <<< "${frame:-0 0 0 0 NONE}"
    size="$(a shell wm size | tr -d '\r' | sed -n 's/^Override size: //p')"
    say "== user_rotation $rot: $got, override size $size, cutout frame [$fl,$ft][$fr,$fb] side $side =="
    case "$side" in
        LEFT) lo="$fr"; hi=2560 ;;
        RIGHT) lo=0; hi="$fl" ;;
        *) fail "rotation $rot: no side cutout (side '$side')"; continue ;;
    esac
    [ $(( fb - ft )) -gt $(( fr - fl )) ] && [ $(( fr - fl )) -gt 0 ] || { fail "rotation $rot: the cutout is not a strip on a side"; continue; }
    for stage in detail addplant profile; do
        stop_driver
        if ! lockf -k -t 1800 /tmp/gt-gradle.lock "$MAESTRO" test --udid "$DEV" --no-ansi --debug-output "$DEBUG_OUT" \
            -e "STEP=$stage" -e "PLANT=$PLANT" -e "TEXT=" "$HERE/wide-layout.yaml" > "$OUT/maestro-cutout-$side-$stage.log" 2>&1; then
            fail "maestro $stage ($side)"; continue
        fi
        now="$(a shell dumpsys window | tr -d '\r' | grep -o 'mCurrentRotation=ROTATION_[0-9]*' | head -1)"
        [ "$now" = "$got" ] || { fail "$stage: rotation changed to $now"; continue; }
        name="cutout-$(echo "$side" | tr 'A-Z' 'a-z')-$stage"
        a exec-out screencap -p > "$OUT/$name.png"
        # Without the rm a failed dump would leave the last stage's file to be measured under this name.
        a shell rm -f /sdcard/gt-cutout.xml
        a shell uiautomator dump /sdcard/gt-cutout.xml > /dev/null 2>&1
        a exec-out cat /sdcard/gt-cutout.xml > "$OUT/$name.xml" 2>/dev/null
        grep -q '<node' "$OUT/$name.xml" || { fail "$stage ($side): no UI dump"; continue; }
        measure "$name" "$lo" "$hi"
    done
done
if [ "$FAILED" = 0 ]; then say "RESULT cutout: all checks passed"; else say "RESULT cutout: FAILED"; fi
exit "$FAILED"
