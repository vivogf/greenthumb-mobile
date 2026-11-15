# iOS Maestro flows

English UI (the mission simulators run in English). Always pass `--udid <simulator UDID>`.

For `auth-*` flows, always pass both `--test-output-dir /tmp/<dir>` and `--debug-output /tmp/<dir>`;
without them Maestro writes into `~/.maestro/tests`, which nobody cleans. Copy out only the
screenshots that a flow names in `takeScreenshot`, then delete the folder, also after a failure.
Never copy `screenshots/step-*.png` or `screen-hierarchy/`: Maestro writes them when a step
fails, and they show the screen as it was, possibly with the key. `device-simulator.log` can
hold on-screen text too.

## Account flows (`auth-*.yaml`)

Run them in this order on one simulator. A shell step between two flows is marked `$`.
Key rules: the key goes only through `xcrun simctl pbpaste/pbcopy` and a mode-600 file; no flow
takes a screenshot while the key is on screen; `inputText` is never used for a real key.

| Step | Flow / command | Covers |
|---|---|---|
| 1 | `$ simctl uninstall` + `install` (no key in the Keychain) | fresh install |
| 2 | `auth-intro.yaml` | 3 welcome slides, "Get started" → Login choose |
| 3 | `$ simctl uninstall` + `install` | fresh install |
| 4 | `auth-skip-relaunch.yaml` | "Skip" → Login choose, still there after relaunch |
| 5 | `auth-create.yaml` | create account, show-key surface, no password-manager button, copy key |
| 6 | `$ (umask 077; xcrun simctl pbpaste <UDID> > <label>.key)` within 60 s | key capture |
| 7 | `auth-continue.yaml` | "Enable reminders?" → "Maybe later" → Dashboard |
| 8 | `auth-relaunch.yaml` | relaunch opens the Dashboard, show-key surface not again |
| 9 | `auth-profile-key.yaml` | key masked, Show/Hide, no password-manager button, tap "Copy key" (the feedback is a checkmark icon, no text) |
| 9a | `$ xcrun simctl pbpaste <UDID> \| cmp -s - <label>.key` within 60 s | the Profile copy put the key on the pasteboard |
| 10 | `auth-signout.yaml` | "Sign out?" Cancel keeps the session; Sign Out → Login choose; relaunch stays signed out |
| 11 | `auth-invalid-keys.yaml` | no password-manager option on sign-in; `not-a-key` and an unknown well-formed key → "Invalid recovery key" |
| 12 | `$ xcrun simctl pbcopy <UDID> < <label>.key`, then `auth-signin.yaml` | sign in by pasting the key |
| 13 | `$ simctl uninstall` + `install` + `auth-reinstall.yaml` | Keychain survives uninstall: signs in by itself |
| 14 | `auth-delete.yaml` | Delete Account screen, Cancel, then delete → Login choose |
| 15 | `auth-signed-out.yaml`, then `$ uninstall` + `install` + `auth-signed-out.yaml` | no sign-in after deletion |

After step 14 the server answers `401` for the old key and the old session.
`shell-profile-version.yaml` is the m1-xcode-shell version check.

## Platform and offline flows (`platform-*.yaml`, `offline-*.yaml`)

Offline = a launch with `-GTBaseURL http://127.0.0.1:9` (OFFLINE-LAUNCH below):
`xcrun simctl launch --terminate-running-process <UDID> com.greenthumbplantcare.debug -GTBaseURL http://127.0.0.1:9`.
Offline flows have no `launchApp`, which would drop the argument. The account is a throwaway made through
the API (`create-anonymous`, key straight to a 600 file) with the plants "Fern Alpha" (due), "Cactus Beta"
(every 6 days) and one more.

| Step | Flow / command | Covers |
|---|---|---|
| 1 | signed out: `platform-privacy-link.yaml`, then AXe/screenshot | VAL-PLAT-001 Safari shows the privacy page |
| 2 | signed out: `platform-support-email.yaml`, then `simctl spawn <UDID> log show --predicate 'eventMessage CONTAINS[c] "mailto"'` | VAL-PLAT-002 (no Mail app on the simulator: the log shows the `mailto` request, the app keeps running) |
| 3 | `$ pbcopy < <label>.key`, `offline-signin.yaml` | online sign-in, saved list |
| 4 | wait > 60 s, `axe button home`, rename a plant with curl, `simctl launch` | VAL-PLAT-003 the new name shows without pull-to-refresh |
| 5 | OFFLINE-LAUNCH twice, `offline-dashboard.yaml -e SINCE_SYNC=60s` (or `5min`) | VAL-OFFLINE-001..003 (the offline icon at 5 min is checked on the screenshot) |
| 6 | `offline-water.yaml` | VAL-OFFLINE-004 |
| 7 | `offline-add.yaml`, OFFLINE-LAUNCH, `offline-add-relaunch.yaml` | VAL-OFFLINE-005 |
| 8 | `offline-care.yaml` | VAL-OFFLINE-006 (watering 6 → 8) |
| 9 | open a plant, `offline-delete.yaml -e PLANT="<name>"` | VAL-OFFLINE-007 |
| 10 | `offline-replay.yaml` twice, `GET /api/plants` after each | VAL-OFFLINE-008/009 (one "Offline M1", deleted plant gone) |

