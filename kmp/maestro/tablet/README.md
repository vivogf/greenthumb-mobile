# Tablet flows

Flows and check scripts for the tablet layout (milestone M7). They run a **staging** debug build
(`-PgtBaseUrl=http://10.0.2.2:5100`, see `../STAGING.md`) with the English UI.

| Device | AVD | Use |
|---|---|---|
| `emulator-5556` | `gt_tablet_api36`, Android 16, 1280×800 dp, landscape at rotation 0 | every tablet check |
| `emulator-5554` | `elt_test`, Android 14 phone | phone portrait lock, phone layout baseline |

Run one emulator at a time. Every script takes `/tmp/gt-gradle.lock` for each adb and Maestro command
itself, so do not start a script under `lockf`.

## Rotation

Maestro orientation names mean a rotation, not a shape: on this tablet `PORTRAIT` gives landscape. The
scripts therefore rotate with adb (`user_rotation` 0 = landscape, 1 = portrait) and read the result from
`dumpsys window`. A Maestro driver that dies later puts back the rotation it saw when it connected, so the
scripts stop the driver before each rotation.

`tablet.sh` is the wrapper:

```
bash tablet.sh on [landscape|portrait]     # fix the rotation; remembers the settings it found
bash tablet.sh off                         # put them back
bash tablet.sh with portrait <command…>    # fix, run the command, put back (trap)
bash tablet.sh signin <key file> [fresh|switch]
```

The tablet is never resized, so `tablet.sh` has no `wm size` or `wm density` to reset. The two scripts
that change the density or the cutout (`orientation-check.sh phone`, `cutout-check.sh`) reset them in
their own trap.

## Sign-in

`tablet.sh signin` runs `two-pane-signin.yaml` through `../render-smoke.sh`, which types the recovery key
from the key file into a private copy of the flow and filters it out of the Maestro output. Never run
`two-pane-signin.yaml` with `maestro test` directly. All other flows are keyless.

## What covers what

| Check | Flow | Runner | Device |
|---|---|---|---|
| Two panes | `two-pane.yaml` `start`, `select` | `tablet.sh core` | 5556 |
| A rotation keeps the selection | `two-pane.yaml` `selected` | `tablet.sh core` | 5556 |
| Back clears the selection | `two-pane.yaml` `back` | `tablet.sh core` | 5556 |
| Delete the selected plant | `two-pane.yaml` `delete` | `tablet.sh core` with `GT_DELETE_PLANT` | 5556 |
| Deep link | `two-pane.yaml` `selected` after `am start --es plant_id` | `tablet.sh core` with `GT_PLANT_ID` | 5556 |
| Camera rotation | `camera-rotation.yaml` | `camera-rotation-check.sh` | 5556 |
| Forms width, keyboard | `wide-layout.yaml` | `wide-layout-check.sh` (+ `wide-layout-measure.py`) | 5556 |
| Export and import across a rotation | `data-transfer-rotation.yaml` | `data-transfer-rotation-check.sh` | 5556 |
| No letterbox, rotation on five screens | `orientation.yaml` | `orientation-check.sh tablet` | 5556 |
| Phone portrait lock | `orientation.yaml` | `orientation-check.sh phone` | 5554 |
| Phone layout before and after | `phone-layout.yaml` | by hand, see its header | 5554 |
| Side cutout | none (screenshots) | `cutout-check.sh` | 5556 |

`two-pane.yaml` has more stages (tabs, search, sheets, Water All, sign out); its header lists them.

## Runs

```
# the core set: sign in, two panes, rotation, Back, deep link, delete
GT_OUT=<dir> GT_KEY_FILE=<key file> GT_PLANT="Wide Fern" GT_PLANT_ID=<id of that plant> \
  GT_DELETE_PLANT="<a plant that may be deleted>" bash tablet.sh core

# camera (signed in); GT_IDENTIFY=1 adds ONE PAID Pl@ntNet call, GT_GALLERY=1 the gallery pick across a
# rotation (needs a photo in the tablet's gallery), see the script header
GT_OUT=<dir> [GT_GALLERY=1] bash camera-rotation-check.sh

# forms and keyboard, orientation
GT_OUT=<dir> bash wide-layout-check.sh
GT_OUT=<dir> GT_PLANT="<a due plant>" bash orientation-check.sh tablet
GT_OUT=<dir> GT_PLANT="<a due plant>" bash orientation-check.sh phone      # emulator-5554
```

Each script writes `summary-*.txt` with one PASS or FAIL line per check into `GT_OUT` and exits non-zero
when a check fails. The account needs the plants a script names; plant ids come from
`GET /api/plants` on staging.

The emulator's back camera is mounted like a phone's, so on this tablet the upright camera frame is 3:4
in landscape and 4:3 in portrait. A real tablet whose sensor lies along the long side shows 4:3 in
landscape. `camera-rotation-check.sh` checks that the frame turns with the window and that the stored
shot has the shape of the frame, not a fixed ratio.

## Syntax

```
for f in *.yaml; do maestro check-syntax "$f"; done
```

`../../scripts/check.sh` runs the same check for the flows in its `MAESTRO_FLOWS` list.
