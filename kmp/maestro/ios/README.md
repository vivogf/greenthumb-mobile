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
picker, `photo-pick.sh <UDID> pick <column> [row]` or `photo-pick.sh <UDID> cancel`, and the matching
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

## Journal flows (`journal-*.yaml`, m2-journal-ai)

Setup: a throwaway account through the API with plants `JournalFern` (last watered two weeks ago, so it is due) and
`AiFern`, then `auth-signin-plain.yaml`. English UI. Server checks use the account's session:
`GET /api/plants/<id>/events?limit=50` (filter the text; never print the key or the cookie).

| Step | Flow / command | Covers |
|---|---|---|
| 1 | `journal-note.yaml -e NAME=JournalFern -e ACTION=add -e "TODAY=$(date '+%b %-d')"`; events have a `note` "Note iOS 1" | VAL-JOURNAL-001 |
| 2 | `journal-note.yaml … -e ACTION=cancel`; the event is still there | VAL-JOURNAL-003 |
| 3 | `journal-note.yaml … -e ACTION=delete`; no event with that text | VAL-JOURNAL-004 |
| 4 | `journal-water.yaml -e NAME=JournalFern -e "TODAY=$(date '+%b %-d')"` | VAL-JOURNAL-002, 005 |
| 5 | `$ simctl launch … -GTBaseURL http://127.0.0.1:9`, `journal-offline.yaml -e NAME=JournalFern`; no "Offline note" event | VAL-JOURNAL-006 |

`journal-find.yaml -e NAME=<plant> -e TEXT=<regex> -e SHOT=<name>` scrolls to a journal entry (VAL-AI-009).

## Smart camera flows (`smartcam-*.yaml`, `addplant-identify.yaml`, m2-journal-ai)

iOS has no in-app camera, so the smart camera starts on a gallery screen (`smartcam_screen`): ✕, the plant chip,
the mode hint, «Растение · Болезнь» and «Выбрать из галереи» (`smartcam_gallery`). No viewfinder, shutter, flash
or "camera unavailable" card; `smartcam-no-camera.yaml` (English texts and tags) and
`smartcam-no-camera-ids.yaml` (tags only) assert that. The picked photo goes to the usual after-shot screen.

Setup: as for the journal flows, plus once `xcrun simctl addmedia <UDID> fixtures/f-plant.jpg fixtures/f-leaf.jpg`
(see `fixtures/README.md` for the sources and licences). The picker grid is sorted by the date the photo was
taken: with the four fixtures and the simulator's sample photos, f-leaf is `pick 3 1` and f-plant (EXIF date
2008) is `pick 2 4`. Check on a screenshot of the picker first. Pl@ntNet answers with the common name in the
UI language ("Swiss cheese plant" in English, «Монстера…» in Russian).

| Step | Flow / command | Covers |
|---|---|---|
| 1 | `smartcam-open.yaml -e LAUNCH=yes -e MODE=plant -e ACTION=gallery`, `photo-pick.sh <UDID> pick 2 4`, `smartcam-after.yaml -e RESULT=picked -e MODE=plant` | VAL-AI-001, 002, 003 (plant), 004 (15 s, nothing sent) |
| 2 | `smartcam-retake.yaml`, `photo-pick.sh <UDID> pick 3 1`, `smartcam-after.yaml -e RESULT=picked -e MODE=disease` | VAL-AI-003 (disease) |
| 3 | `smartcam-diagnose.yaml -e EXPECT=result -e PLANT=AiFern`; `journal-find.yaml -e NAME=AiFern -e "TEXT=(Что с растением\?\|Plant check): .*" -e SHOT=aifern-journal`; `$ curl GET /api/plants/<id>/photos` has the "Plant check: …" caption | VAL-AI-008, 009 |
| 4 | step 1 again, then `smartcam-identify.yaml -e EXPECT=result` | VAL-AI-005, 006 (English name) |
| 5 | `$ simctl launch … -AppleLanguages '(ru)' -AppleLocale ru_RU`, `smartcam-ru.yaml -e STEP=open`, `photo-pick.sh <UDID> pick 2 4`, `smartcam-ru.yaml -e STEP=result` | VAL-AI-001, 002 in Russian; VAL-AI-005, 006 («Монстера», «по виду») |
| 6 | `smartcam-plant-check.yaml -e NAME=AiFern` | VAL-AI-010 |
| 7 | `smartcam-open.yaml -e LAUNCH=yes -e MODE=plant -e ACTION=gallery`, `photo-pick.sh <UDID> cancel`, `smartcam-after.yaml -e RESULT=cancelled -e MODE=plant` | VAL-PHOTO-013 (d) |
| 8 | `photo-add-open.yaml -e ACTION=gallery`, `photo-pick.sh <UDID> pick 2 4`, `addplant-identify.yaml` | VAL-AI-007 |
| 9 | `$ simctl launch … -GTBaseURL http://127.0.0.1:9`, `smartcam-open.yaml -e LAUNCH=no -e MODE=plant -e ACTION=gallery`, `photo-pick.sh <UDID> pick 2 4`, `smartcam-after.yaml -e RESULT=picked -e MODE=plant`, `smartcam-identify.yaml -e EXPECT=offline` | VAL-AI-011 |
| 10 | the same offline launch, `smartcam-open.yaml -e LAUNCH=no -e MODE=disease -e ACTION=gallery`, `photo-pick.sh <UDID> pick 3 1`, `smartcam-after.yaml -e RESULT=picked -e MODE=disease`, `smartcam-diagnose.yaml -e EXPECT=offline` | VAL-AI-012 |
| 11 | `plutil -extract NSCameraUsageDescription raw -o - <app>/Info.plist` and `NSPhotoLibraryUsageDescription` for the Debug and Release builds: both exit 1 | VAL-PHOTO-004 |
| 12 | `$ curl DELETE /api/auth/account`, `/me` and login → 401 | cleanup |

