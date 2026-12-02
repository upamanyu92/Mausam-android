# CI and releases

`templates/android.yml` is the complete workflow that ran in production. This page explains the parts and why they are shaped that way.

## Triggers

```yaml
on:
  push:
    branches: [main]
    paths-ignore: ['docs/**']        # the website needs no app build or release
  pull_request:
    paths-ignore: ['docs/**']
  workflow_dispatch:
permissions:
  contents: write                    # needed to create releases
```

Two jobs: `assemble-debug` (build, sign, release) and `ui-screenshots` (emulator). The second `needs` the first and runs on pushes to `main`, so a slow emulator never delays a release.

## A release on every commit

- Tag: `v<versionName>-build.<GITHUB_RUN_NUMBER>`. Create it with `gh release create "$TAG" files... --target "$GITHUB_SHA" --notes-file notes.md --latest`. The tag is created on GitHub's side, so you never need to push a tag. That matters wherever tag pushes are blocked, as they are behind some proxies.
- Notes: the commit message, then a line about how the APK is signed, then the **signing summary** (see below).
- **Skip phrase.** `!contains(github.event.head_commit.message, '[skip release]')` skips the publish step. The check is a plain substring match, so a commit that merely *mentions* the phrase skips itself. This happened: the commit that introduced the feature described the phrase and published nothing. Keep the literal phrase out of commit messages that should release.
- Releases accumulate and each holds ~20 MB per file. Say so, and tell the owner they can delete old ones. Deleting is their call.
- `versionCode` comes from `GITHUB_RUN_NUMBER` in `build.gradle` (`templates/build.gradle.signing.snippet`), so every build is a valid update of the last.

## Two signing keys, on purpose

| Build | Key | Why |
| --- | --- | --- |
| Debug APK | A fixed debug keystore **committed to the repo** (password `android`, public on purpose) | Without it, CI invents a new debug key on every run and each release refuses to install over the previous one. |
| Release `.aab` and `.apk` | The private upload key from repository secrets | This is what Google Play accepts. See `signing-and-play.md`. |

The two keys differ, so a release APK cannot update a debug install. Tell testers to uninstall once.

## Make CI observable

An agent often has no access to workflow logs (private logs need a login; artifact downloads can be blocked by a proxy). Design so the answer comes out another way:

1. **Release notes carry the outcome.** The signing step writes one sentence into the notes: skipped (and why), failed (and the category: wrong keystore password, wrong key password, wrong alias, lint failure), verified (with fingerprints), or verified but not the key Play expects. Read it with `curl https://api.github.com/repos/OWNER/REPO/releases/latest`.
2. **Step conclusions are readable without login** on a public repo: `GET /repos/OWNER/REPO/actions/runs/RUN/jobs` lists each step with `conclusion`. Poll it in a loop until the job completes. A step that failed tells you where to look.
3. **Use `continue-on-error: true` plus an `outcome` check** for steps that may fail for reasons you want to report (the signed build), so a failure becomes a sentence in the notes instead of a dead pipeline. Never let it block the debug release.
4. **Put evidence on a stable "preview" release** (a prerelease named `ui-preview`): screenshots, a progress log, a heartbeat file, the tail of logcat, the video. Upload each file as soon as it exists, with `gh release upload ui-preview file --clobber`, so partial results survive a hang. Download them with plain `curl -L https://github.com/OWNER/REPO/releases/download/ui-preview/FILE`.
5. **Never judge freshness by comparing clock strings.** After midnight `"01:40" > "21:08"` is false and a loop returned immediately. Poll the run's `status`, or a marker that only the new run writes.

## Release signing steps (shape)

```
Prepare release keystore   decode base64, then validate with keytool -storepass:env (never on the command line)
Build signed bundle + APK  continue-on-error; env: ANDROID_KEYSTORE_PATH + the three secrets
Verify release signature   jarsigner -verify on the aab; keytool -printcert -jarfile for SHA-1/SHA-256;
                           apksigner for the apk; the two certificates must match; export the PEM
Summarise                  always(); writes the sentence for the release notes
Publish release            attaches debug.apk, release.aab, release.apk, upload-certificate.pem when verified
```

