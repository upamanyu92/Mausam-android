# Pitfalls

Each entry is a real failure from building and shipping the original app: symptom, cause, fix. Read the heading that looks like your symptom.

## The app

**Crash on launch, or when a switch is turned on: `SecurityException: android.permission.ACCESS_NETWORK_STATE required for jobs with a connectivity constraint`.**
`JobScheduler.schedule(...)` with `setRequiredNetworkType` needs that permission, and it was never declared. It was a latent bug in an older feature and only surfaced when a new feature scheduled the job at startup. Declare the permission, and wrap scheduling in `try/catch (RuntimeException)` so a scheduler problem can never take the app down. Found by running the app on the CI emulator and reading the stack trace in the host-side logcat.

**A 401 or other error shows no message: error body empty, code falls back to `http_401`.**
`HttpURLConnection.setFixedLengthStreamingMode()` plus a 401 makes the JDK drop the error stream. Do not use fixed-length streaming for small JSON posts; let the connection buffer. Test the client on a laptop JVM against a local server, because Android's stack does not show the problem and the JVM does.

**Some dialogs have the new style and some do not.**
Dialogs were created in many places (`builder.show()`, `dialog.show()`, pickers). Make one `Builder` subclass whose `show()` applies the style, and route every dialog through it.

**A coloured band where the status bar meets the background.**
The background only covered the content area. Draw edge to edge: transparent system bars, `SYSTEM_UI_FLAG_LAYOUT_STABLE | LAYOUT_FULLSCREEN | LAYOUT_HIDE_NAVIGATION`, and pad the root view by the window insets.

**First request to a free-tier backend takes a minute or fails.**
Free hosts sleep when idle (30 to 60 seconds to wake). Wake it with the public health endpoint when the feature is enabled, keep a useful offline result meanwhile, use long timeouts for the wake-up and short ones for the call, and decide retry delays from the error code (rate limit: the server's `Retry-After`; bad key or misconfigured server: 30 minutes; transient: 1 minute).

**Several data sources disagree and the headline follows the newest one.**
One source was an outlier by 4 degrees and the headline copied it. Show the sources side by side and use the median when there are three or more, and name the one that differs. The comparison showed immediately why users saw different numbers in other apps.

**A secret was about to be baked into a public release.**
A "client key" in an APK is public the moment the APK is. Do not offer a path that embeds one, not even an optional CI step. Let the user paste it on the device and store it in private preferences, and verify built files with `scripts/check-release-artifacts.sh`.

## CI and the emulator

**The emulator vanishes about ten seconds after the app starts.** The guest log stops mid-line; `adb` says "device not found".
`-gpu swiftshader_indirect` (host GPU emulation) crashed the emulator process. Use `-gpu guest`. Prove it is the emulator and not your app by opening Settings first.

**The step runs to its timeout and fails although the script printed "done".**
Background `adb logcat` and a heartbeat loop inherited the step's output pipe, so the runner waited for them. Redirect their output, store their PIDs and `kill` them in `trap ... EXIT`.

**Screenshots are 0 bytes, `adb` commands hang or read stdin.**
GNU `timeout` runs the command in a background process group. Use `timeout --foreground` and `</dev/null`, and capture with `screencap -p /sdcard/x.png` plus `adb pull`.

**`uiautomator dump` fails or hangs.**
It needs the app idle. Disable animations in the emulator, and respect "reduced motion" in the app so continuous animation stops.

**The commit that introduced the skip phrase published no release.**
The condition is a substring test. Do not write the phrase in commit messages that should release.

**A polling loop ended instantly after midnight.**
It compared clock strings. Poll the run's `status` or a marker written only by the new run.

**A step that should have been skipped ran, or `if: secrets.X` is rejected.**
The `secrets` context cannot be used in a step's `if`. Check inside the step and publish an output; later steps test `steps.<id>.outputs.<name>`. Remember that a step which always exits 0 has "succeeded" even when it decided "not available".

**Free weather and similar APIs return 429 or 503 from CI.**
Shared addresses are rate limited. Make the feature degrade to a dash and make tests tolerant.

**Editing the workflow file runs the whole workflow even with `paths-ignore`.**
The workflow file itself is not ignored. Accept one run, or put the `paths-ignore` change in its own commit first.

## Signing and Play

**Play: "signed with the wrong key".** Compute the SHA-1 of your bundle. It equals Play's "received" value, so signing works and the keystore in the secrets is not the registered one. Use the right keystore or request an upload key reset (see `signing-and-play.md`). Do not resubmit a reset; it restarts the wait.

**Gradle: "Cannot recover key" or `jarsigner`: "key associated with upload not a private key".**
PKCS12 keystores use the keystore password for the key; a separate key password is ignored.

**`keytool -printcert -jarfile app-release.apk` prints nothing.**
APKs signed with v2 or v3 have no classic jar signature. Use `apksigner verify --print-certs`, or read the APK signing block (`scripts/check-release-artifacts.sh` does).

**Cannot find the setting in the Play Console.**
Menus move: *App integrity*, then *Protected with Play*, then *Play Store protection*, then *Manage Play app signing*. Search the console for the setting's name, and ask the owner for a screenshot rather than guessing a path.

**Upload rejected for the version code.**
It must be higher than any earlier upload. Derive it from the CI run number.

**Debug and release APKs will not install over each other.**
Different keys. Uninstall once.

## Website

**A services table is cut off on phones.** Wrap it and stack each row into a card below ~700 px. Verify at 390 px width.
**The phone mock-up pushes the headline off screen on mobile.** Put the text first; `order:-1` on the image was wrong.
**Pages shows 404 right after the push.** The first deploy takes about a minute. Poll for 200 and for a string you just changed.

## Working in a Claude Code cloud session

These were true where this was written (late 2026). Re-test before relying on them.

- **Tags:** pushing a git tag through the session's git proxy is refused (403). Create tags server-side with `gh release create --target <sha>` from CI.
- **Releases:** creating, editing or deleting a release through the API from the session is refused. Do it in CI, or ask the owner to do it. If the session refuses an action, do not route around the refusal with a CI workflow. Offer it to the owner and let them decide.
- **API:** `gh` GraphQL is blocked; use `gh api` REST read calls. Pages API calls are blocked, so verify Pages by fetching the live URL. Actions artifact downloads are blocked, so put what you need on a release and `curl` the release asset.
- **Network:** Google's SDK hosts (`dl.google.com`, `maven.google.com`) are blocked, so no Android SDK and no Android Gradle Plugin locally; CI is the only place that runs Gradle. Maven Central, PyPI and public `api.github.com` reads work.
- **Tool limits:** a leading `sleep N` in a command is refused (poll with a loop that checks a condition); foreground commands are moved to the background after ten minutes and you are notified when they end.
- **Personal data:** a hook refused a command that contained the owner's email address. Do not type personal details into commands, commits or requests. For git identity, reuse the existing one: `GIT_AUTHOR_NAME="$(git log -1 --format=%an)" GIT_AUTHOR_EMAIL="$(git log -1 --format=%ae)" ... git commit`.
- **Don't wait on a result that will not come.** When a poll shows a job stuck far beyond its usual time, check which step is running and how long it has been, and look for a hang instead of waiting.
