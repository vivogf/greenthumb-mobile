#!/bin/bash
# VAL-AI-013: dumps the accessibility tree of the screen on <UDID> (axe describe-ui) to <OUT>/<NAME>.json and fails
# when any label, value or title mentions a camera ("camera", "Take a new one", «камер», «Сним», any case). The
# feature name "Smart camera" / «Умная камера» (smartcam_title and its entry points) is the product name and exempt.
# Also prints the label of smartcam_close when the screen has it.
# Usage: smartcam-wording-ax.sh <UDID> <OUT dir> <NAME>
set -euo pipefail
UDID=${1:?UDID}
OUT=${2:?out dir}
NAME=${3:?name}
mkdir -p "$OUT"
axe describe-ui --udid "$UDID" > "$OUT/$NAME.json"
python3 - "$OUT/$NAME.json" "$NAME" <<'PY'
import json, re, sys
tree = json.load(open(sys.argv[1]))
name = sys.argv[2]
words = re.compile(r"camera|take a new one|камер|сним", re.IGNORECASE)
exempt = {"smart camera", "умная камера"}
hits, close, count = [], [], 0
def walk(node):
    global count
    if isinstance(node, list):
        for child in node:
            walk(child)
        return
    count += 1
    if node.get("AXUniqueId") == "smartcam_close":
        close.append(node.get("AXLabel"))
    for field in ("AXLabel", "AXValue", "title", "help"):
        text = node.get(field)
        if isinstance(text, str) and words.search(text) and text.strip().lower() not in exempt:
            hits.append(f"{field}={text!r} ({node.get('AXUniqueId')})")
    walk(node.get("children", []))
walk(tree)
print(f"{name}: {count} elements; smartcam_close label: {close if close else 'not on this screen'}")
for h in hits:
    print(f"{name}: CAMERA WORD {h}")
print(f"{name}: {'FAIL' if hits else 'OK'} ({len(hits)} camera words)")
sys.exit(1 if hits else 0)
PY
