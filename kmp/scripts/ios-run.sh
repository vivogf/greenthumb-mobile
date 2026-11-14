#!/usr/bin/env bash
# Builds the iOS app, installs it on one simulator and launches it.
#
# Usage:
#   bash scripts/ios-run.sh <UDID> [--release] [-- <launch arguments>]
#
#   --release   Release configuration (com.greenthumbplantcare); default Debug
#               (com.greenthumbplantcare.debug).
#   -- args     passed to the app, e.g. `-- -GTBaseURL http://127.0.0.1:9`
#               (Debug-only switches have no effect in Release).
#
# Boots the given simulator if it is shut down; never touches other simulators.
# A running copy of the app is terminated before the launch.

set -u
cd "$(dirname "${BASH_SOURCE[0]}")/.." || exit 1

usage() { sed -n '2,13p' "$0"; }

if [ $# -lt 1 ] || [ "$1" = "-h" ] || [ "$1" = "--help" ]; then
  usage
  exit 2
fi
UDID="$1"
shift

CONFIG=Debug
APP_ID=com.greenthumbplantcare.debug
while [ $# -gt 0 ]; do
  case "$1" in
    --release) CONFIG=Release; APP_ID=com.greenthumbplantcare; shift ;;
    --) shift; break ;;
    *) echo "unknown option: $1"; usage; exit 2 ;;
  esac
done

bash scripts/ios-build.sh "$CONFIG" "$UDID" || exit 1
APP="iosApp/build/DerivedData/Build/Products/${CONFIG}-iphonesimulator/GreenThumb.app"

# `simctl boot` fails on an already booted device; bootstatus waits until it is ready.
xcrun simctl boot "$UDID" 2>/dev/null || true
xcrun simctl bootstatus "$UDID" -b > /dev/null || { echo "FAIL: simulator ${UDID} did not boot"; exit 1; }

echo "== install ${APP_ID} =="
xcrun simctl install "$UDID" "$APP" || { echo "FAIL: simctl install"; exit 1; }

echo "== launch ${APP_ID} $* =="
xcrun simctl launch --terminate-running-process "$UDID" "$APP_ID" "$@" || { echo "FAIL: simctl launch"; exit 1; }
