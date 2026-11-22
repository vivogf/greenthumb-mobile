# Maestro on local staging

How to run the Android Maestro flows against the local staging server on this Mac.
The app under test is the debug build `com.greenthumbplantcare.debug` built with
`-PgtBaseUrl=http://10.0.2.2:5100`. Recovery keys of staging accounts live only in key
files and are never printed.

Prod (`https://greenthumb.xmpp.site`) and prod accounts are never used here.

## What the staging build changes

- `-PgtBaseUrl=<url>` puts the debug-only string resource `gt_base_url_override` into the
  APK (`kmp/androidApp/build.gradle.kts`). The app uses it only when the build is
  debuggable and the value is not blank (`resolveBaseUrl` in
  `shared/src/commonMain/.../core/network/BaseUrlRule.kt`). Without the property, and in
  every release build, the app talks to prod.
- Cleartext HTTP is allowed only in debug builds and only to `10.0.2.2`
  (`kmp/androidApp/src/debug/res/xml/network_security_config.xml`).
- A staging APK must never reach the owner's Samsung: it holds a prod key, and the app
  deletes the key on a 401 from staging. `install_debug_samsung` in the mission
  `services.yaml` refuses any APK with a non-empty `gt_base_url_override`.

## Prod-host references that stay in the app

`grep -rn "greenthumb.xmpp.site" kmp/shared/src/commonMain kmp/shared/src/androidMain kmp/androidApp/src`
finds three lines. None of them sends app traffic to prod in a staging build:

| Where | Why it stays |
|---|---|
| `shared/.../core/network/BaseUrlRule.kt` `PROD_BASE_URL` | The default of the base URL rule: release builds and debug builds without `-PgtBaseUrl`. |
| `androidApp/src/main/res/values/asset_statements.xml` | Credential Manager asset links. The site's `assetlinks.json` lists the app certificates, so the saved recovery key is shared with the prod domain. A staging server has no such file, and the link is about identity, not API calls. |
| `androidApp/src/main/AndroidManifest.xml` (comment) | Explains the `asset_statements` meta-data above. |

FCM needs no host of ours: the token comes from Firebase (`google-services.json`) and is
registered with the server through `API_BASE_URL`, so a staging build registers it on
staging. Photo URLs come from the server response (`photo_url`), not from a hard-coded host.

## 1. Start staging

```sh
docker start gt-staging-pg gt-staging-minio
pg_isready -h 127.0.0.1 -p 5442
curl -sf http://127.0.0.1:9100/minio/health/live

# Keep this running in its own terminal (or background it and note the PID).
cd /Users/ray/Proj/GreenThumbPWA && node --env-file=/Users/ray/.greenthumb-staging/agent.env \
  --env-file-if-exists=/Users/ray/.greenthumb-staging/owner.env \
  --import tsx server/index-dev.ts > /tmp/gt-staging-server.log 2>&1

curl -sf http://127.0.0.1:5100/api/health    # {"ok":true,"db":true,"revision":"dev"}
```

## 2. Create a staging account (the key goes to a file, never to the screen)

```sh
D=/Users/ray/.greenthumb-staging/test-accounts; N=my-run
mkdir -p "$D" && chmod 700 "$D"
curl -s -c "$D/$N.cookies" -X POST -H 'Content-Type: application/json' -d '{}' \
  http://127.0.0.1:5100/api/auth/create-anonymous \
| N="$N" D="$D" python3 -c 'import json,os,sys,pathlib; u=json.load(sys.stdin)["user"]; p=pathlib.Path(os.environ["D"])/(os.environ["N"]+".key"); p.write_text(u["recovery_key"]+"\n"); p.chmod(0o600); print("user id", u["id"], "-> key file written")'
chmod 600 "$D/$N.cookies"
stat -f '%Lp %N' "$D" "$D/$N.key"    # 700 and 600
```

The key is inside `user` in the response; `/api/auth/me` never returns it. The cookie jar
signs curl in as the same account.

## 3. Build the staging APK and install it on an emulator only

