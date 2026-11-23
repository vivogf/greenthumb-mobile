#!/bin/bash
# Export and import across tablet rotations on emulator-5556 (VAL-TAB-024).
#
#   GT_OUT=<evidence dir> bash maestro/tablet/data-transfer-rotation-check.sh export|import rotate|plain <label>
#
# rotate  turns the tablet during progress (the proxy delay keeps it on screen), with the Back question open, on the result, and with the system
#         share sheet and file dialog open; plain is the same run without a rotation, for comparison.
# The app must reach staging through a logging proxy (GT_PROXY_LOG, one line per request on arrival:
# "<time> <METHOD> <path> body=<hash>") that waits the seconds written in GT_DELAY_FILE before it forwards a
# request; the script writes GT_DELAY (default 3) there while a run is in progress and 0 otherwise.
# import needs GT_FILE=<name of the export archive in the tablet's Downloads>.
#
# Before the run: staging APK built for the proxy URL, app signed in, English.
# The script takes /tmp/gt-gradle.lock for each adb/Maestro command itself: do NOT start it under lockf.
# The rotation settings it changes are restored in a trap.
set -uo pipefail

KIND="${1:-}"; MODE="${2:-}"; LABEL="${3:-}"
case "$KIND/$MODE" in
    export/rotate|export/plain|import/rotate|import/plain) ;;
    *) echo "usage: GT_OUT=<dir> $0 export|import rotate|plain <label>" >&2; exit 2 ;;
esac
[ -n "$LABEL" ] || { echo "label is missing" >&2; exit 2; }
DEV="emulator-5556"
OUT="${GT_OUT:?set GT_OUT to the evidence directory}"
PLOG="${GT_PROXY_LOG:-/tmp/gt-09/dtr/proxy.log}"
DELAY_FILE="${GT_DELAY_FILE:-/tmp/gt-09/dtr/delay}"
DELAY="${GT_DELAY:-3}"
FILE="${GT_FILE:-}"
PKG="com.greenthumbplantcare.debug"
ADB="/Users/ray/Library/Android/sdk/platform-tools/adb"
MAESTRO="/opt/homebrew/bin/maestro"
HERE="$(cd "$(dirname "$0")" && pwd)"
FLOW="$HERE/data-transfer-rotation.yaml"
DEBUG_OUT="$OUT/.maestro-debug"
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
mkdir -p "$OUT"
[ -f "$PLOG" ] || { echo "no proxy log at $PLOG" >&2; exit 2; }
if [ "$KIND" = import ] && [ -z "$FILE" ]; then echo "set GT_FILE" >&2; exit 2; fi
P="$LABEL"
SUMMARY="$OUT/$P-summary.txt"
: > "$SUMMARY"
FAILED=0

a() { lockf -k -t 1800 /tmp/gt-gradle.lock "$ADB" -s "$DEV" "$@"; }
say() { echo "$*" | tee -a "$SUMMARY"; }
check() { # check <name> <actual> <expected>
    if [ "$2" = "$3" ]; then say "PASS $1: $2"; else say "FAIL $1: got '$2', expected '$3'"; FAILED=1; fi
}
number_or() { case "$1" in ''|*[!0-9]*) echo "$2" ;; *) echo "$1" ;; esac; }
ACCEL_BEFORE="$(number_or "$(a shell settings get system accelerometer_rotation | tr -d '\r')" 1)"
USER_ROT_BEFORE="$(number_or "$(a shell settings get system user_rotation | tr -d '\r')" 0)"
stop_driver() {
    # A Maestro driver left from the last flow puts back the rotation it saw when it connected at the moment
    # it dies, which can be seconds later. Stop it before a rotation or a UI dump.
    a shell am force-stop dev.mobile.maestro.test >/dev/null 2>&1
    a shell am force-stop dev.mobile.maestro >/dev/null 2>&1
    sleep 1
}
restore() {
    echo 0 > "$DELAY_FILE"
    stop_driver
    a shell settings put system user_rotation "$USER_ROT_BEFORE" >/dev/null 2>&1
    # Auto-rotate switched on while the display still turns back is switched off again by the system.
    sleep 3
    a shell settings put system accelerometer_rotation "$ACCEL_BEFORE" >/dev/null 2>&1
    rm -rf "$DEBUG_OUT"
    say "restored: user_rotation $(a shell settings get system user_rotation | tr -d '\r') accelerometer_rotation $(a shell settings get system accelerometer_rotation | tr -d '\r')"
}
trap restore EXIT

