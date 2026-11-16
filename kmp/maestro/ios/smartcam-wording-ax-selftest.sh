#!/bin/bash
# Selftest of smartcam-wording-ax.sh (no simulator): feeds small describe-ui trees through --check-file.
# Legitimate AI text («на снимке», "in the photo") and the exempt product name must pass; every forbidden word of
# VAL-AI-013 must fail. Exit 0 = all cases behave as expected.
# Usage: bash kmp/maestro/ios/smartcam-wording-ax-selftest.sh
set -uo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TMP=$(mktemp -d /tmp/gt-ax-selftest.XXXXXX)
trap 'rm -rf "$TMP"' EXIT
failed=0

# case <name> <expected exit 0|1> <AXLabel text>
case_label() {
  local name=$1 want=$2 label=$3
  python3 -c 'import json,sys; json.dump([{"AXUniqueId":"diagnosis_result","AXLabel":"Smart camera","children":[{"AXLabel":sys.argv[2],"children":[]}]}], open(sys.argv[1],"w"))' \
    "$TMP/$name.json" "$label"
  bash "$HERE/smartcam-wording-ax.sh" --check-file "$TMP/$name.json" "$name" > "$TMP/$name.out" 2>&1
  local got=$?
  # The verdict line must agree with the exit code, so a crash cannot pass as a found camera word.
  local verdict=OK
  [ "$want" = 1 ] && verdict=FAIL
  if [ "$got" = "$want" ] && grep -q "^$name: $verdict (" "$TMP/$name.out"; then
    echo "PASS $name (exit $got)"
  else
    echo "FAIL $name: exit $got, want $want"; cat "$TMP/$name.out"; failed=1
  fi
}

case_label ru-na-snimke      0 "На снимке видны жёлтые пятна на листе"
case_label en-in-the-photo   0 "Yellow spots are visible in the photo"
case_label product-name-ru   0 "Умная камера"
case_label product-name-en   0 "Smart camera"
case_label ru-snimite-novoe  1 "Не удалось загрузить фото. Снимите новое."
case_label ru-zakryt-kameru  1 "Закрыть камеру"
case_label en-close-camera   1 "Close the camera"
case_label en-take-new-one   1 "Could not load the photo. Take a new one."
case_label ru-kamera-upper   1 "КАМЕРА недоступна"

bash "$HERE/smartcam-wording-ax.sh" --check-file "$TMP/missing.json" missing > "$TMP/missing.out" 2>&1
got=$?
if [ "$got" = 2 ]; then echo "PASS missing-file (exit 2)"; else echo "FAIL missing-file: exit $got, want 2"; failed=1; fi
printf '[{"AXLabel":"Smart camera","children":null}]' > "$TMP/null-children.json"
bash "$HERE/smartcam-wording-ax.sh" --check-file "$TMP/null-children.json" null-children > "$TMP/null-children.out" 2>&1
got=$?
if [ "$got" = 0 ]; then echo "PASS null-children (exit 0)"; else echo "FAIL null-children: exit $got, want 0"; cat "$TMP/null-children.out"; failed=1; fi

[ "$failed" = 0 ] && echo "smartcam-wording-ax selftest: OK" || echo "smartcam-wording-ax selftest: FAIL"
exit "$failed"
