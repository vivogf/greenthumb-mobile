#!/bin/bash
# Drives the system photo picker (PHPicker). It runs out of process, so neither Maestro nor
# `axe describe-ui` sees it; these are coordinate taps (library/user-testing.md, AXe) for a
# 402x874 pt simulator screen (iPhone 16/17 Pro class).
# Usage: photo-pick.sh <UDID> pick [COLUMN] | cancel
#   pick    tap the thumbnail in the first row, COLUMN 1..3 (default 1). Check the order on a
#           screenshot first: after `xcrun simctl addmedia <UDID> f-jpeg-p.jpg f-heic.heic` the
#           picker shows f-jpeg-p (orange) in column 1 and f-heic (green) in column 2.
#   cancel  tap the picker's close (X) button, nothing is chosen
# Run it right after a flow that opened the picker; continue with a flow that has no launchApp.
set -euo pipefail
UDID=${1:?UDID}
ACTION=${2:?pick or cancel}
COLUMN=${3:-1}
sleep 3                                  # the picker animates in
case "$ACTION" in
  pick)
    case "$COLUMN" in 1) X=66 ;; 2) X=200 ;; 3) X=334 ;; *) echo "column 1..3" >&2; exit 2 ;; esac
    axe tap -x "$X" -y 206 --udid "$UDID" ;;
  cancel) axe tap -x 37 -y 100 --udid "$UDID" ;;
  *) echo "unknown action $ACTION" >&2; exit 2 ;;
esac
sleep 4                                  # the picker closes and the app reads and re-encodes the photo
