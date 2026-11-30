#!/bin/bash
# Push a notification payload to the app and tap its banner (VAL-LINK-001/003/004/005/011/012, VAL-KILL-007).
#   bash link-push.sh <UDID> <payload.apns|payload.apns.template> <background|terminated|foreground> [PLANT_ID] [APP_ID]
# A template's PLANT_ID placeholder is replaced by the 4th argument. State before the push:
#   background  the app runs, then Home (warm tap from the Home Screen)
#   terminated  the app is terminated (cold start from the banner)
#   foreground  the app stays in front (banner over the app)
# The banner auto-dismisses after about 5 s, so the tap comes 1.5 s after the push at the banner's
# point (402×874 pt screen, banner at y≈59–125). Maestro cannot tap it: its driver needs ~5 s to connect.
set -eu
UDID=$1; PAYLOAD=$2; STATE=$3; PLANT_ID=${4:-}; APP_ID=${5:-com.greenthumbplantcare.debug}
OUT=$(mktemp /tmp/gt-link-push.XXXXXX)
trap 'rm -f "$OUT"' EXIT
if [[ "$PAYLOAD" == *.template ]]; then
  [ -n "$PLANT_ID" ] || { echo "link-push: $PAYLOAD needs a PLANT_ID" >&2; exit 2; }
  sed "s/PLANT_ID/$PLANT_ID/" "$PAYLOAD" > "$OUT"
else
  cp "$PAYLOAD" "$OUT"
fi
case "$STATE" in
  background) xcrun simctl launch "$UDID" "$APP_ID" > /dev/null; sleep 3; axe button home --udid "$UDID"; sleep 1 ;;
  terminated) xcrun simctl terminate "$UDID" "$APP_ID" 2> /dev/null || true; sleep 2 ;;
  foreground) xcrun simctl launch "$UDID" "$APP_ID" > /dev/null; sleep 3 ;;
  *) echo "link-push: unknown state $STATE" >&2; exit 2 ;;
esac
xcrun simctl push "$UDID" "$APP_ID" "$OUT"
sleep 1.5
axe tap -x 201 -y 92 --udid "$UDID"
echo "link-push: tapped the banner ($STATE, $(basename "$PAYLOAD"))"
