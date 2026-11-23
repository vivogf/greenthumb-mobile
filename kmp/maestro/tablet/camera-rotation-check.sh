#!/bin/bash
# Smart camera across tablet rotations on emulator-5556 (VAL-TAB-018, VAL-TAB-019).
#
#   GT_OUT=<evidence dir> [GT_IDENTIFY=1] [GT_GALLERY=1] bash maestro/tablet/camera-rotation-check.sh
#
# Always: the viewfinder in landscape (controls at the side of the frame) and in portrait (controls under it),
# the frame turning with the window; a shot taken in landscape has the shape of the frame, is shown in that
# shape, and is still the same file after two rotations; leaving the camera deletes it.
# The frame is 4:3 in landscape on a tablet whose sensor lies along the long side of the screen. The emulator's
# sensor is mounted like a phone's (orientation 90 on a landscape-natural display), so there the upright frame
# is 3:4 in landscape and 4:3 in portrait.
# GT_IDENTIFY=1 adds ONE PAID Pl@ntNet call (staging must run with the owner keys): «Identify species», a
# rotation while the call runs, the answer on screen, exactly one POST /api/species/identify. For that part
# the app must reach staging through a logging proxy (GT_PROXY_LOG, one line per request on arrival:
# "<time> <METHOD> <path> ...") that waits the seconds written in GT_DELAY_FILE before it forwards a request;
# the script writes GT_DELAY (default 20) there for the call and 0 otherwise.
# GT_GALLERY=1 adds the gallery pick: «Choose from gallery», a rotation while the system photo picker is open
# (the activity is created again under it), the first photo of the picker, the after-shot screen with it and
# no second picker. The tablet's gallery must hold at least one photo. Nothing is sent.
#
# Before the run: staging APK installed, app signed in, English, camera permission may be asked.
# The script takes /tmp/gt-gradle.lock for each adb/Maestro command itself: do NOT start it under lockf.
# The rotation settings it changes are restored in a trap.
set -uo pipefail

DEV="emulator-5556"
OUT="${GT_OUT:?set GT_OUT to the evidence directory}"
IDENTIFY="${GT_IDENTIFY:-0}"
GALLERY="${GT_GALLERY:-0}"
PLOG="${GT_PROXY_LOG:-/tmp/gt-09/dtr/proxy.log}"
DELAY_FILE="${GT_DELAY_FILE:-/tmp/gt-09/dtr/delay}"
DELAY="${GT_DELAY:-20}"
PKG="com.greenthumbplantcare.debug"
ADB="/Users/ray/Library/Android/sdk/platform-tools/adb"
MAESTRO="/opt/homebrew/bin/maestro"
HERE="$(cd "$(dirname "$0")" && pwd)"
FLOW="$HERE/camera-rotation.yaml"
DEBUG_OUT="$OUT/.maestro-debug"
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
mkdir -p "$OUT"
if [ "$IDENTIFY" = 1 ] && [ ! -f "$PLOG" ]; then echo "GT_IDENTIFY=1 needs the proxy log at $PLOG" >&2; exit 2; fi
SUMMARY="$OUT/summary-camera.txt"
: > "$SUMMARY"
FAILED=0

