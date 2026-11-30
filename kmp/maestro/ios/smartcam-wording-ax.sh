#!/bin/bash
# VAL-AI-013: dumps the accessibility tree of the screen on <UDID> (axe describe-ui) to <OUT>/<NAME>.json and fails
# when any label, value or title holds a forbidden camera word of VAL-AI-013: "camera", "Take a new one", «камер»,
# «Снимите» (any case). Only these words count: AI result text such as «на снимке» is fine. The feature name
# "Smart camera" / «Умная камера» (smartcam_title and its entry points) is the product name and exempt.
# Also prints the label of smartcam_close when the screen has it.
# Usage: smartcam-wording-ax.sh <UDID> <OUT dir> <NAME>
#        smartcam-wording-ax.sh --check-file <describe-ui JSON> <NAME>   (no simulator; used by the selftest)
# Exit: 0 no camera word, 1 camera word found, 2 the JSON cannot be read.
# Selftest: smartcam-wording-ax-selftest.sh
set -euo pipefail
if [ "${1:-}" = "--check-file" ]; then
  JSON=${2:?describe-ui JSON}
  NAME=${3:?name}
else
  UDID=${1:?UDID}
  OUT=${2:?out dir}
  NAME=${3:?name}
  mkdir -p "$OUT"
  JSON="$OUT/$NAME.json"
  axe describe-ui --udid "$UDID" > "$JSON"
fi
python3 - "$JSON" "$NAME" <<'PY'
import json, re, sys
try:
    tree = json.load(open(sys.argv[1]))
except (OSError, ValueError) as e:
    print(f"{sys.argv[2]}: cannot read describe-ui JSON: {e}")
    sys.exit(2)
name = sys.argv[2]
words = re.compile(r"camera|take a new one|камер|снимите", re.IGNORECASE)
exempt = {"smart camera", "умная камера"}
hits, close, count = [], [], 0
def walk(node):
    global count
    if isinstance(node, list):
        for child in node:
            walk(child)
        return
    if not isinstance(node, dict):
        return
    count += 1
    if node.get("AXUniqueId") == "smartcam_close":
        close.append(node.get("AXLabel"))
    for field in ("AXLabel", "AXValue", "title", "help"):
        text = node.get(field)
        if isinstance(text, str) and words.search(text) and text.strip().lower() not in exempt:
            hits.append(f"{field}={text!r} ({node.get('AXUniqueId')})")
    walk(node.get("children") or [])
walk(tree)
print(f"{name}: {count} elements; smartcam_close label: {close if close else 'not on this screen'}")
for h in hits:
    print(f"{name}: CAMERA WORD {h}")
print(f"{name}: {'FAIL' if hits else 'OK'} ({len(hits)} camera words)")
sys.exit(1 if hits else 0)
PY
