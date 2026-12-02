---
name: android-app-to-play-store
description: Take a native Android app from first commit to Google Play. Verify UI and behaviour without a device by running the app on a CI emulator and reading real screenshots, test logic against local harnesses, publish a release on every commit, sign a release bundle (.aab) with repository secrets, diagnose Play Console "signed with the wrong key" errors and reset the upload key, and write a privacy policy and a website on GitHub Pages from what the code actually does. Use when shipping or releasing an Android app, setting up GitHub Actions for Android, signing an .aab or APK, fixing a Play Console upload or signing error, preparing the Data safety form or a privacy policy, keeping API keys out of an APK, or checking Android UI changes when no device is available. For a Capacitor web game use ship-android-game-to-play instead.
---

# Android app to Play Store

A playbook proven end to end on a real native Android app (Java, no third-party libraries): built and tested with no device and no Android SDK on the machine, released on every commit, signed, documented with a privacy policy and website, and uploaded to the Play Console. Everything here was run for real. `references/pitfalls.md` lists what broke and how it was fixed, so read it before you debug something that feels familiar.

## Ground rules

1. **No secret ever goes into an APK, the repository, a release or a log.** Keys the app needs are entered by the user on the device and kept in private storage. Signing keys live only in repository secrets. Check built files with `scripts/check-release-artifacts.sh` before they go public.
2. **Say what you actually verified.** Compiling is not running, and running is not looking right. Report which of the three you did, and what you could not test.
3. **When you cannot see logs or a device, make the pipeline report on itself.** Put the result, the reason for a failure and the evidence (screenshots, a progress log, a fingerprint) where you can read it, such as release notes and release assets.
4. **Ask before anything public or destructive**: publishing, deleting releases, resetting keys. A request for one action does not authorise the next.
5. **Look at real output.** Screenshots caught problems no compile or test did. Read them before saying a UI change is done.
6. **Respect the data you use**: attribution, licences, rate limits and non-commercial terms. They decide what you may ship (see `references/privacy-and-site.md`).

## The pipeline

Work through the phases in order, or jump to the one you need. Each ends with a "done when" test.

### 1. Project and versioning
- Native Android with Gradle. The fewer libraries, the shorter the privacy policy and the smaller the attack surface.
- `versionCode` must rise with every build, or Play rejects the upload. Derive it from the CI run number: `versionCode BASE + Integer.parseInt(System.getenv('GITHUB_RUN_NUMBER') ?: '0')`. Keep `versionName` human-meaningful.
- Declare every permission the code needs. A job with a network constraint needs `ACCESS_NETWORK_STATE`, or scheduling throws and the app crashes (`references/pitfalls.md`).
- Done when: the app compiles in CI with `gradle :app:assembleDebug`.

### 2. Verify without a device
Read `references/verification-without-a-device.md`. In short:
- Keep decision logic in plain classes with no `Context`, so it can be tested on a laptop with synthetic data and with live data.
- Compile all sources against the real Android framework jar (`android-all` from Maven Central) with a stub `R` class. This catches errors before CI.
- Run the **real** backend you depend on locally with a fake upstream, and call it with the app's own client code.
- Run the app on a **CI emulator** (`templates/screenshots.sh`, `templates/android.yml`), publish the screenshots to a release, download them and look at them. Do this for every visual change.
- Done when: logic tests pass, the emulator run is green, and you have looked at the screenshots of the screens you changed.

### 3. CI and a release on every commit
Read `references/ci-and-releases.md`. In short:
- One workflow: build the debug APK, publish a GitHub release per commit on `main` tagged `v<versionName>-build.<run number>`, with the commit message as the notes. Create the tag with `gh release create --target $GITHUB_SHA` so no tag push is needed.
- A fixed, committed **debug** keystore (public on purpose) so every debug build installs over the last one. It is never used for Play.
- Ignore doc-only changes with `paths-ignore`. `[skip release]` in a commit message skips the release, **including when you only mention the phrase in that message**.
- Done when: pushing to `main` produces a release with an installable APK.