a() { lockf -k -t 1800 /tmp/gt-gradle.lock "$ADB" -s "$DEV" "$@"; }
say() { echo "$*" | tee -a "$SUMMARY"; }
fail() { say "FAIL $*"; FAILED=1; }
check() { # check <name> <actual> <expected>
    if [ "$2" = "$3" ]; then say "PASS $1: $2"; else say "FAIL $1: got '$2', expected '$3'"; FAILED=1; fi
}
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
    [ "$IDENTIFY" = 1 ] && echo 0 > "$DELAY_FILE"
    stop_driver
    a shell settings put system user_rotation "$USER_ROT_BEFORE" >/dev/null 2>&1
    # Auto-rotate switched on while the display still turns back is switched off again by the system.
    sleep 3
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
    check "rotation after user_rotation $1" "$(a shell dumpsys window | grep -o 'mCurrentRotation=ROTATION_[0-9]*' | head -1)" "mCurrentRotation=ROTATION_$(( $1 * 90 ))"
}
flow() { # flow <step>
    lockf -k -t 1800 /tmp/gt-gradle.lock "$MAESTRO" test --udid "$DEV" --no-ansi --debug-output "$DEBUG_OUT" \
        -e "STEP=$1" "$FLOW" > "$OUT/maestro-camera-$1-$2.log" 2>&1
    check "maestro $1 ($2)" "$?" "0"
}
snapshot() { # snapshot <name>: screenshot + UI dump into $OUT
    stop_driver
    a exec-out screencap -p > "$OUT/$1.png"
    # Without the rm a failed dump would leave the last stage's file under this name.
    a shell rm -f /sdcard/gt-camera.xml
    a shell uiautomator dump /sdcard/gt-camera.xml > /dev/null 2>&1
    a exec-out cat /sdcard/gt-camera.xml > "$OUT/$1.xml" 2>/dev/null
    grep -q '<node' "$OUT/$1.xml" || fail "$1: no UI dump"
}
captures() { a shell run-as "$PKG" ls cache/gt-pick 2>/dev/null | tr -d '\r' | grep '^gt-diag-.*\.jpg$' | sort | tr '\n' ' ' | sed 's/ $//'; }
pid() { a shell pidof "$PKG" | tr -d '\r'; }
top_activity() { a shell dumpsys activity activities | grep -m1 'topResumedActivity=' | tr -d '\r'; }
preview_box() { # preview_box <name>: "left top right bottom" of the lit camera frame in the screenshot, in pixels
    # The camera surface node in a UI dump has the size of the camera buffer, not of the box on screen, so the
    # frame is read from the picture: the camera chrome is black, the frame is lit.
    sips -s format bmp -Z 640 "$OUT/$1.png" --out "$OUT/.preview.bmp" > /dev/null 2>&1 || { echo ""; return; }
    python3 - "$OUT/.preview.bmp" "$OUT/$1.png" <<'PY'
import struct, subprocess, sys
data = open(sys.argv[1], "rb").read()
offset, = struct.unpack("<I", data[10:14])
w, h, _, bpp = struct.unpack("<iiHH", data[18:30])
flip, h = h > 0, abs(h)
step, stride = bpp // 8, (w * bpp // 8 + 3) & ~3
lit = []
for y in range(h):
    row = data[offset + y * stride: offset + y * stride + w * step]
    lit.append([max(row[x * step:x * step + 3]) > 48 for x in range(w)])
if flip:
    lit.reverse()
rows = [y for y in range(h) if sum(lit[y]) > 0.3 * w]
if not rows:
    sys.exit(1)
cols = [x for x in range(w) if sum(lit[y][x] for y in rows) > 0.5 * len(rows)]
if not cols:
    sys.exit(1)
full = int(subprocess.run(["sips", "-g", "pixelWidth", sys.argv[2]], capture_output=True, text=True).stdout.split()[-1])
k = full / w
print(round(cols[0] * k), round(rows[0] * k), round((cols[-1] + 1) * k), round((rows[-1] + 1) * k))
PY
    rm -f "$OUT/.preview.bmp"
}
ratio() { awk -v a="$1" -v b="$2" 'BEGIN { if (b > 0) printf "%.3f", a / b; else print "0" }'; }
near() { awk -v a="$1" -v b="$2" 'BEGIN { d = a - b; if (d < 0) d = -d; print (b > 0 && d <= b * 0.04) ? "yes" : "no" }'; }
measure() { # measure viewfinder <name> landscape|portrait "<frame box>"  |  measure shot <name>
    python3 - "$1" "$OUT/$2.xml" "${3:-}" "${4:-}" <<'PY' | sed "s/^/[$2] /" | tee -a "$SUMMARY"
import re, sys
import xml.etree.ElementTree as ET
kind, path, shape, box = sys.argv[1:5]
B = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")
nodes = []
for n in ET.parse(path).getroot().iter("node"):
    m = B.match(n.get("bounds", ""))
    if n.get("package") == "com.greenthumbplantcare.debug" and m:
        nodes.append((n.get("text") or n.get("content-desc") or "", n.get("class", ""), tuple(map(int, m.groups()))))
bad = []
def one(label):
    found = [b for t, _, b in nodes if t == label]
    if not found:
        bad.append(f"no «{label}»")
        return None
    return found[0]
window = max((b for _, _, b in nodes), key=lambda b: (b[2] - b[0]) * (b[3] - b[1]))
if kind == "viewfinder":
    close, shutter, gallery = one("Close the camera"), one("Photograph the plant"), one("Choose from gallery")
    plant, problem = one("Plant"), one("Problem")
    try:
        l, t, r, b = map(int, box.split())
    except ValueError:
        bad.append("no lit camera frame in the screenshot")
    if not bad:
        controls = [shutter, gallery, plant, problem]
        if shape == "landscape":
            if window[2] - window[0] <= window[3] - window[1]:
                bad.append(f"the window {window} is not landscape")
            if not all(c[0] >= r - 8 for c in controls):
                bad.append(f"a control is not right of the frame (right edge {r}): {controls}")
            if not close[2] <= l + 8:
                bad.append(f"close {close} is not left of the frame (left edge {l})")
        else:
            if window[2] - window[0] >= window[3] - window[1]:
                bad.append(f"the window {window} is not portrait")
            if not all(c[1] >= b - 8 for c in controls):
                bad.append(f"a control is not under the frame (bottom edge {b}): {controls}")
            if not close[3] <= t + 8:
                bad.append(f"close {close} is not above the frame (top edge {t})")
        for c in controls + [close]:
            if c[0] < window[0] or c[1] < window[1] or c[2] > window[2] or c[3] > window[3]:
                bad.append(f"a control {c} is outside the window {window}")
        print(("FAIL " if bad else "PASS ") + f"{shape} viewfinder: frame {r - l}x{b - t} at [{l},{t}][{r},{b}], "
              f"shutter {shutter}, close {close}, window {window}" + ("; " + "; ".join(bad) if bad else ""))
    else:
        print("FAIL " + "; ".join(bad))
else:
    photo, send, retake = one("Selected photo"), one("Identify species"), one("Retake")
    if not bad:
        w, h = photo[2] - photo[0], photo[3] - photo[1]
        for c in (send, retake):
            if c[0] < window[0] or c[1] < window[1] or c[2] > window[2] or c[3] > window[3]:
                bad.append(f"a button {c} is outside the window {window}")
        print(("FAIL " if bad else "PASS ") + f"after-shot: photo {w}x{h} ratio {w / h:.3f} at {photo}, send {send}, retake {retake}, all inside the window" + ("; " + "; ".join(bad) if bad else ""))
    else:
        print("FAIL " + "; ".join(bad))
sys.exit(1 if bad else 0)
PY
    [ "${PIPESTATUS[0]}" = 0 ] || FAILED=1
}
upright() { # upright <jpeg>: "WxH orientation N" as shown after the EXIF orientation is applied
    python3 - "$1" <<'PY'
import struct, sys
data = open(sys.argv[1], "rb").read()
orientation, size, i = 1, None, 2
while i + 4 <= len(data) and data[i] == 0xFF:
    marker, length = data[i + 1], struct.unpack(">H", data[i + 2:i + 4])[0]
    body = data[i + 4:i + 2 + length]
    if marker == 0xE1 and body[:6] == b"Exif\x00\x00":
        tiff = body[6:]
        e = "<" if tiff[:2] == b"II" else ">"
        off = struct.unpack(e + "I", tiff[4:8])[0]
        for k in range(struct.unpack(e + "H", tiff[off:off + 2])[0]):
            entry = tiff[off + 2 + 12 * k:off + 14 + 12 * k]
            if struct.unpack(e + "H", entry[:2])[0] == 0x0112:
                orientation = struct.unpack(e + "H", entry[8:10])[0]
    if marker in (0xC0, 0xC1, 0xC2):
        h, w = struct.unpack(">HH", body[1:5])
        size = (w, h)
        break
    i += 2 + length
if size is None:
    print("unreadable")
    sys.exit(1)
w, h = size if orientation < 5 else (size[1], size[0])
print(f"{'landscape' if w > h else 'portrait'} {w}x{h} (file {size[0]}x{size[1]}, EXIF orientation {orientation})")
PY
}