### No camera wording on iOS (`smartcam-wording.yaml`, `smartcam-wording-ax.sh`, m3-ios-camera-wording)

VAL-AI-013: on iOS ✕ reads "Close" / «Закрыть» and a failed plant cover download says "Could not load the photo.
Choose another photo." / «Не удалось загрузить фото. Выберите другое фото.». Setup: a throwaway account through the
API with plant `CwFern` whose cover the app cannot decode. The server accepts only image data URLs for `photo_url`
(a plain URL gets 400), so `PATCH /api/plants/<id>` with `{"photo_url":"data:image/jpeg;base64,/9j/4AAA"}`: a
6-byte JPEG header the server stores and serves (200 `image/jpeg`) and the app cannot decode. Sign in with
`auth-signin-plain.yaml`. The flow has no `launchApp`; before each `start` and `failure` step run RELAUNCH with
`-AppleLanguages '(en)' -AppleLocale en_US` or `-AppleLanguages '(ru)' -AppleLocale ru_RU`. Always pass
`-e LANG=<en|ru> -e MODE=<plant|disease> -e NAME=CwFern`. After each screen run
`smartcam-wording-ax.sh <UDID> <out dir> <name>`: it saves the `axe describe-ui` dump, prints the `smartcam_close`
label, and exits 1 on the VAL-AI-013 words "camera", "Take a new one", «камер» or «Снимите» (any case; the feature
name "Smart camera" / «Умная камера» is exempt, and AI result text such as «на снимке» passes). Selftest without a
simulator: `bash smartcam-wording-ax-selftest.sh` («на снимке» passes; «Снимите новое», «Закрыть камеру» fail). Exit codes: 0 clean, 1 camera word, 2 unreadable JSON.

| # | Steps, per language | Screen |
|---|---|---|
| 1 | RELAUNCH, `-e STEP=start -e MODE=plant`, ax | start, «Растение» |
| 2 | RELAUNCH, `-e STEP=start -e MODE=disease`, ax | start, «Болезнь» |
| 3 | RELAUNCH, `-e STEP=failure`, ax | cover-load failure (hint text asserted) |
| 4 | `-e STEP=gallery`, `photo-pick.sh <UDID> pick <col> <row>` (a leaf photo; screenshot the picker first), `-e STEP=aftershot`, ax | after-shot |
| 5 | `-e STEP=result`, ax; then `axe swipe` up and ax again for the lower part | diagnosis result |

## Theme and language flows (`theme-*.yaml`, `language-*.yaml`, m2-theme-locale)

Setup: a throwaway account through the API with plant `DiaryFern` and one diary photo captioned
"Diary RU" (`POST /api/plants`, then `POST /api/plants/<id>/photos {photo, caption}`), signed in with
`auth-signin-plain.yaml`. These flows have no `launchApp`: start each one right after
`xcrun simctl terminate <UDID> com.greenthumbplantcare.debug; xcrun simctl launch <UDID> com.greenthumbplantcare.debug`
(RELAUNCH below). `pixel.sh <UDID> <out.png>` is the PIXEL check of the validation contract: it takes a
screenshot and prints the luminance of a 30×30 patch of empty page at (24, 1800) px. Run it only on the
Plants tab. The device language is changed with
`xcrun simctl spawn <UDID> defaults write -g AppleLanguages '("ru-RU")'` and `… AppleLocale ru_RU` plus a
reboot; restore `'("en-US","ru-US")'` and `en_US` afterwards.

