#!/usr/bin/env bash
# Counts text in the on-disk Crashlytics files of the app (and optionally in .ips crash reports),
# for VAL-CRASH-005 and VAL-CRASH-011. Prints counts only, never the matched text.
#
# Crashlytics 13.2.0 writes the exception name, reason, frame symbols and log lines hex-encoded
# (FIRCLSFileWriteHashEntryHexEncodedString in Crashlytics/Components/FIRCLSUserLogging.m and
# Handlers/FIRCLSException.mm), so a plain `grep` of those files finds no message text. Each
# pattern is therefore counted twice: as plain text and as its lowercase hex encoding.
#
# Usage:
#   bash crashlytics-grep.sh <UDID> <app id> -e <pattern> [-e <pattern> ...] [-- <file.ips> ...]
#   bash crashlytics-grep.sh <UDID> <app id> -f <file with one pattern per line> [-- <file.ips> ...]
# Output: one line per pattern number: `pattern N: crashlytics plain=<n> hex=<n>; ips plain=<n>`
# (pattern N, not the text, so a key file is never echoed), then `total=<n>`.

set -u
UDID="${1:?usage: crashlytics-grep.sh <UDID> <app id> (-e pattern ... | -f file) [-- ips ...]}"
APP="${2:?app id}"
shift 2

patterns=()
while [ $# -gt 0 ]; do
  case "$1" in
    -e) patterns+=("$2"); shift 2 ;;
    -f) while IFS= read -r line || [ -n "$line" ]; do
          [ -n "$line" ] && patterns+=("$line")
        done < "$2"
        shift 2 ;;
    --) shift; break ;;
    # Not echoed: it may be a pattern passed without -e.
    *) echo "unknown argument (use -e, -f or --)"; exit 2 ;;
  esac
done
ips=("$@")
if [ "${#patterns[@]}" -eq 0 ]; then
  echo "FAIL: no patterns"
  exit 2
fi

DC=$(xcrun simctl get_app_container "$UDID" "$APP" data) || { echo "FAIL: no data container for ${APP}"; exit 1; }
dirs=()
while IFS= read -r -d '' d; do
  dirs+=("$d")
done < <(find "$DC/Library" -type d -iname '*crashlytics*' -prune -print0 2>/dev/null)
echo "crashlytics dirs: ${#dirs[@]}; ips files: ${#ips[@]}"

# count <fixed string> <grep flags> <paths...>: number of matching lines in all files
count() {
  local text="$1" flags="$2"
  shift 2
  [ $# -eq 0 ] && { echo 0; return; }
  grep -a -r -c $flags -F -- "$text" "$@" 2>/dev/null | awk -F: '{ s += $NF } END { print s + 0 }'
}

total=0
i=0
for p in "${patterns[@]}"; do
  i=$((i + 1))
  hex=$(printf '%s' "$p" | xxd -p | tr -d '\n')
  # ${a[@]+...}: bash 3.2 treats an empty array as unbound under set -u.
  plain_n=$(count "$p" "" ${dirs[@]+"${dirs[@]}"})
  hex_n=$(count "$hex" "-i" ${dirs[@]+"${dirs[@]}"})
  ips_n=$(count "$p" "" ${ips[@]+"${ips[@]}"})
  echo "pattern ${i}: crashlytics plain=${plain_n} hex=${hex_n}; ips plain=${ips_n}"
  total=$((total + plain_n + hex_n + ips_n))
done
echo "total=${total}"