stop_driver
a logcat -b crash -c
say "== viewfinder in both rotations =="
rotate 0
flow open landscape
PID_START="$(pid)"
snapshot camera-viewfinder-landscape
BOX_L="$(preview_box camera-viewfinder-landscape)"
measure viewfinder camera-viewfinder-landscape landscape "$BOX_L"
rotate 1
flow viewfinder portrait
snapshot camera-viewfinder-portrait
BOX_P="$(preview_box camera-viewfinder-portrait)"
measure viewfinder camera-viewfinder-portrait portrait "$BOX_P"
read -r l t r b <<< "${BOX_L:-0 0 0 0}"; FRAME_L="$(ratio $(( r - l )) $(( b - t )))"
read -r l t r b <<< "${BOX_P:-0 0 0 0}"; FRAME_P_INVERSE="$(ratio $(( b - t )) $(( r - l )))"
say "frame width:height on screen: landscape window $FRAME_L, portrait window 1/$FRAME_P_INVERSE"
check "the frame turns with the window" "$(near "$FRAME_L" "$FRAME_P_INVERSE")" "yes"

say "== a shot taken in landscape is kept across rotations (VAL-TAB-018) =="
rotate 0
flow viewfinder landscape
check "capture files before the shot" "$(captures)" ""
flow shoot landscape
SHOT="$(captures)"
check "one capture file after the shot" "$(echo "$SHOT" | wc -w | tr -d ' ')" "1"
snapshot camera-shot-landscape
measure shot camera-shot-landscape
a exec-out run-as "$PKG" cat "cache/gt-pick/$SHOT" > "$OUT/camera-shot.jpg" 2>/dev/null
# Whether the scene stands upright in the shot is for the eye (camera-shot-*.png); the numbers below prove that the
# stored photo, read with its EXIF orientation, has the shape of the frame that was on screen and is shown in it.
UPRIGHT="$(upright "$OUT/camera-shot.jpg")"
say "stored shot $SHOT: $UPRIGHT"
SHOT_SIZE="$(echo "$UPRIGHT" | sed -n 's/^[a-z]* \([0-9]*\)x\([0-9]*\) .*/\1 \2/p')"
SHOT_RATIO="$(ratio ${SHOT_SIZE:-0 0})"
check "the stored shot has the shape of the frame on screen ($SHOT_RATIO against $FRAME_L)" "$(near "$SHOT_RATIO" "$FRAME_L")" "yes"
SHOWN="$(tr '>' '\n' < "$OUT/camera-shot-landscape.xml" | sed -n 's/.*content-desc="Selected photo".*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p' | head -1)"
read -r l t r b <<< "${SHOWN:-0 0 0 0}"
check "the shot is shown in that shape ($(ratio $(( r - l )) $(( b - t ))))" "$(near "$(ratio $(( r - l )) $(( b - t )))" "$SHOT_RATIO")" "yes"
SHA_BEFORE="$(shasum -a 256 "$OUT/camera-shot.jpg" | cut -c1-16)"
rotate 1
flow kept portrait
snapshot camera-shot-portrait
measure shot camera-shot-portrait
check "capture file after the rotation to portrait" "$(captures)" "$SHOT"
rotate 0
flow kept landscape-again
snapshot camera-shot-landscape-again
check "capture file after the rotation back" "$(captures)" "$SHOT"
a exec-out run-as "$PKG" cat "cache/gt-pick/$SHOT" > "$OUT/camera-shot-after.jpg" 2>/dev/null
check "the file has the same bytes after two rotations" "$(shasum -a 256 "$OUT/camera-shot-after.jpg" | cut -c1-16)" "$SHA_BEFORE"
rm -f "$OUT/camera-shot-after.jpg"

