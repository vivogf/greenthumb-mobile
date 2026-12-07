# GreenThumb KMP — Android, iOS (simulator) + JVM desktop

GreenThumb is a plant-care app built with Kotlin Multiplatform + Compose Multiplatform.
It includes watering reminders, offline plant data, a care journal and photo timeline,
species identification, photo-based diagnosis, progress and an Android home-screen widget.
Active development happens here; the Expo app in the repository root is legacy
(see the [root README](../README.md)).

**Current state (0.9.4 / `versionCode 15`):** the 0.9 milestones add
local staging, real postpone/snooze and smart watering suggestions, the quiet-check «Water all»
animation, a direct water button on the Android widget, data export/import, tablet and foldable
layouts, and 15 UI languages. Arabic was planned as a sixteenth language and was removed from the
release scope by the owner. These features shipped as **0.9.0 (`versionCode 11`)**, which Play holds
on the internal and closed testing tracks. **0.9.1 (`versionCode 12`)** adds the dashboard «First steps»
card for new users, «Show first steps» and «Send feedback» in Profile; Play holds it too (2026-12-06).
**0.9.2 (`versionCode 13`)** fixes three user reports: «Water all» reads the plants back from the server,
a fertilize/repot/prune card asks for the date (not before the last one) instead of marking today, and a long
species name keeps its width in the care sheet. **0.9.3 (`versionCode 14`)**: «Water all» sends the phone's due plant ids and date (`{plant_ids, date}`), also on an offline replay, and sends nothing when no plant is due; the read-back runs outside the repository lock; the species links wrap at font 2.0. It needs the server from GreenThumbPWA `2d45947` (deployed 2026-12-07): an older server ignores the body and picks its own due set. **0.9.4 (`versionCode 15`)**: no user-visible change; simpler repository, session and network code, and logcat lines through one helper `core/log/GtLog` (Android `Log` tag `GreenThumb`, stdout on JVM/iOS: replay outcome, network failure cause, 401 relogin, storage failures, «Water all» read-back). Log lines never carry keys, tokens, cookies or plant names (`LogPrivacyTest` scans the sources); Crashlytics gets no new calls. Earlier releases: 0.8.2
(`versionCode 9`), 0.8.1 (`versionCode 8`). The first signed AAB, 0.8.0 (`versionCode 7`), was built on 2026-11-08 from
`97c4400`; Google Play upload is an owner action. Android is the release target; JVM desktop is the
development and test harness.

All commands below are run from the `kmp/` directory unless stated otherwise.

## Contents