| Step | Flow / command | Covers |
|---|---|---|
| 1 | fresh install, `theme-pick.yaml -e OPTION=none -e VALUE=Automatic -e SHOT=theme-default` | VAL-THEME-001 |
| 2 | `simctl ui appearance light`, `theme-pick.yaml -e OPTION=Dark -e VALUE=Dark -e SHOT=plants-dark`, `pixel.sh` | VAL-THEME-002 (dark) |
| 3 | RELAUNCH, `pixel.sh` | VAL-THEME-003 (dark) |
| 4 | `appearance dark`, `theme-pick.yaml -e OPTION=Light -e VALUE=Light -e SHOT=plants-light`, `pixel.sh`; RELAUNCH, `pixel.sh` | VAL-THEME-004 (light twice) |
| 5 | `theme-pick.yaml -e OPTION=Automatic -e VALUE=Automatic -e SHOT=auto-start`; `appearance light`, 3 s, `pixel.sh`; `appearance dark`, 3 s, `pixel.sh` | VAL-THEME-005 |
| 6 | fresh install (English device), `language-dashboard.yaml -e LANG=en -e ROW=yes -e SHOT=dashboard-en` | VAL-LOCALE-001 (a) |
| 7 | `language-pick.yaml -e TO=ru`; RELAUNCH; `language-dashboard.yaml -e LANG=ru -e ROW=yes -e SHOT=dashboard-ru-relaunch` | VAL-LOCALE-002 |
| 8 | `language-pick.yaml -e TO=en`; RELAUNCH; `language-dashboard.yaml -e LANG=en -e ROW=yes -e SHOT=dashboard-en-relaunch` | VAL-LOCALE-003 |
| 9 | RELAUNCH, `language-datepicker.yaml -e LANG=en`; `language-pick.yaml -e TO=ru`; RELAUNCH; `language-datepicker.yaml -e LANG=ru` | VAL-LOCALE-005 |
| 10 | Russian UI, RELAUNCH, `language-diary.yaml -e NAME=DiaryFern -e "CAPTION=Diary RU"` | VAL-LOCALE-006 |
| 10b | RELAUNCH, `language-pick.yaml -e TO=en` (English chosen in the app, app running); `settings-language.sh <UDID> Русский`; READ-LANG → `("ru-US", "en-US")`; RELAUNCH, `language-dashboard.yaml -e LANG=ru -e ROW=yes -e SHOT=dashboard-ru-settings-relaunch`; RELAUNCH, `language-dashboard.yaml -e LANG=ru -e ROW=no -e SHOT=dashboard-ru-settings-relaunch-2`; `language-pick.yaml -e TO=en`; RELAUNCH, `language-dashboard.yaml -e LANG=en -e ROW=yes -e SHOT=dashboard-en-after-settings` | VAL-LOCALE-007 |
| 11 | `language-pick.yaml -e TO=en`; Russian device + reboot; launch; `language-dashboard.yaml -e LANG=en -e ROW=yes -e SHOT=dashboard-en-on-ru-device` | VAL-LOCALE-004 |
| 12 | still the Russian device: uninstall + install + launch (the Keychain signs in by itself); `language-dashboard.yaml -e LANG=ru -e ROW=yes -e SHOT=dashboard-ru`; restore the device language | VAL-LOCALE-001 (b) |
| 13 | `$ curl DELETE /api/auth/account`, login → 401 | cleanup |

`language-pick.yaml` ends on Profile and `language-datepicker.yaml` on Add Plant: RELAUNCH before the next flow.

iOS Settings language (VAL-LOCALE-007): `settings-language.sh <UDID> <Русский|English>` drives Settings → Apps →
GreenThumb Debug → Language with AXe (English device; ends on the Home Screen). The pane writes the app's own
preferences file in its data container, and iOS terminates the running app. READ-LANG =
`xcrun simctl spawn <UDID> defaults read "$(xcrun simctl get_app_container <UDID> com.greenthumbplantcare.debug data)/Library/Preferences/com.greenthumbplantcare.debug.plist" AppleLanguages`
(`gt_app_language_written` in the same file is the tag the app itself last wrote). Do not use
`simctl spawn … defaults write com.greenthumbplantcare.debug …`: it writes a file outside the container that the
app never reads (`defaults read` of that domain answers "Domain … not found"). The pane's first row (the device
language, "Default") removes the app's key; the app then adopts the language iOS shows it (the first device
language it has, else English). A launch with an `-AppleLanguages` argument never saves the argument; if that launch
is the first one after the Default row, the Default choice is lost and the saved language stays.

The calendar's first weekday comes from the device (region and Settings → General → Language & Region → First Day
of Week), not from the app language: GT-Mission-A has `AppleFirstWeekday = {gregorian = 2}`, so it starts on Monday
in both languages there.

## Progress and species catalog flows (`progress-open.yaml`, `catalog-*.yaml`, m2-progress-catalog)

Setup: a throwaway account through the API, `auth-signin-plain.yaml`, English UI. The plant is added in the
app with a species (step 4); it gives `first_plant`. Server checks use the account's session:
`GET /api/plants` (`species_id`) and `GET /api/progress` (`streak.current`). None of these flows has
`launchApp`: start each after a plain `simctl launch --terminate-running-process` (online) or OFFLINE-LAUNCH.
Cyrillic works with Maestro `inputText` on iOS; no pasteboard step is needed.

| Step | Flow / command | Covers |
|---|---|---|
| 1 | OFFLINE-LAUNCH, `catalog-search.yaml -e "QUERY=Swiss cheese" -e "EXPECT=Monstera deliciosa" -e SHOT=catalog-en-offline` | VAL-CATALOG-001 |
| 2 | OFFLINE-LAUNCH, `catalog-search.yaml -e QUERY=zzqxv -e EXPECT=none -e SHOT=catalog-no-match` | VAL-CATALOG-003 |
| 3 | `language-pick.yaml -e TO=ru`; OFFLINE-LAUNCH, `catalog-search.yaml -e QUERY=тещин -e "EXPECT=Dracaena trifasciata" -e SHOT=catalog-ru-yo`; then `language-pick.yaml -e TO=en` | VAL-CATALOG-002 |
| 4 | `catalog-add.yaml`; `$ GET /api/plants` → `species_id` monstera-deliciosa | VAL-CATALOG-004, 005 |
| 5 | `$ PATCH last_watered_date` to yesterday (a plant added today is already watered today, so "Water Plant" sends nothing new and the server records no watering); `progress-open.yaml -e "WATER=Swiss cheese plant" -e STATE=loaded -e CURRENT=<streak.current> -e SHOT=progress-loaded`; `$ GET /api/progress` | VAL-PROGRESS-001..004 |
| 6 | OFFLINE-LAUNCH, `progress-open.yaml -e WATER=none -e STATE=saved -e CURRENT=<same> -e SHOT=progress-offline` | VAL-PROGRESS-005 (see the note in the flow: the seam keeps the path monitor online, so the note reads "Couldn’t update. Showing saved progress from …") |
| 7 | `catalog-care.yaml -e "PLANT=Swiss cheese plant" -e STEP=change`; `$ GET /api/plants` → dracaena-trifasciata | VAL-CATALOG-006 |
| 8 | `catalog-care.yaml -e "PLANT=Swiss cheese plant" -e STEP=remove`; `$ GET /api/plants` → `species_id` null | VAL-CATALOG-007 |
| 9 | `$ curl DELETE /api/auth/account`, login → 401 | cleanup |