### 4. Signing the release bundle
Read `references/signing-and-play.md`. In short:
- Four repository secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. Gradle reads them from environment variables (`templates/build.gradle.signing.snippet`).
- CI decodes the keystore, validates it **before** building (opens, alias exists), builds `bundleRelease` and `assembleRelease`, verifies both signatures come from the same certificate, and writes the result and the certificate's SHA-1 and SHA-256 into the release notes. It also attaches the public certificate as `.pem`.
- Done when: the release notes say "verified" and show a fingerprint, and `scripts/check-release-artifacts.sh` on the `.aab` is clean.

### 5. Privacy policy and website on GitHub Pages
Read `references/privacy-and-site.md`. In short:
- Run `scripts/privacy-facts.sh <project>` and write the policy from its output: permissions, every host the app contacts and what each receives, what is stored, optional features. Never write it from memory or a template alone.
- Put the site in `docs/` (with `.nojekyll`), and check it with `scripts/site-check.js` and `scripts/contrast.py`. The Pages URL is `https://<owner>.github.io/<repo>/`; the policy URL goes in the Play Console.
- Done when: the live URLs return 200, the checks pass, and you have read the rendered pages.

### 6. Play Console
Read `references/signing-and-play.md`. In short:
- Create the app, keep **Play App Signing** on, upload the first bundle to a test track, fill in the store listing, Data safety, content rating and the privacy policy URL.
- Check the current testing requirement for new personal developer accounts before planning a launch date.
- If the upload fails with **"signed with the wrong key"**, compare the SHA-1 Play expects with the one in your release notes. Either put the right keystore in the secrets, or request an **upload key reset** and give Play the `.pem` certificate. Do not resubmit the request.
- Done when: Play accepts the bundle on a test track.

## Quick commands

```bash
# What did this release actually contain, and which key signed it?
scripts/check-release-artifacts.sh app-release.aab app-release.apk

# Facts for the privacy policy and the Data safety form
scripts/privacy-facts.sh /path/to/project

# Text contrast (4.5 body text, 3 large text and borders)
scripts/contrast.py '#ffffff:#2d5a98' '#f0f5fd:#2d5a98+#ffffff@0.08'

# Render the site at desktop and phone width and report problems
NODE_PATH=$(npm root -g) node scripts/site-check.js out/ docs/index.html docs/privacy.html

# Watch a CI run without logging in (public repos)
curl -s "https://api.github.com/repos/OWNER/REPO/actions/runs?branch=main&per_page=1"
```

## Files

| File | Use |
| --- | --- |
| `references/ci-and-releases.md` | Workflow anatomy, per-commit releases, the emulator job, making CI observable |
| `references/signing-and-play.md` | Keystore secrets, verification, wrong-key recovery, Play Console checklist, Data safety |
| `references/verification-without-a-device.md` | Local compile and test harnesses, running the real backend, reading screenshots |
| `references/privacy-and-site.md` | Writing the policy from the code, the site, attribution and licence traps |
| `references/pitfalls.md` | Every real failure found, with the cause and the fix |
| `templates/android.yml` | The full working workflow (debug build, signing, release, emulator job) |
| `templates/screenshots.sh`, `templates/setpref.py` | The emulator script and the helper that edits app preferences |
| `templates/build.gradle.signing.snippet` | Signing configs and `versionCode` for `app/build.gradle` |
| `scripts/` | Four tested helpers, listed above |

Templates are copies of files that ran in production. Copy `android.yml` to `.github/workflows/`, and `screenshots.sh` and `setpref.py` to `tools/ci/` (the workflow calls them from there). Lines marked `ADAPT` are specific to the original app: replace the package name, the launch activity, the seeded state, the tapped screens and the expected Play fingerprint before using them.
