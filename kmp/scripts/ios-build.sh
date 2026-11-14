#!/usr/bin/env bash
# Builds the iOS app for the simulator: `xcodegen generate` + `xcodebuild build`.
# Used by scripts/check-ios.sh and scripts/ios-run.sh.
#
# Usage:
#   bash scripts/ios-build.sh <Debug|Release> [<simulator UDID>]
#
# Without a UDID the build targets the generic iOS Simulator (no simulator is booted).
# Full xcodebuild output: iosApp/build/logs/xcodebuild-<Configuration>.log.
# Built app: iosApp/build/DerivedData/Build/Products/<Configuration>-iphonesimulator/GreenThumb.app

set -u
cd "$(dirname "${BASH_SOURCE[0]}")/../iosApp" || exit 1

if [ -z "${JAVA_HOME:-}" ] || [ ! -x "${JAVA_HOME}/bin/java" ]; then
  JAVA_HOME="/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
fi
export JAVA_HOME

CONFIG="${1:-}"
UDID="${2:-}"
case "$CONFIG" in
  Debug|Release) ;;
  *) echo "usage: bash scripts/ios-build.sh <Debug|Release> [<simulator UDID>]"; exit 2 ;;
esac

if [ -n "$UDID" ]; then
  if ! xcrun simctl list devices | grep -qF "(${UDID})"; then
    echo "FAIL: ${UDID} is not a simulator on this Mac."
    exit 1
  fi
  DESTINATION="id=${UDID}"
else
  DESTINATION="generic/platform=iOS Simulator"
fi

echo "== xcodegen generate =="
xcodegen generate || { echo "FAIL: xcodegen generate"; exit 1; }

mkdir -p build/logs
LOG="build/logs/xcodebuild-${CONFIG}.log"
echo "== xcodebuild ${CONFIG} (${DESTINATION}) → kmp/iosApp/${LOG} =="
xcodebuild \
  -project GreenThumb.xcodeproj \
  -scheme GreenThumb \
  -configuration "$CONFIG" \
  -sdk iphonesimulator \
  -destination "$DESTINATION" \
  -derivedDataPath build/DerivedData \
  -clonedSourcePackagesDirPath build/SPM \
  build > "$LOG" 2>&1
rc=$?
if [ "$rc" -ne 0 ]; then
  grep -E '(^|[[:space:]])error:|^e: |BUILD FAILED' "$LOG" | head -40
  echo "--- last lines of ${LOG} ---"
  tail -30 "$LOG"
  echo "FAIL: xcodebuild ${CONFIG} exited ${rc}"
  exit "$rc"
fi
echo "OK: $(grep -E 'BUILD SUCCEEDED' "$LOG" | tail -1)"
echo "app: kmp/iosApp/build/DerivedData/Build/Products/${CONFIG}-iphonesimulator/GreenThumb.app"