## Milestone 2 shell sweep (`shell-m2-*.yaml`, `smartcam-another-photo.yaml`, m2-ios-ui-sweep)

Setup: a throwaway account through the API with plant `SweepFern` (a cover photo set by `PATCH photo_url` and one
diary photo by `POST /api/plants/<id>/photos`) and a second plant, `auth-signin-plain.yaml`, English UI, software
keyboard on, `xcrun simctl addmedia <UDID> fixtures/f-plant.jpg fixtures/f-leaf.jpg` (f-plant is `pick 3 4`, f-leaf
`pick 3 1` on GT-Mission-A; check a picker screenshot first). Keyboard steps end with the keyboard up: read the
frames with `axe describe-ui` (keyboard top y = 546).

| Step | Flow / command | Covers |
|---|---|---|
| 1 | `shell-m2-close-controls.yaml -e PLANT=SweepFern` | VAL-SHELL-012: M1-P1 rows 6-10 (QR by Maestro only), M1-P2 rows 7-10 and 12 |
| 2 | `axe describe-ui` on Progress and on the smart camera (`smartcam-open.yaml -e LAUNCH=yes -e MODE=plant -e ACTION=none`) | VAL-SHELL-011 safe areas (y ∈ [62, 840]) |
| 3 | `smartcam-open.yaml -e LAUNCH=yes -e MODE=plant -e ACTION=gallery`, `photo-pick.sh <UDID> pick 3 4`, `smartcam-another-photo.yaml -e STEP=plant -e PLANT=SweepFern` | VAL-AI-003 (plant, "Choose another photo" on the after-shot and the result), M1-P1 rows 8 (`smartcam_back` shown) and 11 (draft route Back) |
| 3b | `smartcam-open.yaml -e LAUNCH=yes -e MODE=plant -e ACTION=gallery`, `pick 3 4`, `smartcam-another-photo.yaml -e STEP=back` | M1-P1 row 8: `smartcam_back` on the result returns to the Dashboard |
| 4 | `smartcam-open.yaml -e LAUNCH=yes -e MODE=disease -e ACTION=gallery`, `pick 3 1`, `STEP=disease`; `pick 3 1`, `STEP=diagnose`; `pick 3 1`, `STEP=note` + `axe describe-ui` | VAL-AI-003 (disease), M1-P2 row 14 (pick-plant Cancel), smart camera note above the keyboard |
| 5 | `shell-m2-keyboard.yaml -e FIELD=journal` / `species` / `search` (+ `axe describe-ui` each) | VAL-SHELL-011 journal note + "Add note", species search, "No plants found" above the keyboard |
| 6 | `photo-diary-open.yaml -e NAME=SweepFern -e ACTION=gallery`, `pick 3 4`, `shell-m2-keyboard.yaml -e FIELD=caption` + `axe describe-ui`, `shell-m2-close-picked.yaml -e SHEET=caption`; photo count unchanged | VAL-SHELL-011 caption + "Save photo", M1-P2 row 11 |
| 7 | `photo-add-open.yaml -e ACTION=gallery`, `pick 3 4`, `addplant-identify.yaml`, `shell-m2-close-picked.yaml -e SHEET=identify` | M1-P2 row 13 |
| 8 | `$ curl DELETE /api/auth/account`, login → 401 | cleanup |

"Add to my plants" replaces the smart camera in the back stack (as on Android): Back on that Add Plant returns to
the screen the smart camera was opened from.

## Release prep flows (`release-*.yaml`, `photo-viewer-edge.yaml`, m2-release-prep)

Release app id `com.greenthumbplantcare`, name "GreenThumb"; build with `bash scripts/ios-build.sh Release <UDID>`
and install `iosApp/build/DerivedData/Build/Products/Release-iphonesimulator/GreenThumb.app`.

| # | Steps | Checks |
|---|---|---|
| 1 | fresh install, `simctl launch <UDID> com.greenthumbplantcare`, `release-first-screen.yaml`; no `GreenThumb*.ips` newer than the launch in `~/Library/Logs/DiagnosticReports` | VAL-RELEASE-003 |
| 2 | `simctl terminate`, `simctl launch … com.greenthumbplantcare -GTBaseURL http://127.0.0.1:9`, `release-first-screen.yaml`, `release-create.yaml`, then `pbpaste` into a 600 key file; login-recovery with that key answers 200 on production; delete the account | VAL-RELEASE-004 (KEY-SAFE) |
| 3 | Debug app signed in with plant NAME that has one diary photo (seed by API: `POST /api/plants/:id/photos {photo, caption}`), `photo-viewer-edge.yaml -e NAME=… -e CAPTION=…`; the bottom 102 px (34 pt at 3x) of `viewer-full.png` are black, Close / Delete photo sit below the status bar | viewer covers the home-indicator strip |
| 4 | `axe button home`, swipe to the page with "GreenThumb Debug" (`axe describe-ui`), screenshot | VAL-RELEASE-005 (Home Screen icon) |