The keystore secret must be a single base64 line: `base64 -w0 file.jks` on Linux, `base64 -i file.jks | tr -d '\n'` on macOS. `printf '%s' "$B64" | base64 -d` tolerates stray newlines.

## The emulator job

```yaml
- name: Enable KVM
  run: |
    echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules
    sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm
- uses: reactivecircus/android-emulator-runner@v2
  with:
    api-level: 34
    arch: x86_64
    target: google_apis
    profile: pixel_6
    ram-size: 3072M
    heap-size: 512M
    disable-animations: true
    emulator-options: -no-window -gpu guest -no-snapshot -noaudio -no-boot-anim
    script: bash tools/ci/screenshots.sh apk/app-debug.apk shots
```

- **`-gpu guest`, not `swiftshader_indirect`.** With host GPU emulation the emulator process died about ten seconds after the app launched, with the guest log ending mid-line. Guest rendering was stable for every later run.
- Give the step `timeout-minutes: 25` and an `id`, and create the `ui-preview` release in an earlier step so the script can upload as it goes.
- **Everything in the script gets a timeout** (`timeout --foreground 90 adb ...`). One stuck `adb` call otherwise hangs the job for its whole limit.
- **Helpers that outlive the script keep the step open.** A background `adb logcat` stream and a heartbeat loop kept the step's output pipe open, so the step ran to its 25-minute limit and failed even though the script had printed "done" at minute six. Send their output to a file or `/dev/null`, save their PIDs and `kill` them in a `trap ... EXIT`.
- **Heartbeat and logcat on the host.** The guest log dies with the emulator, so stream `adb logcat` to a host file and record a `date UP/DOWN` line every few seconds. They showed the exact moment the emulator vanished.
- **Baseline first.** Open a stock app (Settings) and capture it before blaming your app. It separates "the emulator is broken" from "my app crashes it".
- **Capture with `adb shell screencap -p /sdcard/x.png` then `adb pull`.** `adb exec-out screencap` inside a wrapper produced empty files in a background process group.
- **Tap by text.** `uiautomator dump`, parse the XML, match `content-desc` or `text`, tap the centre of the bounds. Disabling animations keeps the dump from timing out. Set `contentDescription` on controls in the app so they can be found.
- **Seed state, don't type it.** Write the app's `SharedPreferences` XML with `adb push` plus `run-as <pkg> cp`, so the emulator opens straight into a populated screen. Edit a single key between launches with `templates/setpref.py` (pull the file, change it on the host, push it back).
- **Force background jobs.** `adb shell cmd jobscheduler run -f <pkg> <job-id>` runs a scheduled job now. That is how notification delivery was tested on a device with no waiting. Grant runtime permissions with `adb shell pm grant`.
- **Screen recording.** `adb shell screenrecord --size 540x1200 --bit-rate 1800000 --time-limit 62 /sdcard/demo.mp4`, then `adb pull`. About 1.5 MB for a minute. `ffprobe` and `ffmpeg -ss N -frames:v 1` check the duration and pull frames out.
- **Add the screen you just changed to the script.** A section that is below the fold is not verified until a screenshot shows it. Add swipes and captures for new screens in the same commit.

## Reading results from outside

```bash
# newest run on main, then its jobs and steps
curl -s "https://api.github.com/repos/OWNER/REPO/actions/runs?branch=main&per_page=1"
curl -s "https://api.github.com/repos/OWNER/REPO/actions/runs/RUN/jobs"
# the latest release, its files and its notes
curl -s https://api.github.com/repos/OWNER/REPO/releases/latest
```
Anonymous GitHub API calls are limited to 60 per hour per address. Poll every 15 to 20 seconds, not faster.