if [ "$IDENTIFY" = 1 ] && [ "$FAILED" != 0 ]; then
    say "SKIP identify across a rotation: an earlier check failed, the paid call is not spent"
elif [ "$IDENTIFY" = 1 ]; then
    say "== identify answers across a rotation, one call (VAL-TAB-019) =="
    MARK="$(wc -l < "$PLOG" | tr -d ' ')"
    echo "$DELAY" > "$DELAY_FILE"
    flow send landscape
    rotate 1
    snapshot camera-identify-running-portrait
    check "the call is still running after the rotation" "$(grep -c 'Identifying the species' "$OUT/camera-identify-running-portrait.xml")" "1"
    check "identify requests while it runs" "$(tail -n +"$(( MARK + 1 ))" "$PLOG" | grep -c 'POST /api/species/identify')" "1"
    flow result portrait
    echo 0 > "$DELAY_FILE"
    snapshot camera-identify-result-portrait
    rotate 0
    flow result landscape
    snapshot camera-identify-result-landscape
    tail -n +"$(( MARK + 1 ))" "$PLOG" > "$OUT/camera-identify-requests.txt"
    check "identify requests for the shot" "$(grep -c 'POST /api/species/identify' "$OUT/camera-identify-requests.txt")" "1"
    check "the shot outlives its answer" "$(captures)" "$SHOT"