## Shell UI flows (`shell-*.yaml`, m1-ios-ui-adaptation)

Run them on the simulator with the **software keyboard** on: once per simulator,
`xcrun simctl spawn <UDID> defaults write com.apple.keyboard.preferences HardwareKeyboardLastSeen -bool NO`
(and `AutomaticMinimizationEnabled -bool NO`), then reboot the simulator. `axe type` turns the
hardware keyboard back on, so type only with Maestro `inputText`. The keyboard flows end with the
keyboard up: read the frames with `axe describe-ui --udid <UDID>`; on iPhone 17 the keyboard top
(the "Typing Predictions" bar) is at y = 546.

| Step | Flow / command | Covers |
|---|---|---|
| 1 | signed out: `shell-signed-out-back.yaml` (then `axe describe-ui` on Welcome and Login choose) | VAL-SHELL-005 Welcome / Login choose, VAL-SHELL-007 rows 1-2 |
| 2 | signed out: `shell-keyboard-login-name.yaml`, `shell-keyboard-login-key.yaml` (key field stays empty) | VAL-SHELL-006 Login fields |
| 3 | signed in, plant "Fern Alpha": `shell-close-controls.yaml` | VAL-SHELL-007 rows 3-5, VAL-SHELL-008 rows 1-3, VAL-SHELL-009 rows 1-2, VAL-SHELL-010 |
| 4 | `shell-profile-pickers.yaml` | VAL-SHELL-008 rows 5-6 (iOS-only Cancel rows) |
| 5 | `shell-keyboard-notes.yaml`, `shell-keyboard-nameplace.yaml`, `shell-keyboard-nameplace-name.yaml` (then tap `namePlace_cancel`) | VAL-SHELL-006 notes and name/place fields with their Save |
| 6 | Dashboard, Plant detail, Add Plant, Profile, Delete Account: `axe describe-ui` | VAL-SHELL-005: every control and title in y ∈ [62, 840] |

## Plant flows (`plant-*.yaml`, m1-plant-flows)

One throwaway account A made in the app (`auth-create.yaml`, `pbpaste`, `auth-continue.yaml`), English UI,
software keyboard on. Server checks use `GET /api/plants` with A's session (curl reads the key from its 600 file).
Dates for `plant-add.yaml`: `DAY="$(date -v-1d '+%A, %B %-d, %Y')"`, `SHORT="$(date -v-1d '+%m/%d/%Y')"`, `PREV=no`
(use `-v-10d` for the overdue plant; `PREV=yes` when that day is in the previous month).

| Step | Flow / command | Covers |
|---|---|---|
| 1 | `plant-empty.yaml`, then `plant-add-form.yaml` | VAL-PLANT-001, 002 |
| 2 | `plant-add.yaml -e NAME="Ficus M1" -e LESS=2 -e WATER=5 -e DAY=<yesterday> -e SHORT=<yesterday> -e PREV=no -e LOCATION=Kitchen -e NOTES="m1 note"` | VAL-PLANT-003, 004 (server: water 5, last watered yesterday) |
| 3 | `plant-add.yaml -e NAME="Overdue M1" … <10 days ago> -e LOCATION=none -e NOTES=none` | the overdue plant for step 9 |
| 4 | `plant-search.yaml -e MATCH="Ficus M1" -e OTHER="Overdue M1" -e QUERY=Ficu` | VAL-PLANT-005 |
| 5 | `plant-dashboard-open.yaml -e PLANT="Overdue M1"`, `$ curl PATCH {"name":"Renamed M1"}`, `plant-pull-refresh.yaml` | VAL-PLANT-006 |
| 6 | `plant-season.yaml -e OPTION=off -e CHECK=no` | Seasonal watering "Off" for steps 7-11 |
| 7 | `plant-detail.yaml -e LINE="Water in 4 days"`, then `plant-name-place.yaml` | VAL-PLANT-007, 008 |
| 8 | `plant-notes.yaml -e PLANT="Ficus M1b"`, then `plant-notes-check.yaml -e PLANT="Ficus M1b"` | VAL-PLANT-009 |
| 9 | `plant-water.yaml -e PLANT="Renamed M1"` | VAL-PLANT-010 (server: last watered today) |
| 10 | `plant-care.yaml -e PLANT="Renamed M1"` | VAL-PLANT-011..014 (server: water 8, fertilize not null) |
| 11 | `plant-delete.yaml -e PLANT="Renamed M1"` | VAL-PLANT-015, 016 (server: the id is gone) |
| 12 | `$ curl PATCH` "Ficus M1b" to every 6 days, watered today; `plant-season.yaml -e OPTION=north -e CHECK=no`; `$ simctl terminate` + `launch`; `plant-season.yaml -e OPTION=north -e CHECK=yes` | VAL-PLANT-018 |
| 13 | `plant-winter.yaml -e PLANT="Ficus M1b" -e HINT=shown -e LINE="Water in 9 days"`; `plant-season.yaml -e OPTION=off -e CHECK=no`; `plant-winter.yaml … -e HINT=hidden -e LINE="Water in 6 days"` | VAL-PLANT-019 |
| 14 | rename a plant of A to "Only A"; `auth-signout.yaml`; `auth-create.yaml` + `pbpaste` (B) + `auth-continue.yaml`; `plant-accounts.yaml -e ACCOUNT=b`; `$ curl GET /api/plants` with B; `auth-signout.yaml`; `$ pbcopy < A.key`; `auth-signin-plain.yaml`; `plant-accounts.yaml -e ACCOUNT=a` | VAL-PLANT-017 |
| 15 | `auth-delete.yaml` (A), `$ curl DELETE /api/auth/account` (B), login → 401 for both | cleanup |