- [Current UI/UX](#current-uiux)
- [What 0.9 adds](#what-09-adds)
- [Dark palette preview](#dark-palette-preview)
- [Requirements](#requirements)
- [Modules](#modules)
- [Build and run](#build-and-run)
- [Local staging](#local-staging)
- [Tests and checks](#tests-and-checks)
- [Key mechanics](#key-mechanics)
- [Release](#release)
- [iOS (simulator)](#ios-simulator)
- [Rule: never suggest reinstalling](#rule-never-suggest-reinstalling)

## Current UI/UX

| Area | Current behavior |
|---|---|
| Theme and icons | Light, Dark and Auto («Как в системе»): light uses the Solarpunk **«Лес»** greens, dark uses the neutral **«Графит»** palette (green only on actions, selection and accent text). Retro-cosmos icons. Theme-aware startup and navigation avoid white flashes; reduce motion disables transitions and the camera glow animation. |
| Bottom sheets and switches | Shared `GtModal`, `GtSheetTitle` and `GtSheetRow` keep sheets consistent. One scrim dims the background, without a second Android window dim. Switch rows expose one accessible node; tapping the title toggles the switch. |
| Plant detail | One watering-due line with a progress bar and last-watered date replaces the old days-left pill. Tapping the name opens «Название и место»: name, place chips and a custom place; explicit save, cancel/Back/scrim discard changes. |
| Photo diary | The timeline card **«Фотодневник» / "Photo diary"** shows the plant's photos newest first. Its button **«Добавить снимок» / "Add snapshot"** opens a sheet with the same title and Gallery / Camera / Cancel; the Add Plant cover field still reads «Добавить фото». |
| Plant notes and journal | Two separate places for text. **«О растении» / «About the plant»** holds the plant's persistent notes: «Изменить» edits them and the save sends one `PATCH /api/plants/:id` with `notes`. At rest the journal card is only the field «Добавить заметку…» / "Add a note…": no label and no button. Focus lifts the field to the top of the page; the bar «Сохранить заметку» / "Add note" grows down under the field on the first non-blank character, on the card's full width and always active, and shrinks away as soon as the field is empty again (only an open request keeps it visible and inactive). It moves on the same short fade pair as a screen change and appears in one frame when system animations are off; the field above it keeps its place, and a closed bar leaves no gap behind. A save sends one `POST /api/plants/:id/events` with `type: note`, empties the field and closes the keyboard. Editing the notes never creates a journal entry, and a journal entry never changes the notes. Journal entries need a connection; on failure the message appears next to the field and the text stays. The journal is a table with fixed columns, newest first: a short date («12 окт.» / "Oct 12", plus the year for another year) in one shared width that fits at font scale 1.3 · a 48 dp slot with the photo thumbnail or the type icon (watering, fertilizing, repotting, pruning, note, other) · type and text · a 48 dp slot with delete on a note or a care entry, empty otherwise. In the unreleased 0.9 line the delete dialog «Удалить запись?» / «Удалить заметку?» ("Delete this entry?" / "Delete this note?") names the entry captured at tap time between the title and the explanation: a care entry shows the row's type label and date («Полили · 30 окт.» / "Fertilized · Nov 14", with the year when the row shows it); a note shows its text on one line (all Unicode whitespace runs become one space, trimmed), up to 60 chars whole, longer keeps the first 60 chars plus «…», never splitting an emoji. One formatter (`JournalEntryName.kt`, `journalEntryName(...)`) feeds the row and the dialog through the optional `subject` of `GtAlertDialog`. Delete/cancel, the repository, the offline queue and the server calls are unchanged; no new strings. Owner decision: journal deletes keep the confirmation dialog, no undo snackbar. Covered by `maestro/journal.yaml` (delete-note preview, delete-care and cancel-note stages) and `maestro/journal-delete-dialog.yaml` (temporary-account stages). |
| Care settings | Cards use −/+ steppers within server bounds: watering **1–365 days**, fertilizing **1–3650 days**, repotting/pruning **1–120 months**. Optional care types have switches; watering stays enabled. |
| Diagnosis | The plant card row **«Проверить на болезни» / "Check for diseases"** with «Сфотографируйте лист — ИИ подскажет причину и что делать» / "Photograph a leaf — AI suggests the cause and what to do" (and «Проверить на болезни» in its cover photo sheet) opens the smart camera in «Болезнь» with a chip of that plant; the check uses its care history, and ✕ on the chip makes it a plant-less check. The result shows up to three causes with likelihood words and dots, advice and a disclaimer, not percentages. «Сохранить в журнал растения» optionally saves the photo and short result to an owned plant's journal; its caption still starts with «Что с растением?:» / "Plant check:", like older saved results. Failures keep a retry action. |
| Smart camera | The dashboard's icon-only button opens the app's own **CameraX** viewfinder at once. The **«Растение · Болезнь»** mode switch sits above the shutter and gallery row (tap or swipe; the last mode is remembered). A taken or picked photo stays on the phone until the one explicit send, «Узнать вид» or «Проверить растение»; «Переснять» discards it. After a connection or service failure, «Вернуться к фото» brings back the same photo, note and plant chip without sending; only the next explicit send asks again. Limits and «not recognised» keep their own messages and offer a new photo instead. Plant detail («Проверить на болезни») and its photo sheet («Проверить на болезни») open the same camera in «Болезнь» with a plant chip. If the camera is denied or cannot start, the gallery (system photo picker) and the system camera remain. Plant mode uses Pl@ntNet; a result can become an Add Plant draft or be viewed without saving. Disease mode uses OpenAI without requiring a plant; «Это моё растение?» selects an owned plant for an optional journal save **without another diagnosis call**. No usage counter is shown; limits have clear messages. |
| Add Plant | Choosing a cover photo only sets the cover. Optional **«Узнать вид по фото»** sends that photo to Pl@ntNet; the offline species catalog remains available. A species can fill care defaults but never overwrites a typed name. The watering stepper starts at **7 days**. Under it, «Последний полив» shows the date that will be saved (initially «Сегодня, …»); tapping it or «Изменить» opens «Ещё параметры» and the existing date picker, where «Готово» changes the date and «Отмена» keeps it. |
| Dashboard | Grid cells show the day count above the name at the start edge, so long names and the water button never cover it. If the first load fails (or the app is offline with no plant cache), the dashboard shows «Не удалось загрузить растения…» with **«Повторить»**, not an empty garden; Retry shows a spinner, runs one refresh at a time and can be repeated. A later refresh failure keeps the loaded plants under the «showing saved data» strip. In «Полить», a note explains that «Полить все» and «Отложить все» act on every plant that needs water, including plants hidden by search. Since 0.9, «Отложить все» uses `snoozed_until` (snooze to tomorrow); it no longer rewrites the last-watered date. |
| Smart watering | A due plant offers **«Отложить» / "Postpone"** without changing its last-watered date. Postpones are journal entries and feed one shared due rule. When the recent watering cycles justify it, plant detail shows a suggestion card to water less often or more often; «Изменить» saves the proposed interval and «Не сейчас» dismisses that evidence. |
| Data export/import | Profile → «Данные» exports one unencrypted `.zip` with plants, journal and photos (never the recovery key) and imports such a file with a preview and duplicate-safe retry. Android only for now. |
| Tablet layout | Phones stay portrait. Tablets and unfolded foldables rotate freely when the display narrow side is ≥600 dp; Medium/Expanded windows show the dashboard as list + detail panes. Forms, cards and photo headers have width/height caps. |
| Widget | The home-screen widget lists up to five due/overdue plants. A row opens the plant; its «Полил» / "Watered" button waters that plant in place through the repository and offline queue. |
| Languages | Fifteen shipped languages: en, ru, es, pt-BR, de, fr, it, tr, pl, uk, id, ja, ko, zh-Hans and hi. The picker uses native names; Android 13+ can choose the app language in system settings. Arabic is not shipped in 0.9. |
| Privacy and first sign-in | Outgoing photos lose EXIF/GPS metadata. The short login notice links to the privacy page. The intro appears only before the first sign-in; signing out returns to the login choice, not the intro. Contact: **greenthumbapp@proton.me**. |

The updated [privacy policy](../docs/privacy.html), [account-deletion page](../docs/account-deletion.html)
and [Data Safety notes](docs/data-safety.md) cover smart camera and saved diagnosis results.

## What 0.9 adds

### Smart watering

- **Real postpone.** Plant detail shows **«Отложить» / "Postpone"** only while watering is due.
  The sheet asks whether the soil is still moist: «Да, отложить на 2 дня» sends `days=2` and
  `soil_moist=true`; «Нет, напомнить завтра» sends `days=1` and `soil_moist=false`. Both choices call
  `POST /api/plants/:id/postpone` and never rewrite `last_watered_date`.
- **Mass postpone.** Dashboard **«Отложить все» / "Postpone all"** sends
  `POST /api/plants/postpone-all` with `{"mode":"snooze"}`. The server snoozes every due plant to tomorrow
  and writes one `postpone` journal entry per plant; `last_watered_date` does not change. A call without
  that body keeps the legacy fake-watering behavior for old clients. Mass postpone is not optimistic and
  is not queued: offline it shows the network-required message and sends nothing; after a server answer
  the list refreshes.
- **One due rule.** The next watering date is the later of the seasonal due date and `snoozed_until`.
  Dashboard, plant detail, the widget, water-all, push reminders and progress streaks all use that rule.
  A single-plant postpone is a journal entry (`postpone`, with `postpone_days` and `soil_moist`), works through the
  offline mutation queue and keeps the tap date when it is replayed later.
- **Frequency suggestions.** The app compares the two latest watering cycles. Two cycles with moist
  postpones can produce «поливать реже» / "water less often"; two cycles watered at least two days early
  and without postpones can produce «поливать чаще» / "water more often". The card suggests a new base
  interval inside the server bounds (1–365 days). **«Изменить» / "Change"** saves it; **«Не сейчас» /
  "Not now"** only records the decision, so the same evidence does not ask again.

### Water-all animation

The owner chose variant C, «Тихие галочки». A ring and a check mark draw on each due row with a 60 ms
stagger and a 400 ms draw per row. Rows do not move. The data, chip counts and status pills change only
at the end (`60·(N−1)+400 ms`), then the pills switch together with a 200 ms dip. On the «Нужен полив»
filter the watered rows stay in place as healthy until the user leaves the filter or pulls to refresh.
Offline, the fixed-height slot immediately says that the watering is saved on the phone, clocks replace
the checks and no success state appears; exactly one request is replayed after reconnect. Reduce motion
uses one short non-staggered transition. A second tap during the sequence is ignored.

### Android widget button

The widget still reads only the local Room snapshot: up to five plants that are due today or overdue,
most overdue first, plus a `+N more` count. A row opens the plant. The row button **«Полил» / "Watered"**
marks that plant as watered through the app repository and the offline mutation queue, then redraws the
widget. It does not open the app and does not bypass the shared due rule.

### Export and import

Profile → **«Данные» / "Data"** has **«Экспорт данных» / "Export data"** and **«Импорт данных» /
"Import data"** on Android. Export creates one `.zip`: `manifest.json` (`format="greenthumb-export"`,
`version=1`) plus `photos/`. The file is **not encrypted** and the app says so before export; it contains
plants, journal entries and photos, but never the recovery key, session cookie or another credential.
The export can be shared through the Android share sheet or saved to a file. Import validates the zip,
shows counts of plants, entries and photos, asks for confirmation and reports added / already present /
failed. Import keys make a repeated import idempotent: importing the same file back into the same account
adds nothing; importing it into another account restores the content there once, and later repeats in that
account are skipped. Export/import are hidden on iOS and desktop.

### Tablets and foldables

Phones stay portrait-only. A tablet or an unfolded foldable whose **display** narrow side is at least
600 dp rotates freely; this rule uses the display size, not the current window, so folding or splitting the
window does not imitate a larger device. Layouts use the **window** width: Compact below 600 dp, Medium 600–839 dp,
Expanded from 840 dp. In Medium and Expanded the dashboard is two panes: plant list on the left, selected
plant detail on the right. Selection survives rotation and process death; Back first clears the selection,
and push/widget deep links open in the detail pane. Forms and settings are centred up to 600 dp, wide cards
up to 420 dp, and the detail photo header is capped so it does not fill a landscape tablet. Cameras stay
full-screen routes, keep their state across rotation and follow the display rotation.

### Fifteen languages

The shipped languages are: English, Русский, Español, Português (Brasil), Deutsch, Français, Italiano,
Türkçe, Polski, Українська, Bahasa Indonesia, 日本語, 한국어, 简体中文 and हिन्दी. The picker shows native
names. Android 13+ also exposes these languages in the system per-app language setting through
`locales_config.xml`; an explicit system choice wins over the saved in-app choice. Push reminders,
diagnosis and species identification send the effective UI language. Arabic was planned as the sixteenth
language and was removed from the 0.9 scope by the owner: it is not in the picker or `locales_config.xml`,
and the build has no Arabic resources.

**Adding or checking a translation.** UI strings live in
`shared/src/commonMain/composeResources/values-<folder>/strings.xml` (English is the default `values/`),
Android widget strings in `androidApp/src/main/res/values-<folder>/strings.xml`, and species names, aliases
and care tips in `shared/src/commonMain/composeResources/files/species_catalog.json`. Resource folders are
not always the wire code: `pt-BR` uses `values-pt`, `zh-Hans` uses `values-zh`, and `id` uses byte-identical
`values-in` and `values-id`. A new shipped language also needs its `AppLanguage` entry, plural forms,
`locales_config.xml` entry and glossary row. Use the core terms in [`i18n/glossary.md`](i18n/glossary.md);
keep every `%1$s`/`%1$d`-style placeholder unchanged and use the CLDR plural forms of the target language,
not the English shape. Check the work with:

```bash
python3 scripts/i18n_check.py
bash scripts/check.sh               # full gate; its i18n step runs the same checker
```

`python3 scripts/i18n_check.py` compares key sets, empty strings, placeholders, plural forms, widget
folders, the `values-in`/`values-id` pair, `locales_config.xml` and started catalog translations.
Long-text and tall-script clipping still needs screenshots on a device or emulator.

**RTL.** The RTL plumbing is present but dormant: `android:supportsRtl="true"` is in the manifest and
`layoutDirectionOf` maps `ar` to `LayoutDirection.Rtl`. Because Arabic was removed, no shipped 0.9 language
uses RTL. If Arabic returns, re-adding the language is not only a translation task: the Arabic resource
folders, picker/locale entries, plural forms (`zero/one/two/few/many/other`), screenshots of directional
icons and Canvas-based marks, and Latin-digit formatting all need explicit checks.

## Dark palette preview

[`design/dark-theme-palettes.html`](design/dark-theme-palettes.html) compares four dark-theme
palettes on the current dashboard and plant detail: «Прежняя» (the pre-«Лес» colors from
`dd84fff`), «Текущий Лес» (the dark colors at `2a8da8f`) and two proposals, «Графит» and
«Серо-шалфейная». Open the file directly in a browser; it works offline. Only colors differ
between the variants.

The owner chose **«Графит»**, and M14 moved it into the app as the dark theme
(`ui/theme/GreenThumbColors.kt`, `GreenThumbExtendedColors.kt` and `gt_page` in
`androidApp/src/main/res/values/colors.xml`). The HTML file was not changed: it stays a historical
comparison, so its «Текущий Лес» column shows the dark colors from before M14, not the current app.
Details and sources are in [`design/README.md`](design/README.md); the test, run from the
repository root, is `node --test kmp/design/dark-theme-palettes.test.mjs`.

## Requirements

| Tool | Requirement |
|---|---|
| **JDK 21** | `JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home` is required for every Gradle and Maestro call (`scripts/check.sh` and `render-smoke.sh` set it themselves) |
| **Android SDK** | `compileSdk 37`, `targetSdk 36`, `minSdk 24`. `ANDROID_HOME` points to the SDK (on macOS — `~/Library/Android/sdk` by default); use full paths for `adb` and `emulator` |
| **Emulator** | AVD `elt_test` (system image API 34, `google_apis`) for phone checks; AVD `gt_tablet_api36` (Android 16, sw800dp) for tablet checks. Run at most one emulator on the machine |
| **Maestro 2.12.1** (optional) | `/opt/homebrew/bin/maestro`; without it the gate simply skips the flow syntax check step |
| **Python 3** | for `scripts/i18n_check.py` in the gate |

Pinned versions live in `gradle/libs.versions.toml`: Kotlin **2.4.20**, Compose Multiplatform
**1.12.0**, AGP **9.3.1**, Ktor **3.5.2**, Room **2.8.5**, Coil **3.6.3**, Glance **1.2.0**.
Do not run `./gradlew --stop`; other work may share the Gradle daemon.

## Modules

| Module | What's inside |
|---|---|
| **`shared/`** | shared code (`commonMain` + `androidMain`/`jvmMain`, tests in `jvmTest`):<br>• `core.network` — `ApiClient` (Ktor, cookies in memory, 10 s default deadline; 30 s for creating a plant with a cover), `ApiError` and the shared Coil image loader; the only path to the network (grep rule K1)<br>• `core.storage` — SecureStore (AES-GCM + AndroidKeyStore; a file on JVM), `AppSettings` (DataStore: language, theme, grid, `cached_user`), Room `GreenThumbDb` (per-user database `plants_${userId}.db`)<br>• `core.platform` — expect/actual: Connectivity, RemoteKillSwitch, Haptics, pickImage/resizeJpeg and more (stubs on desktop where the platform has no equivalent)<br>• `data/` — `PlantRepository`, offline mutation journal, `WateringStatus`, `RefreshCoordinator`<br>• `ui.theme` / `ui.components` / `ui.screens.*` — auth, dashboard, add/edit plant, diagnosis, smart camera, journal/photos, progress and Profile; `ui.nav` owns navigation; strings for the 15 shipped languages and the offline species catalog live in `composeResources` |
| **`androidApp/`** | Android shell: `MainActivity`, `GreenThumbApplication`, `GtFirebaseMessagingService`, Glance widget + WorkManager refresh, `google-services.json`, backup rules (`full_backup_content.xml`, `data_extraction_rules.xml` — recovery-key files are excluded). `applicationId com.greenthumbplantcare`, `versionCode 15` / `versionName 0.9.4`; debug is `com.greenthumbplantcare.debug` ("GreenThumb Debug", `0.9.3-debug`, signed with `~/.android/debug.keystore`) and installs beside release |
| **`desktopApp/`** | JVM harness: `main.kt` (GUI launch, hot reload `hotRun`/`hotMcpServer`), `RealApiProbe.kt` (manual probe of the live API) |
| **`scripts/`** | `check.sh` (the gate), `grep-rules-selftest.sh`, `i18n_check.py`, `mcp-driver.mjs` |
| **`maestro/`** | Staging smoke and feature flows (smart watering, widget, export/import, languages, tablet), M10/M11 staged flows and key-safe `render-*.sh` wrappers. Debug flows target `com.greenthumbplantcare.debug`; `GT_KEY_FILE` and `GT_DEVICE` select the key file and device. `render-smoke.sh` requires `GT_KEY_FILE` (no default) and redacts keys/UUIDs from output. `release-smoke.yaml` targets release; `vault-wording.yaml` checks neutral password-manager strings. With `render-smoke.sh`, `GT_FLOW` selects the flow and `GT_STEP` passes `STEP=<stage>`. The staging procedure is `maestro/STAGING.md` |

## Build and run

| Task | Command |
|---|---|
| Android debug APK | `./gradlew :androidApp:assembleDebug` |
| Install on the emulator | `"$ANDROID_HOME/platform-tools/adb" -s emulator-5554 install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk` |
| Desktop GUI | `./gradlew :desktopApp:run` |
| Desktop hot reload (for UI development) | `./gradlew :desktopApp:hotRun --auto` |

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"

# Android debug APK
./gradlew :androidApp:assembleDebug
# → androidApp/build/outputs/apk/debug/androidApp-debug.apk

# Install on the emulator (every adb call must use -s emulator-5554:
# a physical phone, if connected, is never addressed)
"$ANDROID_HOME/platform-tools/adb" -s emulator-5554 install -r \
  androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

Use `install -r` to update without clearing local data. Never uninstall or overwrite
the release package on a phone. On a phone that may hold the Play app, install only an APK whose
package is `com.greenthumbplantcare.debug`; check it first:

```bash
AAPT2="$ANDROID_HOME/build-tools/$(ls "$ANDROID_HOME/build-tools" | sort -V | tail -1)/aapt2"
"$AAPT2" dump packagename androidApp/build/outputs/apk/debug/androidApp-debug.apk
# must print com.greenthumbplantcare.debug, then:
"$ANDROID_HOME/platform-tools/adb" -s <serial> install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

Test flows that clear debug app state require a
throwaway account on `elt_test`; save its recovery key outside the app first.

Desktop app:

```bash
./gradlew :desktopApp:run            # regular GUI launch
./gradlew :desktopApp:hotRun --auto  # harness with hot reload (for UI development)
```

## Local staging

Staging keeps app traffic away from production. The full account and Maestro procedure is
[`maestro/STAGING.md`](maestro/STAGING.md); never print a recovery key while following it.

1. Start the local services (Postgres in `gt-staging-pg`, MinIO in `gt-staging-minio`, the PWA dev
   server on `127.0.0.1:5100`):

```bash
docker start gt-staging-pg gt-staging-minio
# Keep the server running in its own terminal:
cd /Users/ray/Proj/GreenThumbPWA && node \
  --env-file=/Users/ray/.greenthumb-staging/agent.env \
  --env-file-if-exists=/Users/ray/.greenthumb-staging/owner.env \
  --import tsx server/index-dev.ts > /tmp/gt-staging-server.log 2>&1
# In another terminal:
curl -sf http://127.0.0.1:5100/api/health
```

2. Build the debug APK with the staging override and install it only on an emulator:

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
./gradlew --console=plain :androidApp:assembleDebug -PgtBaseUrl=http://10.0.2.2:5100
"$ANDROID_HOME/platform-tools/adb" -s emulator-5554 install -r \
  androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

`-PgtBaseUrl=<url>` writes the debug-only resource `gt_base_url_override`
(`androidApp/build.gradle.kts`). `BaseUrlRule.kt` uses it only in a debuggable build when the value is
non-blank and starts with `http://` or `https://`; without the property, and in every release build,
the app talks to production. Cleartext HTTP is allowed only in debug builds and only to `10.0.2.2`
(`androidApp/src/debug/res/xml/network_security_config.xml`).

3. Run a key-using Maestro flow through `render-smoke.sh`; the script has no default key file:

```bash
GT_FLOW=smoke.yaml \
GT_KEY_FILE=/Users/ray/.greenthumb-staging/test-accounts/<name>.key \
GT_DEVICE=emulator-5554 \
bash maestro/render-smoke.sh run
```

In the mission environment every Gradle, adb and Maestro command additionally runs under
`lockf -k -t 1800 /tmp/gt-gradle.lock`; the shared `services.yaml` wraps the build as
`commands.assemble_debug_staging`, emulator installs as `commands.install_debug_emulator` /
`commands.install_debug_tablet`, and Maestro as `commands.maestro_staging`.

**Samsung guard.** A staging APK must never reach the owner's Samsung: the phone can hold a production
recovery key, and a staging 401 would delete it locally. `commands.install_debug_samsung` installs only
`com.greenthumbplantcare.debug`, refuses any APK whose `gt_base_url_override` is not empty (including a
resource reference), refuses any APK whose strings contain `10.0.2.2`, and refuses the install when
`aapt2` cannot read the resources. Use a prod debug build (`commands.assemble_debug_prod`) for that
device.

## Tests and checks

| Task | Command |
|---|---|
| Full gate for the kmp code | `bash scripts/check.sh` (from the repository root: `bash kmp/scripts/check.sh`) |
| Grep rules only (fast iteration) | `bash scripts/check.sh --grep-only` |
| Shared JVM tests, including Compose UI tests | `./gradlew :shared:jvmTest --rerun` (without `--rerun`, Gradle may report UP-TO-DATE and run nothing) |
| Android unit tests (widget, window theme resources) | `./gradlew :androidApp:testDebugUnitTest` |
| Maestro M10/M11 flows | `maestro/m10_*.yaml`, `maestro/m11*.yaml`, one stage at a time; setup and examples below |
| Staging smoke | `GT_FLOW=smoke.yaml GT_KEY_FILE=<staging-key-file> GT_DEVICE=emulator-5554 bash maestro/render-smoke.sh run` — see [`maestro/STAGING.md`](maestro/STAGING.md) |
| Account deletion flow | `bash maestro/render-delete-account.sh run <key-file>` — **deletes the account of that key**; use only a separate test account |

```bash
bash scripts/check.sh             # full gate for the kmp code
bash scripts/check.sh --grep-only # grep rules only (fast iteration)
./gradlew :shared:jvmTest --rerun # fresh shared JVM test run
```

`scripts/check.sh` (the replacement for `npm run check` in `kmp/`) covers four
steps:

1. compilation of `:shared:compileAndroidMain`, `:shared:compileKotlinJvm`,
   `:desktopApp:compileKotlin`, plus `:shared:jvmTest` and
   `:androidApp:testDebugUnitTest` (widget and window-theme resource tests);
2. grep rules K1–K6: network only through `core.network`, no unsplash URLs,
   `YYYY-MM-DD` dates in request bodies, the database only through
   `PlantRepository`, UI literals (`.dp`, `Color(`, `.sp`) only outside
   `ui/screens/**`, no side system-gesture insets as layout padding
   (only `.only(WindowInsetsSides.Vertical)`);
3. Maestro flow syntax for the maintained Android flows (`maestro/smoke.yaml`,
   `water-single-scroll.yaml`, `journal.yaml` and the tablet flows; without maestro installed the
   step is skipped, and `GT_SKIP_MAESTRO=1` skips it explicitly);
4. i18n parity across the 15 shipped languages: key sets, non-empty texts, placeholders, CLDR plural
   forms, widget resource folders, byte-identical `values-in`/`values-id`, the locale list in
   `locales_config.xml` and started catalog translations.

The gate has no retry: any failed Gradle task fails it (the exit code comes from `PIPESTATUS[0]`, not `tee`).
The old flaky `PlantDetailScreenTest` was fixed in the unreleased 0.9 line: compose `runSkikoComposeUiTest` v1 runs
composition on `UnconfinedTestDispatcher`, so a continuation after `withContext(Dispatchers.IO)` called
`focusManager.clearFocus()` on a worker thread while the AWT thread rendered → `Detected multithreaded access
to SnapshotStateObserver`. The test now uses `androidx.compose.ui.test.v2.runSkikoComposeUiTest` (the same
ui-test 1.12.0 artifact, no version bumps, no test changed). Before the fix, 6 of 20 class runs failed; after it,
20/20 class runs and 5/5 full gates were green.

**Known issue (not fixed in 0.8.3):** about 1 in 35 full gates dies in `:shared:jvmTest` with a native SIGSEGV
in `libsqliteJni` (exit 134) and writes `kmp/shared/hs_err_pid*.log` (ignored by `kmp/.gitignore`). The assessed
cause: the test teardown closes the Room database while a statement is still running in native code
(`PlantRepository.close()` does not wait for in-flight work; Room 2.8.5 close does not wait either). The same
risk likely exists on Android at sign-out/account switch during a journal/timeline/progress refresh or a widget
query (inferred from code, no field report). A follow-up fix is planned. When it happens: check the hs_err
"Problematic frame" is in `androidx_sqliteJni`, then re-run the gate once; do not add a retry.

### Maestro on the emulator

Use only `elt_test` as `emulator-5554`, with the debug APK **already installed**.
Confirm the AVD before running a flow:

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
"$ANDROID_HOME/platform-tools/adb" -s emulator-5554 emu avd name

# /tmp/gt-test.key must already contain a throwaway account's key (mode 600).
# Only the file path is passed; never put the key in env, argv or logs.
GT_DEVICE=emulator-5554 GT_FLOW=m10_smartcam.yaml GT_STEP=login \
  GT_KEY_FILE=/tmp/gt-test.key bash maestro/render-smoke.sh run

# Keyless stage: open both smart-camera modes, without an upstream call.
/opt/homebrew/bin/maestro --device emulator-5554 test \
  --test-output-dir /tmp/gt-maestro/m10-open \
  -e STEP=open maestro/m10_smartcam.yaml
```

Read each flow's header for required plants, gallery fixtures, language and `STEP` values.
Do not run the whole directory blindly: some stages call live Pl@ntNet/OpenAI or delete accounts.

| Coverage | Flows in `maestro/` |
|---|---|
| Startup, themes, icons and sheets | `m10_flash_login.yaml`, `m10_flash.yaml`, `m10_icons.yaml`, `m10_sheets.yaml`, `m10_login_back.yaml` |
| Plant detail and care | `m10_water_line.yaml`, `m10_name_place.yaml`, `m10_care_cards.yaml`, `m11_plant_camera.yaml` |
| Smart watering | `snooze.yaml`, `watering-suggestion.yaml`, `water-all.yaml` |
| Widget | `widget.yaml`, `widget-locale.yaml` |
| Export/import | `data-export.yaml`, `data-export-interrupt.yaml`, `data-import.yaml` |
| Tablet layouts | `tablet/two-pane.yaml`, `tablet/wide-layout.yaml`, `tablet/orientation.yaml`, `tablet/data-transfer-rotation.yaml`, `tablet/camera-rotation.yaml` |
| Languages and species search | `language-default.yaml`, `language-system.yaml`, `language-wave1.yaml`, `language-wave2.yaml`, `species-search-wave1.yaml`, `species-search-wave2a.yaml`, `species-search-wave2b.yaml`, `species-search-wave2c.yaml` |
| Camera zoom (`emulator_zoom` boot of `elt_test`) | `m11c_camera_zoom.yaml` |
| Smart camera and Add Plant | `m10_smartcam.yaml`, `m10_new_plant.yaml` |
| Metadata and sign-out routing | `m10_exif.yaml`, `m10_signout_route.yaml` |

**Staging smoke scope:** `smoke.yaml` is the maintained end-to-end smoke against local staging.
It signs in with a throwaway key, adds a plant with a past last-watering date, waters it, refreshes,
restarts offline, deletes the plant and restores the season mode. It needs a fresh staging account with
no plants. The tablet flows live in `maestro/tablet/`; read their headers before running them because
they change rotation, density or window size and must restore the emulator afterwards.

For flows that enter a recovery key, use `render-smoke.sh` (or the dedicated deletion
wrapper), never raw Maestro. The wrapper reads the key file, filters key echoes from
output and deletes temporary copies. Never capture screenshots or hierarchy dumps
while the key is visible. Restore emulator network, locale, theme, font and animation
settings after a run.

## Key mechanics

<details>
<summary><b>Storage and session</b></summary>

SecureStore (AES-GCM + AndroidKeyStore; a file on JVM) + `AppSettings` on
DataStore. Offline session: if the network is unavailable at startup and
`cached_user` exists — the app works from Room with a "no network" banner.
The intro is marked seen on a successful sign-in, including saved-key sign-in;
sign-out does not bring it back.

</details>

<details>
<summary><b>Import from the Expo handoff</b></summary>

The Expo handoff release (versionCode 5) writes `gt-handoff.json` (recovery key +
settings) into `filesDir`; KMP reads and deletes it on first launch. An update install
without a handoff or stored key shows "Key not found"; a fresh install starts with
the intro/login flow. Files with the key are excluded from Android backup and device transfer.

</details>

<details>
<summary><b>Offline mutation queue</b></summary>

Per-user Room database + a `pending_mutations` journal: on Network/Timeout the
change stays queued and is delivered when the network appears (the UI honestly
says "will be applied once you're back online"); on a definite server rejection
(4xx/5xx) — a rollback from the snapshot.

</details>

<details>
<summary><b>Species, journal and photo privacy</b></summary>

The bundled species catalog works offline. Care tips are translated for all 15 shipped languages;
common names and aliases fall back to English/Latin when a confident local name is unknown. Pl@ntNet
identification and OpenAI diagnosis require an explicit action and a network connection. Selecting an
Add Plant cover never starts identification automatically.

Journal events and timeline photos are cached per user; adding notes/photos and saving
a diagnosis require a connection (no offline queue for these actions). A saved diagnosis
is a timeline photo plus a short journal caption. Photos use the shared JPEG preparation
path; `photoDataUri` also strips APP1 EXIF/XMP segments before upload. `ExifGuardTest`
and route tests cover identify, diagnose, cover and timeline uploads.

</details>

<details>
<summary><b>Seasonal watering, progress and widget</b></summary>

Seasonal watering uses the selected season mode and device timezone; dashboard, plant
detail and widget share the same due rule, now including `snoozed_until`. Streaks and achievements have
cached offline display. The Android Glance widget reads Room without network access and shows up to five
due/overdue plants. A row is a plant deep link; its «Полил» / "Watered" button waters through the app
repository and offline queue. Repository changes and a periodic WorkManager job refresh the widget.

</details>

<details>
<summary><b>Recovery-key backup and restore</b></summary>

Android Credentials supports saving/restoring the recovery key through a password
manager; manual key entry stays available. Profile also offers a QR export, protected
by `FLAG_SECURE` while visible. Keep a recovery-key backup before signing out or changing
devices.

</details>

<details>
<summary><b>FCM push + deep link</b></summary>

Channel `default` ("Plant Care Reminders", HIGH); foreground notifications are
shown by the app itself; a deep link with `data.plant_id` opens `plant/{id}`.

</details>

<details>
<summary><b>Kill-switch</b></summary>

Firebase Remote Config `min_supported_build` is compared with the installed
versionCode: when blocked — an "Update the app" screen with a Google Play
button. Fail-open: any failure or missing parameter → 0 (does not block);
debug builds can override it with the value from the
`files/debug_min_supported_build` file.

</details>

<details>
<summary><b>In-app account deletion</b></summary>

Confirmation screen → `DELETE /api/auth/account` → full local cleanup
(a Google Play requirement).

</details>

<details>
<summary><b>Crashlytics</b></summary>

Wired into `:androidApp` (R8 mapping upload enabled for release; native-symbol upload
disabled because the app has no own native code);
debug builds do not send reports (`isCrashlyticsCollectionEnabled = false`) —
probes never reach the baseline.

</details>

## Release

**Current state:** the build version is **0.9.4 / 15**; 0.9.3 / 14 (2026-12-07) and 0.9.2 / 13 (2026-12-06) have signed AABs for Play, Play holds 0.9.1 / 12 and 0.9.0 / 11 on the testing tracks, earlier releases are 0.8.2 / 9, 0.8.1 / 8 and the first KMP AAB 0.8.0 / 7 (2026-11-08).
0.9.1 and 0.9.2 need no server change; 0.9.3 needs GreenThumbPWA `2d45947` (`{plant_ids, date}` on water-all, deployed 2026-12-07); 0.9.4 needs no server change. The 0.9 server side (deployed for 0.9.0) is additive:
`POST /api/plants/:id/postpone`, `{"mode":"snooze"}` on `POST /api/plants/postpone-all` and
`snoozed_until`, import idempotency (`POST /api/import`, `POST /api/import/photos`), and acceptance of the
15 language codes in push, diagnosis and species identification. The 0.8.x prerequisites remain the care-entry delete/journal correction deploy and the newer
diagnosis answers described in the PWA release notes. The version bump, Google Play upload and rollout are owner
actions; agents do not push or deploy them from this repository.

### Release build

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
./gradlew :androidApp:bundleRelease
# → androidApp/build/outputs/bundle/release/androidApp-release.aab

# Optional minified APK for emulator testing
./gradlew :androidApp:assembleRelease
# → androidApp/build/outputs/apk/release/androidApp-release.apk (when signing is configured)
```

Release builds use R8 minification and resource shrinking
(`isMinifyEnabled`, `isShrinkResources`); custom keep rules live in `androidApp/proguard-rules.pro`,
each with its reason. Today there is one rule: it keeps the `androidx.work.InputMerger` constructor
(without it, R8 full mode breaks the widget worker and the widget stays on a loading spinner). The R8 mapping is at `androidApp/build/outputs/mapping/release/mapping.txt`, and
`uploadCrashlyticsMappingFileRelease` sends it to Crashlytics.

Signing configuration lives at `~/.config/greenthumb/release-signing.properties`,
outside the repository. Never print its contents or passwords. Keep it at mode 600; the upload keystore is
`~/.config/greenthumb/upload-keystore.jks`. `-PgtReleaseSigning=<path>` overrides the path. When the file is absent, the build
prints `GreenThumb: release signing file … not found` and the release APK/AAB is unsigned (no fallback
key). A file with a missing key fails the build and names the key.

For a minified release smoke, use the signed APK from `:androidApp:assembleRelease`
on `elt_test` only, with a throwaway account (never overwrite a phone's release app).
Run `maestro/release-smoke.yaml` stage by stage
(`STEP=create|plant|widget|progress|offline|delete|saved-key`, see its header).
This is an older flow: check its selectors against M10 before using it as release evidence.
`maestro/vault-wording.yaml` checks the neutral "save key to password manager" strings in ru and en.

Certificate fingerprints (public values):

| Certificate | SHA-256 |
|---|---|
| Upload key | `47:D0:AA:F4:6F:D5:4F:27:3B:6F:F9:8D:47:E4:0A:1B:BE:9A:9E:FE:C6:E6:C2:2D:D2:EC:BC:3C:24:ED:88:DB` |
| Play App Signing | `C1:48:76:7E:22:54:51:7A:05:B5:F9:F6:ED:D6:F8:0F:59:35:23:B4:AA:8B:A5:A9:53:8C:36:F1:EA:5C:6C:49` |

`https://greenthumb.xmpp.site/.well-known/assetlinks.json` lists both packages. The server reads
the fingerprints from the env vars `ASSETLINKS_FINGERPRINTS_RELEASE` and
`ASSETLINKS_FINGERPRINTS_DEBUG` on the VPS; after a change, run
`pm2 reload ecosystem.config.cjs --update-env`.

### Release checklist (0.8.0 / 7)

The **owner** performs these steps by hand, in this order:

1. `git push` — GitHub Pages publishes `docs/privacy.html` and `docs/account-deletion.html`
   only after a push.
2. Back up `~/.config/greenthumb/upload-keystore.jks` and `release-signing.properties` offline.
3. Firebase Console: enable Crashlytics; publish the Remote Config parameter
   `min_supported_build` = 0.
4. Play Console: upload the signed AAB to internal testing. If a rebuild is needed,
   use the release command above; the output is
   `androidApp/build/outputs/bundle/release/androidApp-release.aab`.
5. Play Console: fill in the Data Safety form from [`kmp/docs/data-safety.md`](docs/data-safety.md).
6. Play Console → App integrity: check that the app signing SHA-256 equals `C1:48:…:6C:49`
   (table above). If it differs, update `ASSETLINKS_FINGERPRINTS_RELEASE` on the server.
7. Closed testing (at least 12 testers opted in for 14 days in a row), then
   Production. The first Production release goes to all users at once (Play has
   no staged rollout for it); the rollout ladder from
   [`kmp/docs/release-gate-rollout.md`](docs/release-gate-rollout.md) starts
   with the second Production release.

### Rollout
The full rollout contract lives in `kmp/docs/`:

- [`kmp/docs/release-gate-rollout.md`](docs/release-gate-rollout.md) — the ≥95%
  of active installs on versionCode ≥ 5 gate and the staged rollout ladder
  5→10→20→50→100%;
- [`kmp/docs/crash-baseline.md`](docs/crash-baseline.md) — crash baseline and
  rollout halt thresholds;
- [`kmp/docs/incident-runbook.md`](docs/incident-runbook.md) — what to do in an
  incident after rollout.

Steps before the rollout that the **owner** performs (Play/Firebase Console,
git push — not automated by agents):

1. Firebase Console: enable Crashlytics; create and **publish** the Remote
   Config parameter `min_supported_build` = 0 (the switch is off) **before**
   the rollout; fill in the crash baseline (`crash-baseline.md`) — without it,
   do not leave the internal track.
2. `git push` — the public `docs/` pages (privacy etc.) on GitHub Pages update
   only after a push.
3. Play Console: Data Safety — add crash logs/diagnostics; upload the KMP AAB to
   the internal track; closed testing of at least 12 testers for 14 days in a
   row (Personal account); staged rollout along the ladder from
   `release-gate-rollout.md`, from the second Production release on (the
   first one goes to all users at once).

## iOS (simulator)

The iOS app runs the same shared Compose screens as Android (`shared/src/iosMain` holds the iOS
actuals). The Xcode project `iosApp/` is described in text by `iosApp/project.yml` (XcodeGen); the
generated `GreenThumb.xcodeproj` and `iosApp/build/` are gitignored. Swift is a thin shell: scene
delegate, Firebase (Remote Config kill-switch, Crashlytics), notification delegate and the SwiftUI
widget `GreenThumbWidget`. Today it is built and tested only on the iOS Simulator, against the
production server. There is no paid Apple Developer account yet (see [After the Apple Developer
account](#after-the-apple-developer-account)).

| Configuration | Bundle id | Name | Link scheme | App Group |
|---|---|---|---|---|
| Debug | `com.greenthumbplantcare.debug` | GreenThumb Debug | `greenthumbdebug://plant/<id>` | `group.com.greenthumbplantcare.debug` |
| Release | `com.greenthumbplantcare` | GreenThumb | `greenthumb://plant/<id>` | `group.com.greenthumbplantcare` |

The version in `iosApp/project.yml` (`MARKETING_VERSION` / `CURRENT_PROJECT_VERSION`) must equal
Android `versionName` / `versionCode` (now 0.9.4 / 15); the kill-switch compares build numbers, and
`check-ios.sh` fails on a mismatch. Unlike Android, the recovery key survives an uninstall on iOS
(Keychain, `ThisDeviceOnly`): a reinstalled app signs in by itself.

### iOS prerequisites

| Tool | Requirement |
|---|---|
| **Xcode 27** | with the iOS 27 Simulator runtime (`xcodebuild -version`) |
| **JDK 21** | `JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home` for Gradle and Maestro; the Xcode Gradle phase falls back to this path |
| **XcodeGen** | 2.46 or newer, `brew install xcodegen` |
| Maestro 2.12 + AXe 2.0 (optional) | iOS UI flows in `maestro/ios/` (see its README); AXe taps system UI (photo picker, banners, Home Screen) |
| Firebase plists | `iosApp/GreenThumb/Firebase/GoogleService-Info-{Debug,Release}.plist`; without them the app builds and the kill-switch fails open |

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
xcodebuild -version
xcodegen --version
"$JAVA_HOME/bin/java" -version
xcrun simctl list devices available | grep iPhone   # pick a simulator; its UDID replaces <UDID> below
```

### Generate, build, install and launch

Run from `kmp/`. The first build resolves the Firebase package and links the Kotlin framework
(about 4–6 minutes); later builds are faster. `bootstatus -b` boots the simulator if it is shut down.

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
xcrun simctl bootstatus <UDID> -b
cd iosApp && xcodegen generate
xcodebuild -project GreenThumb.xcodeproj -scheme GreenThumb -configuration Debug -sdk iphonesimulator -destination id=<UDID> -derivedDataPath build/DerivedData -clonedSourcePackagesDirPath build/SPM build
xcrun simctl install <UDID> build/DerivedData/Build/Products/Debug-iphonesimulator/GreenThumb.app
xcrun simctl launch <UDID> com.greenthumbplantcare.debug
cd ..
```

The same in one step: `bash scripts/ios-run.sh <UDID>` (`--release` for Release, `-- <args>` passes
launch arguments). Release: `-configuration Release`, app `Release-iphonesimulator/GreenThumb.app`,
bundle id `com.greenthumbplantcare`.

Debug-only launch arguments (compiled out of Release; `check-ios.sh --release` proves it):
`-GTBaseURL http://127.0.0.1:9` (offline simulation), `-GTCrashlyticsCollection YES` (send crash
reports from Debug), `-GTTestCrash swift|kotlin` (test crash), and the file
`Documents/debug_min_supported_build` in the app data container (kill-switch override).

### iOS gate and tests

| Task | Command (from `kmp/`, JDK 21 exported) |
|---|---|
| Full iOS gate | `GT_IOS_SIM_UDID=<UDID> bash scripts/check-ios.sh` |
| Full iOS gate + Release simulator build | `GT_IOS_SIM_UDID=<UDID> bash scripts/check-ios.sh --release` |
| iOS grep rules and InfoPlist.strings parity only (no Gradle, no simulator) | `bash scripts/check-ios.sh --grep-only` |
| Self-test of the iOS gate rules | `bash scripts/check-ios-selftest.sh` |
| iOS unit tests (Kotlin, inside the booted simulator) | `xcrun simctl bootstatus <UDID> -b && GT_IOS_SIM_UDID=<UDID> ./gradlew :shared:iosSimulatorArm64Test` |
| Widget Swift tests | run by `check-ios.sh` (`xcodebuild test -scheme GreenThumbWidgetTests`) |

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
GT_IOS_SIM_UDID=<UDID> bash scripts/check-ios.sh
xcrun simctl bootstatus <UDID> -b && GT_IOS_SIM_UDID=<UDID> ./gradlew :shared:iosSimulatorArm64Test
```

`check-ios.sh` fails fast and prints a step summary: iOS grep rules (network only through
`core.network`, no logging of key-like values), version parity, `:shared:compileKotlinIosArm64` +
`:shared:iosSimulatorArm64Test`, `xcodegen generate` + Debug build with checks of the built bundle
(identity, App Group, icon, localizations, privacy manifest, widget appex without the Kotlin
framework), the widget Swift tests, and with `--release` the same for Release plus the dSYM and the
Crashlytics upload phase. It boots only the `GT_IOS_SIM_UDID` simulator: the Kotlin unit tests run
inside it, because a standalone simulator process has no Metal and CoreImage (QR) tests fail there.
Without `GT_IOS_SIM_UDID` the Gradle test task picks its own simulator in standalone mode.
The Android gate `scripts/check.sh` stays separate and must stay green too. Compose UI tests do not
run on iOS at CMP 1.12; iOS UI is checked with the Maestro flows in `maestro/ios/`.

Crashlytics notes:

- Every Release build, including the simulator build of `check-ios.sh --release`, runs the
  `Crashlytics upload-symbols` phase and uploads a dSYM to the Release Firebase app. This is
  harmless noise in the Firebase project. The phase has no opt-out switch; it skips itself only when
  the tool, the Release plist or the dSYM is missing, and `check-ios.sh --release` requires it to run.
- In Debug, a change of `-GTCrashlyticsCollection` takes effect one launch late: Crashlytics reads its
  stored value when it is configured. A fresh install starts with collection disabled.

### Known iOS gaps

- **Dynamic Type:** the app does not follow the iOS text size setting at Compose Multiplatform 1.12
  (planned with CMP 1.13).
- **QR screenshots:** iOS cannot block screenshots of the recovery-key QR screen. The QR is hidden
  while the screen is recorded, and the screen asks the user not to take screenshots.
- **No camera on iOS:** every photo flow (cover, photo diary, smart camera) uses the gallery
  (PHPicker). The feature keeps its name "Smart camera" / «Умная камера».
- No real push reminders yet (needs the paid account, below); local test notifications and taps on
  notifications with `plant_id` work. Password-manager saving of the key is off on iOS.

### After the Apple Developer account

Steps once the paid account ($99/year) exists, in this order:

1. **APNs key → Firebase:** create an APNs auth key (`.p8`) in the Apple Developer portal and upload
   it in Firebase Console → Project settings → Cloud Messaging for both iOS apps
   (`com.greenthumbplantcare` and `.debug`).
2. **FCM/push registration on the server:** add the Firebase Messaging SDK, the
   `aps-environment` entitlement and `registerForRemoteNotifications`; send the FCM token to the
   server (`POST /api/push/subscribe-fcm`, as on Android) instead of the local-only switch in
   `PushTokens.ios.kt`, and replace the iOS "reminders come later" note.
3. **Associated Domains + `apple-app-site-association`:** add `applinks:greenthumb.xmpp.site`
   (and `webcredentials:` for step 4) to the entitlements and serve
   `https://greenthumb.xmpp.site/.well-known/apple-app-site-association` with the Team ID and
   bundle ids (the iOS counterpart of `assetlinks.json`).
4. **Password-manager AutoFill/vault:** with `webcredentials` in place, implement the iOS
   `RecoveryKeyVault` (now `isSupported = false`) so the key can be saved to iCloud Keychain /
   password managers.
5. **TestFlight/App Store:** set the Team ID, archive Release for a device, upload to App Store
   Connect, TestFlight, then App Store review; replace the App Store search URL of the update
   button with the app's real App Store link.

Signing: ad-hoc signing (`CODE_SIGN_IDENTITY "-"`, `CODE_SIGNING_REQUIRED NO`) is set project-wide
in `iosApp/project.yml` for the Simulator. For device and TestFlight builds, scope these settings to
`[sdk=iphonesimulator*]` in `project.yml` and set `DEVELOPMENT_TEAM` (the Team ID).

Checks on a real device (the Simulator cannot do them):

- Crashlytics in a stripped App Store archive: Kotlin frames are sent as symbol strings from
  `stackTraceToString()` and may not symbolicate. The follow-up to evaluate is passing
  `getStackTraceAddresses()` as `StackFrame(address:)` in `FirebaseBridgeImpl.swift`.
- A cold-start notification tap opens the plant exactly once, even if the app resigns active between
  the `connectionOptions` copy and the `didReceive` copy of the same tap (the Kotlin dedup memory is
  cleared on `sceneWillResignActive`).
- Real camera: the in-app camera is deferred until a device is available.

### iOS mission notes

- The iOS work was tested only with throwaway accounts on production, deleted at the end. One account
  could not be deleted from the app because its key was lost: **`m1-ui-adapt-1`** (created
  2026-11-14 19:01 UTC, display name `UiAdapt`, no plants). Remove it on the server.
- Maestro writes `device-simulator.log` and failure captures that can contain the recovery key:
  send `--test-output-dir` and `--debug-output` to `/tmp` and delete them after the run
  (`maestro/ios/README.md`).

## Rule: never suggest reinstalling

> [!WARNING]
> **Never suggest reinstalling the app** — on Android a reinstall destroys the
> only recovery key, and the account is lost forever. The right advice is
> "update the app in Google Play" (an update does not touch the data).
