# Signing and the Play Console

## Keys, in one picture

| Key | Who holds it | Used for |
| --- | --- | --- |
| **Upload key** | You (keystore in repository secrets) | Signs the `.aab` you upload |
| **App signing key** | Google (Play App Signing) | Re-signs what users install |
| Debug key | Committed to the repo, public on purpose | Test builds only |

Keep **Play App Signing** on. It means a lost upload key can be reset, whereas a lost app signing key on an app without Play App Signing is not recoverable.

## Create the upload keystore (once)

```bash
keytool -genkeypair -v -keystore upload-keystore.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
```
- Back it up somewhere safe and record the passwords. If it is lost you must use the upload-key-reset route below.
- Java 17 and newer create **PKCS12** keystores, where the key password is the keystore password and `-keypass` is ignored. If you set two different passwords and Gradle says "Cannot recover key", check this first.
- Show the fingerprint the Play Console will compare: `keytool -list -v -keystore upload-keystore.jks | grep -E 'SHA1|SHA256'`.

## Secrets and Gradle

Repository secrets (Settings, Secrets and variables, Actions):

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | the `.jks` as one base64 line |
| `ANDROID_KEYSTORE_PASSWORD` | keystore password |
| `ANDROID_KEY_ALIAS` | alias, e.g. `upload` |
| `ANDROID_KEY_PASSWORD` | key password |

`templates/build.gradle.signing.snippet` reads `ANDROID_KEYSTORE_PATH` and the three passwords from the environment, signs `release` only when a path is given, and leaves it unsigned otherwise, so debug builds, forks and pull requests never fail for lack of a key. CI decodes the keystore to `$RUNNER_TEMP` and passes the path.

Pass passwords to `keytool` with `-storepass:env VARNAME`, never on the command line. GitHub masks secret values in logs, but not in files you write yourself, so never echo them into a summary.

## Verify what you built

`scripts/check-release-artifacts.sh app-release.aab app-release.apk` prints the SHA-1 and SHA-256 of the signer of each file, flags key files and secret-like strings, and exits non-zero if anything is wrong. By hand:

```bash
jarsigner -verify app-release.aab                          # "jar verified."
keytool -printcert -jarfile app-release.aab | grep -E 'SHA1|SHA256'
$ANDROID_HOME/build-tools/*/apksigner verify --print-certs app-release.apk
```
The bundle and the APK must show the **same** certificate. The Play Console shows **SHA-1** in its errors, so compare that one.

Export the public certificate (this is what Google asks for in a key reset, and it contains no private key):
```bash
keytool -printcert -jarfile app-release.aab -rfc | awk '/BEGIN CERT/{p=1} p{print} /END CERT/{exit}' > upload_certificate.pem
openssl x509 -in upload_certificate.pem -noout -fingerprint -sha1     # must equal the SHA-1 above
```

## "Your Android App Bundle is signed with the wrong key"

Play prints two SHA-1 values: the one it **expects** and the one it **received**.

1. Compute the SHA-1 of your bundle (above). It will equal "received". That proves the pipeline works, and the keystore in your secrets is simply not the one Play knows.
2. Choose one fix:
   - **A. Use the registered key.** Find the keystore whose SHA-1 equals the "expected" value (`keytool -list -v -keystore X.jks`), then put it and its three passwords into the four secrets. This is the quickest fix if you still have it.
   - **B. Reset the upload key.** In the Play Console, open the app, then **Protected with Play**, then **Play Store protection**, then **Manage Play app signing**. In **Upload key certificate** choose **Request upload key reset**, pick a reason, and upload `upload_certificate.pem`. Google's menus move, so if you cannot find it, search the console for "upload key reset". The official page is *Use Play App Signing* in the Play Console Help.
3. Reset details (from Google's help and community guidance): only the **account owner** sees the section; Play App Signing must already be on; upload only the certificate, never the keystore; Google emails an activation time, usually about **48 hours** later; **do not submit twice**, because a second request restarts the wait; the reset does not affect the app signing key or existing users.
4. While waiting, do not change the keystore secrets and do not keep uploading bundles.
5. When it is approved, set the expected fingerprint in the workflow (`PLAY_UPLOAD_SHA1`) to the new key so the release notes say "matches", then upload.

Make CI do the comparing: the workflow knows the expected SHA-1 and writes "NOT the key the Play Console expects, so Play will reject the .aab" into the notes when it differs. The mismatch is then visible before anyone uploads.

## Play Console checklist

Verify details against the console itself, because Google changes them. These are the things this project had to prepare.

1. **Create the app.** Default language, app or game, free or paid. Accept Play App Signing.
2. **First upload** to a test track (Internal testing is the fastest) to confirm the signing key. Release names and notes are free text.
3. **Store listing.** Title (30 characters), short description (80), full description (4,000), app icon (512 × 512 PNG), feature graphic (1024 × 500), phone screenshots. Real screenshots from the CI emulator are fine; avoid showing third-party content such as news headlines.
4. **App content.**
   - **Privacy policy URL**: the GitHub Pages `privacy.html`.
   - **Data safety**: see below.
   - **Content rating** questionnaire, **target audience** (choose adults or general audience if the app is not made for children), **ads** declaration, **app access** (is anything behind a login or special state; say no if all features are open), news/government/financial declarations if they apply.
5. **Permissions.** Foreground approximate location and notifications need no special form. Background location, SMS, call log and similar sensitive permissions do. Prefer not to request them.
6. **Testing requirement for new personal accounts.** Google's help page *App testing requirements for new personal developer accounts* says personal accounts created after 13 November 2023 must run a closed test with at least 12 testers, each opted in continuously for the 14 days before applying for production access. Production and pre-registration stay disabled until then, and a tester who leaves and rejoins does not keep earlier days. Check the current page, because the numbers have changed before (it began at 20 testers). Plan the launch date around the 14 days, and keep your own record of when each tester joined.
7. **Release to production** only after the testing requirement is met and the app passes review.

## Data safety form: how to decide

Rules of thumb (check the form's own help for exact wording):
- Data that **leaves the device** counts as collected, even if the developer never sees it, when it is sent to a service for the app's features. Data that stays on the device does not.
- Sending data to a service provider that processes it on the app's behalf is not "selling". Say what is shared and why.
- Say **encrypted in transit: yes** only if all traffic is HTTPS (check `usesCleartextTraffic="false"` and the hosts list from `scripts/privacy-facts.sh`).
- If you hold no data about users, the deletion answer is that there is nothing to delete on your side, plus how a user clears local data (Settings, Apps, the app, Storage, Clear data).
- The answers must match the privacy policy. Write the policy first, then fill the form from it.

Worked example (a weather app): *Approximate location* (rounded, sent to weather services to show weather, optional); *Other user-generated content*: none; *Personal info, financial, health, messages, photos, contacts, app activity, web history, device or other IDs*: none collected; ads: none; analytics: none; third-party libraries: none.

## After the first upload

- Fix the expected fingerprint in CI so the notes stay truthful.
- Every later push produces a release with a higher `versionCode`; download the `.aab` from the newest release and upload it to the track.
- Keep the privacy policy current: a new network host, permission or stored data means an edit to `docs/privacy.html` and the date on it, and a recheck of the Data safety answers.
