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