## Photo flows (`photo-*.yaml`, m2-gallery-photos)

iOS has no camera option: the Add Plant photo sheet, the plant cover sheet and the photo diary sheet
offer only the gallery (`platformHasCamera = false`). The gallery is the system picker (PHPicker). It
runs out of process, so Maestro and `axe describe-ui` cannot see it; `photo-pick.sh` taps it by
coordinates with AXe. A picker step is always three commands: a `*-open.yaml` flow that opens the
picker, `photo-pick.sh <UDID> pick <column>` or `photo-pick.sh <UDID> cancel`, and the matching
`*-picked.yaml` flow (no `launchApp`).

Setup: a throwaway account through the API (`create-anonymous`, key straight to a 600 file),
`auth-signin-plain.yaml`, then once `xcrun simctl addmedia <UDID> fixtures/f-jpeg-p.jpg fixtures/f-heic.heic`.
The picker then shows f-jpeg-p (orange) in column 1 and f-heic (green) in column 2.
`img-check.sh <url>` is the IMG-CHECK of the validation contract (format, size, APP1 segments).

| Step | Flow / command | Covers |
|---|---|---|
| 1 | `photo-add-open.yaml -e ACTION=gallery`, `photo-pick.sh <UDID> cancel`, `photo-add-picked.yaml -e RESULT=cancelled -e NAME=x` | VAL-PHOTO-001, VAL-PHOTO-013 (a) |
| 2 | `photo-add-open.yaml -e ACTION=gallery`, `photo-pick.sh <UDID> pick 2`, `photo-add-picked.yaml -e RESULT=picked -e NAME=PhotoFern` | VAL-PHOTO-005, 006 |
| 3 | `$ curl GET /api/plants` → `photo_url` scheme; `img-check.sh <photo_url>` | VAL-PHOTO-006, 008 (JPEG 800×600, no APP1) |
| 4 | `photo-cover-open.yaml -e NAME=PhotoFern -e ACTION=gallery`, `photo-pick.sh <UDID> cancel`, `photo-cover-picked.yaml -e RESULT=cancelled`; `photo_url` the same after 10 s | VAL-PHOTO-002, VAL-PHOTO-013 (b) |
| 5 | `photo-cover-open.yaml … -e ACTION=gallery`, `photo-pick.sh <UDID> pick 1`, `photo-cover-picked.yaml -e RESULT=picked`; new `photo_url`, `img-check.sh` | VAL-PHOTO-009 (JPEG 800×800, no APP1) |
| 6 | `photo-diary-open.yaml -e NAME=PhotoFern -e ACTION=gallery`, `photo-pick.sh <UDID> cancel`, `photo-diary-picked.yaml -e RESULT=cancelled -e CAPTION=x`; photo count the same | VAL-PHOTO-003, VAL-PHOTO-013 (c) |
| 7 | `photo-diary-open.yaml … -e ACTION=gallery`, `photo-pick.sh <UDID> pick 2`, `photo-diary-picked.yaml -e RESULT=picked -e "CAPTION=Diary one"`; `$ curl GET /api/plants/<id>/photos`, `img-check.sh <url>` | VAL-PHOTO-010, 011 |
| 8 | `photo-diary-delete.yaml -e NAME=PhotoFern -e "CAPTION=Diary one"`; photo count 0 | VAL-PHOTO-012 |
| 9 | OFFLINE-LAUNCH, `photo-offline.yaml -e NAME=PhotoFern` (check the cover on both screenshots) | VAL-PHOTO-014 |
| 10 | `$ curl DELETE /api/auth/account`, `/me` and login → 401 | cleanup |