```sh
cd /Users/ray/Proj/GreenThumbMobile-0.9/kmp
lockf -k -t 1800 /tmp/gt-gradle.lock ./gradlew --console=plain :androidApp:assembleDebug \
  -PgtBaseUrl=http://10.0.2.2:5100
A2=/Users/ray/Library/Android/sdk/build-tools/36.0.0/aapt2
$A2 dump resources androidApp/build/outputs/apk/debug/androidApp-debug.apk | grep -A1 gt_base_url_override
lockf -k -t 1800 /tmp/gt-gradle.lock adb -s emulator-5554 install -r \
  androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

Use `emulator-5554` (phone) or `emulator-5556` (tablet) only; never a physical phone.
`JAVA_HOME` must point to JDK 21 for Gradle and Maestro. In the mission, the same steps
are `commands.assemble_debug_staging` and `commands.install_debug_emulator` /
`commands.install_debug_tablet`.

## 4. Run flows

A flow that signs in uses the `${GT_RECOVERY_KEY}` placeholder. Run it only through
`render-smoke.sh`: it writes a 0600 copy with the key, filters the Maestro output (the key
becomes `<GT_RECOVERY_KEY>`, any UUID `<REDACTED-UUID>`) and deletes the copy, the run log
and `--debug-output` afterwards.

```sh
cd /Users/ray/Proj/GreenThumbMobile-0.9/kmp
GT_FLOW=smoke.yaml GT_KEY_FILE=/Users/ray/.greenthumb-staging/test-accounts/my-run.key \
GT_DEVICE=emulator-5554 \
lockf -k -t 1800 /tmp/gt-gradle.lock bash maestro/render-smoke.sh run
```

- `GT_FLOW` is relative to `kmp/maestro`; `GT_STEP` passes `STEP` to staged flows.
- `smoke.yaml` needs an account with no plants. It signs in, sets the season mode to Off
  (so the overdue numbers do not depend on the month), adds a plant with a past
  last-watering date, waters it, refreshes, relaunches offline, then deletes the plant and
  sets the season mode back to Auto.
- Once the app is signed in, keyless flows run with plain Maestro:
  `lockf -k -t 1800 /tmp/gt-gradle.lock maestro test --udid emulator-5554 --no-ansi <flow>`.
  Maestro 2.12.1 rejects absolute `takeScreenshot` paths: use relative names and
  `--test-output-dir <dir>`.
- `water-single-scroll.yaml` (VAL-CROSS-017) is keyless and needs the app in English. Run it from
  the `kmp` directory with the dashboard open, one view mode and the filter `All`, and scroll so that
  `FIRST` is the top plant or partly off the top. Pass the names in quotes, because names can contain
  spaces: `-e "FIRST=<name>" -e "TARGET=<name>" -e "NEXT=<name>"`. `FIRST` is the first visible plant
  before the tap, `TARGET` is the plant whose water button is tapped, and `NEXT` is the plant that should
  be first after the tap (for a tap on another row, use the `FIRST` name again). Command, under the lock:
  `lockf -k -t 1800 /tmp/gt-gradle.lock maestro test --udid emulator-5554 --no-ansi
  --test-output-dir <dir> -e "FIRST=<name>" -e "TARGET=<name>" -e "NEXT=<name>" maestro/water-single-scroll.yaml`.
  The flow checks only that the `FIRST` card is visible before the tap, that the `NEXT` card is visible
  after it, and that the `TARGET` water button goes away. It does not check that `NEXT` is the top card or
  that only one PATCH was sent: check those from fresh UI dumps and the server log (see the header of the flow).
  `render-smoke.sh` passes only `STEP`, so it cannot run this flow with these variables.

## 5. Read data

```sh
J=/Users/ray/.greenthumb-staging/test-accounts/my-run.cookies
curl -s -b "$J" http://127.0.0.1:5100/api/plants
curl -s -b "$J" http://127.0.0.1:5100/api/plants/<id>/events
docker exec gt-staging-pg psql -U postgres -d greenthumb_staging -Atc "select id, name from plants where user_id = '<user id>'"
```

Photo URLs point at `http://10.0.2.2:5100/photos/...` (the emulator's view of the Mac). On
the Mac, request the same path on `127.0.0.1:5100`. Watering is
`PATCH /api/plants/<id> {"last_watered_date":"YYYY-MM-DD"}`; a journal `water` event is
written only when the date moves forward, so backdate a plant first when a test needs one.

Check that no key leaked (prints only counts):

```sh
K=/Users/ray/.greenthumb-staging/test-accounts/my-run.key
grep -c -F -f "$K" /tmp/gt-staging-server.log <your saved run output>
```

## 6. Clean up

- Delete test plants (`curl -s -b "$J" -X DELETE http://127.0.0.1:5100/api/plants/<id>`) or
  the whole account in the app (Profile → Delete Account).
- Delete Maestro debug folders you created (`~/.maestro/tests/<timestamp>`) and your
  `--test-output-dir`.
- Stop the server you started (`lsof -nP -ti tcp:5100 -sTCP:LISTEN | xargs kill`) and the
  emulator (`adb -s emulator-5554 emu kill`). The containers may stay running.
