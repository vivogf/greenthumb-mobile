#!/bin/bash
# Drives the system photo picker (PHPicker). It runs out of process, so neither Maestro nor
# `axe describe-ui` sees it; these are coordinate taps (library/user-testing.md, AXe) for a
# 402x874 pt simulator screen (iPhone 16/17 Pro class).
# Usage: photo-pick.sh <UDID> pick [COLUMN] [ROW] | cancel
#   pick    tap the thumbnail at COLUMN 1..3 (default 1) in ROW 1..4 (default 1). Check the order on a
#           screenshot first: after `xcrun simctl addmedia <UDID> f-jpeg-p.jpg f-heic.heic` the
#           picker shows f-jpeg-p (orange) in column 1 and f-heic (green) in column 2. The grid is
#           sorted by the date the photo was taken: f-plant.jpg (EXIF date 2008) lands after the
#           simulator's sample photos, so with all four fixtures added it is column 2, row 4.
#   cancel  tap the picker's close (X) button, nothing is chosen
# Run it right after a flow that opened the picker; continue with a flow that has no launchApp.
set -euo pipefail
UDID=${1:?UDID}
ACTION=${2:?pick or cancel}
COLUMN=${3:-1}
ROW=${4:-1}
sleep 3                                  # the picker animates in
case "$ACTION" in
  pick)
    case "$COLUMN" in 1) X=66 ;; 2) X=200 ;; 3) X=334 ;; *) echo "column 1..3" >&2; exit 2 ;; esac
    case "$ROW" in 1) Y=206 ;; 2) Y=341 ;; 3) Y=476 ;; 4) Y=611 ;; *) echo "row 1..4" >&2; exit 2 ;; esac
    axe tap -x "$X" -y "$Y" --udid "$UDID" ;;
  cancel) axe tap -x 37 -y 100 --udid "$UDID" ;;
  *) echo "unknown action $ACTION" >&2; exit 2 ;;
esac
sleep 4                                  # the picker closes and the app reads and re-encodes the photo