`check-ios.sh` checks the built bundles (icon, launch colour, localizations, InfoPlist.strings, privacy manifest);
`check-ios-selftest.sh` section 5b proves the InfoPlist.strings parity step (VAL-RELEASE-008).

## Kill-switch flows (`kill-*.yaml`, m3-firebase-killswitch)

The blocked state comes only from the Debug override file; never change Remote Config.
`DATA=$(xcrun simctl get_app_container <UDID> <app id> data)`, override = `$DATA/Documents/debug_min_supported_build`.
Relaunch after each change: `xcrun simctl launch --terminate-running-process <UDID> <app id>` (no flow has `launchApp`).
Maestro `env:` defaults override `-e` values, so these flows have none: always pass every `-e` value.
Remote Config evidence: stream `log stream --level debug --predicate 'subsystem CONTAINS "firebase" OR process CONTAINS "GreenThumb"'`
during a launch with `-FIRDebugEnabled`, then look for `[I-RCN000050] config fetch completed. Error: nil StatusCode: 200`.
Release fetches at most once an hour (Android parity), so use a fresh Release install for the fetch line.

| # | Steps | Checks |
|---|---|---|
| 1 | Debug, no override, launch with `-FIRDebugEnabled`, `kill-not-blocked.yaml -e APP=com.greenthumbplantcare.debug -e SHOT=kill-real-value-debug` | VAL-KILL-001/002 |
| 2 | Release fresh install, launch `com.greenthumbplantcare -FIRDebugEnabled`, `kill-not-blocked.yaml -e APP=com.greenthumbplantcare -e SHOT=kill-real-value-release` | VAL-KILL-003 |
| 3 | signed in with a plant, override `11`, `kill-blocked.yaml -e UI_LANG=en` | VAL-KILL-004/006 |
| 4 | `kill-store.yaml`, then `axe describe-ui --udid <UDID> \| grep -o 'apps\.apple\.com[^"]*'` | VAL-KILL-008 (Safari, App Store search) |
| 5 | override `10`, then `5`: `kill-not-blocked.yaml -e APP=… -e SHOT=kill-equal-10` / `kill-below-5` | VAL-KILL-009 |
| 6 | override removed: `kill-not-blocked.yaml -e APP=… -e SHOT=kill-unblocked` | VAL-KILL-010 |
| 7 | `language-pick.yaml -e TO=ru` (no override), override `11`, `kill-blocked.yaml -e UI_LANG=ru` | VAL-KILL-005 |
| 8 | Release, override `99`, `kill-not-blocked.yaml -e APP=com.greenthumbplantcare -e SHOT=kill-release-ignores-override` | VAL-KILL-013 |

The fail-open cases (fetch error, no bridge, a fetch that never answers) are the iosTest `RemoteKillSwitchIosTest`.
Without a fresh value (error, throw, 8 s deadline) the last activated value applies, like Android.

## Crashlytics checks (`crashlytics-grep.sh`, m3-crashlytics)

No Maestro flow: the checks are launches with arguments, the simulator log and file greps.
Debug collection is off unless the launch has `-GTCrashlyticsCollection YES`; Release is always on.
`-GTTestCrash swift|kotlin` crashes the Debug app 3 s after launch (Swift `fatalError`, or a Kotlin
`IllegalStateException` thrown in a main-queue block). Both arguments are compiled out of Release;
`check-ios.sh` checks their texts are in the Debug binary and absent from the Release binary.
Log: stream with the predicate above during a `-FIRDebugEnabled` launch. Crash reports:
`~/Library/Logs/DiagnosticReports/GreenThumb*.ips`.

Crashlytics stores the collection setting, and the stored value decides at the next start. So the
first Debug launch without the flag after a flagged launch still logs `Automatic data collection is
enabled`; the launch after it logs `disabled`. A fresh install starts disabled (Info.plist
`FirebaseCrashlyticsCollectionEnabled = NO` in Debug).

Crashlytics writes exception names, reasons, frames and log lines **hex-encoded**, so a plain
`grep` of its files never finds message text. `crashlytics-grep.sh` counts each pattern as plain
text and as hex in the Crashlytics folders under the data container's `Library`, plus plain text in
the `.ips` files after `--`. It prints counts only:

```bash
bash kmp/maestro/ios/crashlytics-grep.sh <UDID> com.greenthumbplantcare.debug \
  -e IllegalStateException -e 'GT test crash (kotlin)' -e 'kfun:' -e site.xmpp.greenthumb   # VAL-CRASH-005
bash kmp/maestro/ios/crashlytics-grep.sh <UDID> com.greenthumbplantcare.debug \
  -f "$MD/test-accounts/<label>.key" -- <new .ips files>                                    # VAL-CRASH-011: total=0
```