else
    say "SKIP identify across a rotation: GT_IDENTIFY is not 1 (the call is paid)"
fi

say "== leaving the camera deletes the shot =="
if [ "$IDENTIFY" = 1 ]; then
    # The answer screen has «Back» (to the photo) in place of ✕; the system Back leaves the camera.
    a shell input keyevent 4
    sleep 3
    snapshot camera-left
    check "the dashboard is back" "$(grep -c 'text="My Plants"' "$OUT/camera-left.xml")" "1"
else
    flow close landscape
fi
check "capture files after leaving" "$(captures)" ""

if [ "$GALLERY" = 1 ]; then
    say "== a photo picked after a rotation with the picker open is shown =="
    flow reopen landscape
    flow gallery landscape
    stop_driver
    a logcat -b events -c
    rotate 1
    check "the picker is still on top after the rotation" "$(top_activity | grep -c photopicker)" "1"
    check "the app's activity was created again under the picker" "$(a logcat -b events -d | grep -c 'wm_on_create_called.*com.greenthumbplantcare.MainActivity')" "1"
    flow pick portrait
    snapshot camera-picked-portrait
    measure shot camera-picked-portrait
    check "the camera is on top after the pick (no second picker)" "$(top_activity | grep -c "$PKG/")" "1"
    rotate 0
    flow kept landscape-picked
    flow close landscape-picked
else
    say "SKIP gallery pick across a rotation: GT_GALLERY is not 1"
fi
check "same app process for the whole run" "$(pid)" "$PID_START"
a logcat -b crash -d > "$OUT/camera-crash-buffer.txt"
check "crash buffer lines naming the app" "$(grep -c "$PKG" "$OUT/camera-crash-buffer.txt")" "0"
if [ "$FAILED" = 0 ]; then say "RESULT camera: all checks passed"; else say "RESULT camera: FAILED"; fi
exit "$FAILED"
