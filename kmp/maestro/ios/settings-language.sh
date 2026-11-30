#!/usr/bin/env bash
# VAL-LOCALE-007: choose GreenThumb's language in iOS Settings → Apps → <app> → Preferred Language
# → Language, driven with AXe. The pane writes the app's own AppleLanguages (for example
# ["ru-US", "en-US"]); its first row (the device language, "Default") removes the key.
# Usage: settings-language.sh <UDID> <Русский|English> [app name, default "GreenThumb Debug"]
# Ends on the Home Screen. KEY-SAFE: Settings never shows the recovery key.
set -euo pipefail
UDID="$1"
LANGUAGE="$2"
APP_NAME="${3:-GreenThumb Debug}"
AX=$(mktemp /tmp/gt-settings-ax.XXXXXX)
trap 'rm -f "$AX"' EXIT

# Prints "x y" of the centre of the first element whose label matches; exit 1 when none.
find_label() {
  axe describe-ui --udid "$UDID" > "$AX"
  python3 - "$AX" "$1" "${2:-any}" <<'PY'
import json, re, sys
tree = json.load(open(sys.argv[1]))
pattern, kind = re.compile(sys.argv[2]), sys.argv[3]
def walk(node):
    if isinstance(node, list):
        for child in node:
            walk(child)
        return
    label = node.get("AXLabel") or ""
    frame = node.get("frame")
    if pattern.fullmatch(label) and frame and (kind == "any" or node.get("type") == kind):
        x, y = frame["x"] + frame["width"] / 2, frame["y"] + frame["height"] / 2
        if 90 < y < 830:  # on screen, below the navigation bar and above the search field
            print(f"{x:.0f} {y:.0f}")
            sys.exit(0)
    walk(node.get("children", []))
walk(tree)
sys.exit(1)
PY
}

# Scrolls down until the label is on screen, then taps it.
tap_label() {
  local label="$1" kind="${2:-any}" point
  for _ in 1 2 3 4 5 6; do
    if point=$(find_label "$label" "$kind"); then
      axe tap -x "${point% *}" -y "${point#* }" --udid "$UDID" > /dev/null
      sleep 2
      return 0
    fi
    axe swipe --start-x 200 --start-y 700 --end-x 200 --end-y 300 --udid "$UDID" > /dev/null
    sleep 2  # let the scroll settle; a tap during the momentum lands on the wrong row
  done
  echo "not found: $label" >&2
  return 1
}

xcrun simctl terminate "$UDID" com.apple.Preferences 2> /dev/null || true
xcrun simctl launch "$UDID" com.apple.Preferences > /dev/null
sleep 3
tap_label "Apps" Button
tap_label "$APP_NAME" Button
tap_label "Language, .*" Button
# The language list has a native name and an English name per row; tap the native one.
tap_label "$LANGUAGE" StaticText
echo "Settings: $APP_NAME language set to $LANGUAGE"
xcrun simctl terminate "$UDID" com.apple.Preferences 2> /dev/null || true