| # | Steps | Checks |
|---|---|---|
| 1 | uninstall + install Debug; launch `-FIRDebugEnabled -GTTestCrash swift`; relaunch `-FIRDebugEnabled`, stream 60 s | VAL-CRASH-001: 0 `Completed report submission` |
| 2 | launch `-FIRDebugEnabled -GTCrashlyticsCollection YES -GTTestCrash swift`; new `.ips` has `DebugTestCrash` frames | VAL-CRASH-002 |
| 3 | relaunch `-FIRDebugEnabled -GTCrashlyticsCollection YES`, stream 60 s | VAL-CRASH-003: `Packaged report with id`, `Completed report submission` |
| 4 | launch `… -GTTestCrash kotlin`; new `.ips` has `kotlin::TerminateWithUnhandledException`, `TerminateHandler`, `kfun:site.xmpp.greenthumb.ios.IosCrashHook` | VAL-CRASH-004 |
| 5 | before relaunch: the VAL-CRASH-005 helper call above (hex counts > 0) | VAL-CRASH-005 |
| 6 | relaunch with the flag, stream 60 s | VAL-CRASH-006 |
| 7 | Release: launch `-GTTestCrash swift`, then `kotlin`; app alive after 20 s, no new `.ips` | VAL-CRASH-007 |
| 8 | Release: launch `-FIRDebugEnabled` | VAL-CRASH-008: `Version 13.2.0`, `Automatic data collection is enabled` |
| 9 | `bash kmp/scripts/check-ios.sh --release`: Release dSYM and the `Crashlytics upload-symbols` phase lines in its summary | VAL-CRASH-009/010 |

## Notification flows (`notif-*.yaml`, m3-notifications)

iOS has local notifications only (no paid Apple account, no APNs/FCM). The Profile switch is ON exactly when iOS
allows notifications and the user has not turned it off in Profile (a local flag); nothing is subscribed on the
server. A fresh notification permission = `simctl uninstall` + `install` (the Keychain survives, so a signed-in
account signs in again by itself). The system alert follows the app language (Allow / Разрешить).
FLOW = `maestro --udid <UDID> test --test-output-dir /tmp/<dir> --debug-output /tmp/<dir>/debug <flow> -e …`.
RELAUNCH = `xcrun simctl launch --terminate-running-process <UDID> com.greenthumbplantcare.debug`
(+ `-AppleLanguages '(ru)' -AppleLocale ru_RU` for Russian). No notif flow has `launchApp`.

| Step | Flow / command | Covers |
|---|---|---|
| 1 | fresh install, RELAUNCH (en), `notif-create.yaml -e UI_LANG=en`, `pbpaste` the key (KEY-SAFE), `notif-enable.yaml -e UI_LANG=en -e ANSWER=allow` | VAL-NOTIF-001 (en), 002, 003 |
| 2 | `notif-profile.yaml -e UI_LANG=en -e STEP=note`; RELAUNCH, `STEP=on` | VAL-NOTIF-013 (en, granted), 008 |
| 3 | `STEP=test`, screenshot (`simctl io screenshot`) 5–7 s after the tap | VAL-NOTIF-010 (banner over the app) |
| 4 | `STEP=on`, `axe tap --label "Send Test Notification"`, `axe tap --label OK`, `axe button home`; poll `axe describe-ui` for the "GreenThumb 💚" banner (it comes about 6 s after the tap, y ≈ 59–125 pt), `axe tap -x 201 -y 92` | VAL-NOTIF-012: the app opens where it was, no plant detail |
| 5 | plant by API; `sed 's/PLANT_ID/<id>/' notif-foreground.apns.template > /tmp/fg.apns`; RELAUNCH, `simctl push <UDID> com.greenthumbplantcare.debug /tmp/fg.apns`, screenshot after 1.5 s, `notif-still-dashboard.yaml -e PLANT=<name>` | VAL-NOTIF-011 |
| 6 | `STEP=off`; RELAUNCH; `STEP=off-check`; `STEP=on-again` | VAL-NOTIF-009 |
| 7 | `GET /api/push/fcm-subscription` with the account's session → `subscribed: false` | VAL-NOTIF-014 |
| 8 | second account: fresh install, RELAUNCH (ru), `notif-create.yaml -e UI_LANG=ru`, `pbpaste`, `notif-enable.yaml -e UI_LANG=ru -e ANSWER=deny`; `notif-profile.yaml -e UI_LANG=ru -e STEP=note` | VAL-NOTIF-001 (ru), 004, 013 (ru, before the permission) |
| 9 | fresh install, RELAUNCH (en), `STEP=prompt-deny` | VAL-NOTIF-007 |
| 10 | fresh install, RELAUNCH (en), `STEP=prompt-allow -e HOUR=09:00` | VAL-NOTIF-005, 006 (Notification Time picker, Cancel keeps 09:00) |
| 11 | delete both accounts (`DELETE /api/auth/account`, relogin 401) | cleanup |

VAL-NOTIF-015 greps must skip `iosApp/build/` (SwiftPM checkouts of the Firebase SDK contain samples with
`registerForRemoteNotifications` and `aps-environment`):
`grep -rn registerForRemoteNotifications iosApp/GreenThumb shared/src/iosMain` and
`find iosApp -path iosApp/build -prune -o -name '*.entitlements' -print | xargs grep -l aps-environment` both print
nothing. In `PushTokens.ios.kt` the only `PushSubscriptions` match is the constructor parameter that the common
signature requires; it is ignored (no call, no `/api/push/`).

## Link flows (`link-*.yaml`, `link-push.sh`, `*.apns`, m3-deep-links)