flow() { # flow <step>
    lockf -k -t 1800 /tmp/gt-gradle.lock "$MAESTRO" test --udid "$DEV" --no-ansi --debug-output "$DEBUG_OUT" \
        -e "STEP=$1" -e "FILE=$FILE" "$FLOW" > "$OUT/$P-maestro-$1.log" 2>&1
    check "maestro $1" "$?" "0"
}
rotation() { a shell dumpsys window | grep -o 'mCurrentRotation=ROTATION_[0-9]*' | head -1; }
creates() { a logcat -b events -d | grep -c 'wm_on_create_called.*com.greenthumbplantcare.MainActivity'; }
pid() { a shell pidof "$PKG" | tr -d '\r'; }
# A cold start inside the run would add its own onCreate and its dashboard GET /api/plants to the counts.
[ -n "$(pid)" ] || { echo "the app is not running: open it and sign in first" >&2; exit 2; }
CREATES=0
ROTATIONS=0
turn() { # turn <0|1> [covered]: rotate the device; the Activity must be created again in the same process
    # "covered": a system screen is on top, so the app's Activity may be created again only on return.
    local before_pid
    before_pid="$(pid)"
    stop_driver
    if [ "$MODE" = plain ]; then return; fi
    a shell settings put system accelerometer_rotation 0
    a shell settings put system user_rotation "$1"
    sleep 4
    ROTATIONS=$(( ROTATIONS + 1 ))
    check "rotation $ROTATIONS (dumpsys window)" "$(rotation)" "mCurrentRotation=ROTATION_$(( $1 * 90 ))"
    check "rotation $ROTATIONS same process" "$(pid)" "$before_pid"
    if [ "${2:-}" != covered ]; then recreated; fi
}
recreated() { # every rotation so far created MainActivity once more
    local now
    now="$(creates)"
    check "MainActivity created again after each rotation ($ROTATIONS)" "$(( now - CREATES ))" "$ROTATIONS"
}
shot() { a exec-out screencap -p > "$OUT/$P-$1.png"; }
texts() { # texts <name>: the texts on screen, one per line, into $OUT/$P-<name>.texts.txt
    stop_driver
    a exec-out uiautomator dump /dev/tty > "$OUT/$P-$1.xml" 2>/dev/null
    python3 - "$OUT/$P-$1.xml" > "$OUT/$P-$1.texts.txt" <<'PY'
import re, sys, html
raw = open(sys.argv[1], encoding="utf-8", errors="replace").read()
for t in re.findall(r'\btext="([^"]*)"', raw):
    if t: print(html.unescape(t))
PY
}
line() { grep -E "$2" "$OUT/$P-$1.texts.txt" | tr '\n' '|'; } # line <name> <regex>
mark() { wc -l < "$PLOG" | tr -d ' '; }
since() { tail -n "+$(( $1 + 1 ))" "$PLOG"; }
requests() { # requests <mark> <egrep> <name>: "<METHOD> <path> body=<hash>" lines since the mark
    since "$1" | cut -d' ' -f2- | grep -E "$2" > "$OUT/$P-$3.txt"
}
repeats() { sort "$OUT/$P-$1.txt" | uniq -d | wc -l | tr -d ' '; }

