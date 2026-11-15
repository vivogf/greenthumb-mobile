#!/usr/bin/env bash
# Prints and checks widget-snapshot.json of the Debug app (VAL-WIDGET-001..014).
#
#   bash widget-snapshot.sh <UDID> [--check] [-f <keyfile>] [--app <bundle id>] [--group <app group>]
#
# Without options: language, generatedAt and one line per day (date, state, dueCount, title, message)
# followed by its rows (plantId | name | dueText | overdue). Plant names are test data, never secrets.
# --check   schema v1 rules of VAL-WIDGET-003 and the 8 local dates of VAL-WIDGET-004 (`date +%F` on
#           this Mac; the simulator shares its clock and zone). Exit 1 when a rule fails.
# -f FILE   prints only how many times the key in FILE occurs in the snapshot (VAL-WIDGET-014),
#           never the key itself. FILE must hold exactly one line, not empty.
set -euo pipefail

UDID="${1:?usage: widget-snapshot.sh <UDID> [--check] [-f keyfile]}"
shift
APP=com.greenthumbplantcare.debug
GROUP=group.com.greenthumbplantcare.debug
CHECK=no
KEYFILE=""
while [ $# -gt 0 ]; do
  case "$1" in
    --check) CHECK=yes ;;
    -f) KEYFILE="${2:?-f needs a file}"; shift ;;
    --app) APP="${2:?--app needs a bundle id}"; shift ;;
    --group) GROUP="${2:?--group needs an app group}"; shift ;;
    *) echo "unknown option (not shown)" >&2; exit 2 ;;
  esac
  shift
done

DIR=$(xcrun simctl get_app_container "$UDID" "$APP" groups | awk -v g="$GROUP" '$1==g {print $2}')
SNAP="$DIR/widget-snapshot.json"
if [ -z "$DIR" ] || [ ! -f "$SNAP" ]; then
  echo "no snapshot: $SNAP"
  exit 1
fi

if [ -n "$KEYFILE" ]; then
  # Exactly one line, not empty, no CR or edge spaces: an empty pattern matches everything and a
  # stray CR or space would make the key never match (a false "0").
  if [ "$(grep -c '' "$KEYFILE")" != "1" ] || grep -q -E $'^$|\r|^[[:space:]]|[[:space:]]$' "$KEYFILE"; then
    echo "key file must hold exactly one non-empty line without CR or edge spaces" >&2
    exit 2
  fi
  # grep -o counts every occurrence; the snapshot is a single JSON line, so grep -c would stop at 1.
  echo "key occurrences: $( (grep -o -F -f "$KEYFILE" "$SNAP" || true) | wc -l | tr -d ' ')"
  exit 0
fi

python3 - "$SNAP" "$CHECK" <<'PY'
import datetime, json, re, sys

path, check = sys.argv[1], sys.argv[2] == "yes"
snap = json.load(open(path))
print("file:", path)
print("language:", snap.get("language"), " generatedAt:", snap.get("generatedAt"))
for d in snap.get("days", []):
    print(f'{d.get("date")}  {d.get("state")}  dueCount={d.get("dueCount")}  title="{d.get("title")}"  message="{d.get("message")}"')
    for r in d.get("rows", []):
        print(f'    {r.get("plantId")} | {r.get("name")} | {r.get("dueText")} | overdue={r.get("overdue")}')
if not check:
    sys.exit(0)

failed = []
def rule(name, ok):
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        failed.append(name)

def is_int(v): return isinstance(v, int) and not isinstance(v, bool)
def is_str(v): return isinstance(v, str)

days = snap.get("days") if isinstance(snap.get("days"), list) else []
rule("top-level keys exactly {version, generatedAt, language, days}", set(snap) == {"version", "generatedAt", "language", "days"})
rule("version == 1 (int)", is_int(snap.get("version")) and snap.get("version") == 1)
rule("generatedAt ISO-8601 UTC ending in Z", is_str(snap.get("generatedAt")) and bool(re.fullmatch(r"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(\.\d+)?Z", snap["generatedAt"])))
rule("language in {ru, en}", snap.get("language") in ("ru", "en"))
rule("each day has exactly {date, state, dueCount, title, message, rows}", all(set(d) == {"date", "state", "dueCount", "title", "message", "rows"} for d in days))
rule("state in {rows, empty, signedOut}", all(d.get("state") in ("rows", "empty", "signedOut") for d in days))
rule("title and message are strings", all(is_str(d.get("title")) and is_str(d.get("message")) for d in days))
rule("dueCount is an int >= len(rows)", all(is_int(d.get("dueCount")) and d["dueCount"] >= len(d.get("rows", [])) for d in days))
rule("each row has exactly {plantId, name, dueText, overdue} (3 strings, 1 bool)", all(
    set(r) == {"plantId", "name", "dueText", "overdue"} and all(is_str(r[k]) for k in ("plantId", "name", "dueText")) and isinstance(r["overdue"], bool)
    for d in days for r in d.get("rows", [])))
rule("rows day has 1-5 rows", all(1 <= len(d["rows"]) <= 5 for d in days if d.get("state") == "rows"))
rule("other states have 0 rows and dueCount == 0", all(len(d.get("rows", [])) == 0 and d.get("dueCount") == 0 for d in days if d.get("state") != "rows"))
today = datetime.date.today()
expected = [(today + datetime.timedelta(days=i)).isoformat() for i in range(8)]
got = [d.get("date") for d in days]
print("dates:   ", " ".join(got))
print("expected:", " ".join(expected))
rule("8 days: today + 0..7 local", got == expected)
sys.exit(1 if failed else 0)
PY