A notification tap with `plant_id` (string or number) and a `greenthumbdebug://plant/<id>` link (Release:
`greenthumb://`) open the plant through `IosLaunchLinks` and the common nav graph. The common rules apply:
signed out → the link waits and opens after sign-in; unknown id → "Plant not found"; the kill-switch
update screen stays; offline opens the cached plant; a link is used once. Anything else only opens the app.
FLOW as above; P = the throwaway plant's id, NAME = its name. The first `openurl` to an app asks "Open in …?":
the flows tap `Open` when Maestro sees it; for the Release app use `axe tap --label Open --udid <UDID>`.
`link-push.sh <UDID> <payload> background|terminated|foreground [P] [APP]` prepares the state, pushes
(a `.template` gets P for `PLANT_ID`) and taps the banner with AXe 1.5 s later. Payloads: `link-plant.apns.template`
(string id), `link-plant-number.apns.template` (number id), `link-bad-1..5-*.apns` (M3-P2: no field, `""`, `"   "`,
`true`, an object). Permission must be granted first (`notif-profile.yaml STEP=prompt-allow` after a fresh install).

| # | Steps | Checks |
|---|---|---|
| 1 | signed out, terminate, `openurl …/plant/P`, `link-signed-out.yaml -e SHOT=link-signed-out-url`; `pbcopy` the key, `link-signin.yaml -e APP=com.greenthumbplantcare.debug -e PLANT=NAME -e SHOT=link-after-signin` | VAL-LINK-013, 014 |
| 2 | on the Dashboard: `openurl …/plant/P`, `link-plant.yaml -e APP=… -e PLANT=NAME -e SHOT=link-url-warm` | VAL-LINK-006 |
| 3 | relaunch to the Dashboard, `openurl …/plant/999999999`, `link-not-found.yaml` ("Go Home" pops one screen, so start on the Dashboard) | VAL-LINK-009 |
| 4 | each M3-P1 URL, then `link-dashboard.yaml -e PLANT=NAME`; once cold with `…://unknown/1`; no new `GreenThumb*.ips` | VAL-LINK-010 |
| 5 | terminate, `openurl …/plant/P`, `link-plant.yaml … SHOT=link-url-cold`; terminate, launch, `link-dashboard.yaml` | VAL-LINK-007, 008 |
| 6 | launch `-GTBaseURL http://127.0.0.1:9`, `openurl …/plant/P`, `link-plant.yaml … SHOT=link-offline` | VAL-LINK-015 |
| 7 | `link-push.sh … link-plant.apns.template background P`, then `terminated`, then `foreground`, each followed by `link-plant.yaml` | VAL-LINK-001, 004, 005 |
| 8 | `link-push.sh … link-plant-number.apns.template background <digits>` (only for an all-digit id) | VAL-LINK-003 |
| 9 | each `link-bad-*.apns` with `background`, then `link-dashboard.yaml` | VAL-LINK-011 |
| 10 | sign out (`auth-signout.yaml`), `link-push.sh … background P`, `link-signed-out.yaml -e SHOT=link-signed-out-push` | VAL-LINK-012 |
| 11 | override `11` (kill-switch flows), `openurl …/plant/P` → `kill-blocked.yaml -e UI_LANG=en`; `link-push.sh … background P` → `kill-blocked.yaml` | VAL-KILL-007 |
| 12 | `plutil -extract CFBundleURLTypes json -o - <Debug|Release app>/Info.plist`; Release signed in: `openurl greenthumb://plant/P`, `link-plant.yaml -e APP=com.greenthumbplantcare …` | VAL-LINK-016, 017 |

Revoked permission and the test notification: `notif-profile.yaml STEP=on`, `notif-revoke-settings.yaml`, AXe tap on
the Settings switch (see the flow header), relaunch the app (it resumes on Profile), `axe tap --label "Send Test
Notification"`: the error dialog says "Please enable notifications in Settings → GreenThumb → Notifications."

## Widget snapshot checks (`widget-snapshot.sh`, `widget-water.yaml`, m4-widget-snapshot-writer)

The app writes `widget-snapshot.json` (schema v1, architecture §7) into the App Group container on every
change of account, language or plants, and on every return to the foreground. `widget-snapshot.sh <UDID>`
prints it (language, generatedAt, one line per day and its rows); `--check` runs the VAL-WIDGET-003 rules and the
8 local dates of VAL-WIDGET-004; `-f <keyfile>` prints only the number of key occurrences (VAL-WIDGET-014).
Plant data: create the account through the API, `PATCH /api/auth/update-season-mode {"season_mode":"off"}`
(exact overdue days), add plants with `POST /api/plants`, then pull the plant list down (start the swipe on the
list, not on the search field) so the app refreshes.