run_export() {
    local m0 name saved cache_sum saved_sum count_ready
    a shell "rm -f /sdcard/Download/.gt-dtr-stamp; touch /sdcard/Download/.gt-dtr-stamp"
    echo "$DELAY" > "$DELAY_FILE"
    m0="$(mark)"
    flow export-start
    if [ "$MODE" = rotate ]; then
        turn 1
        flow export-progress
        shot export-progress-rot90
        flow export-ask
        shot export-ask-rot90
        turn 0
        shot export-ask-rot0
        flow export-keep
        flow export-progress
    fi
    echo 0 > "$DELAY_FILE"
    flow export-ready
    shot export-ready
    texts export-ready
    # The export reads the plant list, each plant's journal pages and photo lists, and each photo file.
    requests "$m0" '^GET /api/(plants|photos|export)' export-requests
    count_ready="$(wc -l < "$OUT/$P-export-requests.txt" | tr -d ' ')"
    say "INFO export GET requests until Ready: $count_ready"
    check "export requests sent more than once" "$(repeats export-requests)" "0"
    turn 1
    flow export-ready
    texts export-ready-turned
    check "ready line after the rotation" "$(line export-ready-turned '^The file is ready')" "$(line export-ready '^The file is ready')"
    flow export-share
    shot export-share-sheet
    turn 0 covered
    shot export-share-sheet-turned
    flow export-share-back
    recreated
    flow export-save-open
    shot export-save-dialog
    turn 1 covered
    shot export-save-dialog-turned
    flow export-save-confirm
    recreated
    shot export-saved
    requests "$m0" '^GET /api/(plants|photos|export)' export-requests-end
    check "export requests after Ready (share, save, rotations)" "$(( $(wc -l < "$OUT/$P-export-requests-end.txt" | tr -d ' ') - count_ready ))" "0"
    name="$(a shell run-as "$PKG" ls cache/gt-export | tr -d '\r' | head -1)"
    cache_sum="$(a exec-out run-as "$PKG" cat "cache/gt-export/$name" | shasum -a 256 | cut -d' ' -f1)"
    saved="$(a shell "find /sdcard/Download /sdcard/Documents -name 'greenthumb-export*.zip' -newer /sdcard/Download/.gt-dtr-stamp" | tr -d '\r' | head -1)"
    say "INFO archive in the app cache: $name; saved document: $saved"
    check "a saved document exists" "$([ -n "$saved" ] && echo yes || echo no)" "yes"
    saved_sum="$(a exec-out "cat '$saved'" | shasum -a 256 | cut -d' ' -f1)"
    say "INFO sha256 cache $cache_sum"
    check "saved file sha256 equals the archive" "$saved_sum" "$cache_sum"
    a shell "rm -f /sdcard/Download/.gt-dtr-stamp"
    flow export-close
}

run_import() {
    local m0 posts
    echo 0 > "$DELAY_FILE"
    m0="$(mark)"
    flow import-open
    shot import-dialog
    turn 1 covered
    shot import-dialog-turned
    flow import-pick
    flow import-preview
    recreated
    shot import-preview
    texts import-preview
    turn 0
    flow import-preview
    texts import-preview-turned
    check "preview after the rotation" "$(line import-preview-turned '^The file holds')" "$(line import-preview '^The file holds')"
    requests "$m0" ' /api/import' import-requests-preview
    check "import requests before Import is tapped" "$(wc -l < "$OUT/$P-import-requests-preview.txt" | tr -d ' ')" "0"
    echo "$DELAY" > "$DELAY_FILE"
    flow import-start
    if [ "$MODE" = rotate ]; then
        turn 1
        flow import-progress
        shot import-progress-rot90
        flow import-ask
        shot import-ask-rot90
        turn 0
        shot import-ask-rot0
        flow import-keep
        flow import-progress
    fi
    echo 0 > "$DELAY_FILE"
    flow import-summary
    shot import-summary
    texts import-summary
    turn 1
    flow import-summary
    shot import-summary-turned
    texts import-summary-turned
    check "summary after the rotation" "$(line import-summary-turned '^(Import finished|Not everything|Plants:|Journal entries:|Photos:)')" "$(line import-summary '^(Import finished|Not everything|Plants:|Journal entries:|Photos:)')"
    say "INFO summary: $(line import-summary '^(Import finished|Not everything|Plants:|Journal entries:|Photos:)')"
    turn 0
    flow import-summary
    requests "$m0" '^POST /api/import' import-requests
    posts="$(wc -l < "$OUT/$P-import-requests.txt" | tr -d ' ')"
    say "INFO import POST requests: $posts ($(grep -c '^POST /api/import/photos' "$OUT/$P-import-requests.txt") photo uploads)"
    check "import requests sent more than once (same path and body)" "$(repeats import-requests)" "0"
    flow import-done
    requests "$m0" '^POST /api/import' import-requests-end
    check "import requests after the summary" "$(( $(wc -l < "$OUT/$P-import-requests-end.txt" | tr -d ' ') - posts ))" "0"
}

a logcat -b crash -c
a logcat -b events -c
stop_driver
a shell settings put system accelerometer_rotation 0
a shell settings put system user_rotation 0
sleep 4
check "start rotation" "$(rotation)" "mCurrentRotation=ROTATION_0"
CREATES="$(creates)"
"run_$KIND"
a logcat -b crash -d > "$OUT/$P-crash-buffer.txt"
check "crash buffer lines naming the app" "$(grep -c "$PKG" "$OUT/$P-crash-buffer.txt")" "0"
if [ "$FAILED" = 0 ]; then say "RESULT $KIND $MODE: all checks passed"; else say "RESULT $KIND $MODE: FAILED"; fi
exit "$FAILED"