| # | Steps | Checks |
|---|---|---|
| 1 | uninstall, install, launch; welcome visible; `widget-snapshot.sh <UDID> --check` | VAL-WIDGET-001 (8 × signedOut) |
| 2 | Skip the intro, `pbcopy` the key, `auth-signin-plain.yaml` (account without plants) | VAL-WIDGET-002, 007 part 1 (`empty`, "Add your first plant") |
| 3 | API plant watered today, pull to refresh | VAL-WIDGET-007 part 2 (`empty`, "All plants are watered") |
| 4 | API plants: one 30 days ago and one 7 days ago (every 7 days), pull; `--check` | VAL-WIDGET-003, 004 |
| 5 | `language-pick.yaml -e TO=ru`, tap Растения, read; `-e TO=en`, tap Plants, read | VAL-WIDGET-006 |
| 6 | read generatedAt; `axe button home`; 5 s; `simctl launch`; read again | VAL-WIDGET-013 |
| 7 | `widget-water.yaml -e PLANT=<overdue plant>` | VAL-WIDGET-008 |
| 8 | `plant-add.yaml` with a last-watered date 20 days ago (`PREV=yes` when it is in the previous month) | VAL-WIDGET-009 |
| 9 | `plant-delete.yaml -e PLANT=<that plant>`; grep its id in the file | VAL-WIDGET-010 |
| 10 | `-f <keyfile>`; Profile → Sign Out → confirm (no relaunch); read; `-f <keyfile>` again | VAL-WIDGET-011, 014 |
| 11 | sign in again, `auth-delete.yaml`; read | VAL-WIDGET-012 |

## Home Screen widget checks (m4-widget-extension)

The widget extension `GreenThumbWidget` reads only `widget-snapshot.json`. Its code checks run in
`scripts/check-ios.sh` (bundle id, App Group, scheme, no Kotlin framework, `xcodebuild test -scheme
GreenThumbWidgetTests`). On the Home Screen use AXe (Maestro cannot drive SpringBoard); the add-widget recipe and
the tap points are in the mission library `user-testing.md` ("Add widget to Home Screen"). Account: API-created,
6 plants overdue by different days (`POST /api/plants`, every 7 days, last watered 21–26 days ago), signed in with
`auth-signin-plain.yaml` (do not keep `--test-output-dir` for it: Maestro's device log records the pasted key).

| # | Steps | Checks |
|---|---|---|
| 1 | add the medium, then the small widget; screenshot | VAL-WIDGET-022 (title, `6`, most urgent), 024 (5 rows, one line each) |
| 2 | `axe tap -x 150 -y 157` (2nd medium row); `link-plant.yaml -e PLANT=<2nd row> -e APP=com.greenthumbplantcare.debug` | VAL-WIDGET-025 |
| 3 | Back; `link-dashboard.yaml`; Home; tap the same row again; `link-plant.yaml` | a second widget tap opens the plant again |
| 4 | `simctl terminate`; tap a row; `link-plant.yaml`; Back; `link-dashboard.yaml` | cold start opens the plant once |
| 5 | `axe tap -x 110 -y 370` (small) twice, `link-dashboard.yaml` after each | VAL-WIDGET-023 |
| 6 | `widget-water.yaml -e PLANT=<most urgent>`; Home; screenshot | VAL-WIDGET-028 |
| 7 | `simctl ui <UDID> appearance dark` / `light`; screenshot; 30×30 px luminance inside the widget | VAL-WIDGET-029 |
| 8 | `POST /api/plants/water-all`; pull to refresh; Home; screenshot | VAL-WIDGET-026 |
| 9 | `auth-signout.yaml`; Home; screenshot | VAL-WIDGET-027 ("GreenThumb", "Open the app", no rows) |

VAL-LINK-018: grant the permission (`notif-profile.yaml -e UI_LANG=en -e STEP=prompt-allow -e HOUR=09:00`), then
`link-push.sh <UDID> link-plant.apns.template background <id>` twice with `link-plant.yaml` after each, and once
with `terminated`. `simctl push` gives each send a new request identifier (SpringBoard log line `Adding
notification request XXXX-XXXX`), so the same-identifier rule is proven by `NotificationTapsIosTest`.

## Docs and cross-area flows (`docs-first-screen.yaml`, `cross-add-cover-overdue.yaml`, m4-readme-and-mission-end)

`docs-first-screen.yaml` (no `launchApp`) runs right after the `kmp/README.md` build-and-run commands and asserts
Welcome or the Login choice (VAL-DOCS-002). Widget recipes and tap points are in "Home Screen widget checks" above;
the medium widget's first row is at about (150, 137) when it is the only widget.

| # | Steps | Checks |
|---|---|---|
| 1 | erased simulator, `addmedia f-heic.heic`; skip intro, `auth-create.yaml` (pbpaste the key), `auth-continue.yaml`; `photo-add-open.yaml -e ACTION=gallery`, `photo-pick.sh <UDID> pick 1 1`, `cross-add-cover-overdue.yaml -e NAME=<n> -e DAY=… -e SHORT=… -e PREV=…` (last watered 20 days ago); add the medium widget | VAL-CROSS-001 |
| 2 | tap the row, `link-plant.yaml`, tap "Water Plant", Home; `GET /api/plants` | VAL-CROSS-002 |
| 3 | `auth-signout.yaml`, create account B, `plant-add.yaml -e NAME=B-plant …` (20 days ago), Home; grep A's ids in the snapshot | VAL-CROSS-003 |
| 4 | uninstall, install, launch; Home | VAL-CROSS-004 (iOS kept the widget on the Home Screen) |
| 5 | `printf 11 > Documents/debug_min_supported_build`, relaunch, Home, tap the row, `kill-blocked.yaml -e UI_LANG=en`; remove the file | VAL-CROSS-005 |
| 6 | relaunch with `-GTBaseURL http://127.0.0.1:9`, Home, wait 15 s; `days[0].state` | VAL-CROSS-006 |
| 7 | still offline: open the plant, "Water Plant", Home | VAL-CROSS-007 |
