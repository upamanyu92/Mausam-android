# Verifying without a device

The original app was built where no Android SDK could be installed and no phone was attached. Everything was still checked, in four layers. Report which layers you did.

| Layer | Proves | Does not prove |
| --- | --- | --- |
| 1. Compile against the real framework | The code is valid Java against Android's real API | That it runs |
| 2. Logic and protocol tests on a laptop | The decisions and the network client are right | That the UI works |
| 3. The app on a CI emulator | It launches, survives, and the flows work | That it looks right |
| 4. Reading the screenshots and video | It looks right | Behaviour on a real phone |

## Layer 1: compile against the real Android framework

Google's SDK downloads may be blocked, but Maven Central usually is not. The Robolectric project publishes the real framework as one jar:

```bash
curl -sSLO https://repo1.maven.org/maven2/org/robolectric/android-all/15-robolectric-12650502/android-all-15-robolectric-12650502.jar   # ~185 MB
```
Add a stub `R` class (the real one needs the Android build), then compile everything:

```java
package com.example.app;                       // your package
public final class R {
  public static final class string { public static final int app_name = 0x7f010001; }
  public static final class style  { public static final int AppTheme = 0x7f020001; }   // every R.x.y the code uses
  public static final class drawable { public static final int app_icon = 0x7f030001; }
}
```
```bash
javac -nowarn -source 8 -target 8 -cp android-all.jar -d out R.java $(find app/src/main/java -name '*.java')
```
Exit 0 with only deprecation notes means it compiles. Update the stub when you add a resource the code references (a missing symbol on `R.` is a stub problem, not a code problem). XML resources: `xmllint --noout res/**/*.xml`.

This catches mistakes before a 10-minute CI run, and it is fast enough to run after every edit.

## Layer 2: tests on a laptop

**Design for it.** Keep decisions in plain classes with no `Context`, with their inputs passed in:

```java
interface Source { boolean on(AlertKind k); double value(AlertKind k, int param); }
static List<Candidate> forecast(Source s, City city, Weather w, long now) { ... }
```
Then a test can pass a fake `Source`, a synthetic forecast and any `now`, and assert exactly when something should and should not fire. `org.json` works on a plain JVM from `android-all`, so JSON parsing is testable too.

```bash
javac ... -d out src/.../Rules.java test/RulesTest.java && java -cp out:android-all.jar com.example.app.RulesTest
```
Good tests from this project: nothing subscribed means nothing sent; fires at the chosen hour and not an hour later; stable key so it does not fire twice; stale data is ignored; thresholds are respected at the boundary; directions wrap around north; interpolation at 0, 15 and 30 minutes.

**Beware tests that fail for the wrong reason.** A fake forecast whose "downloaded at" time was its first hour looked 13 hours old by evening and was correctly ignored, so the test was wrong, not the code. When a test fails, decide which side is wrong before changing code.

**Live-data tests.** Call the real services from the harness (`Weather.fetch(...)`, the provider parsers) and print a table. This found fields the app was throwing away, a source that disagreed with the rest, and a parser bug. Free services rate-limit shared addresses (HTTP 429, 503). Retry with a delay and let the test report "source unavailable" rather than fail.

**Capture real responses** (`curl > file.json`) and test the parser against them offline, so a parser can be verified even when the service is down.

**Run the real backend locally.** If the app calls a backend you control, start it on `127.0.0.1` with a **fake upstream** and point the app's own client at it:

```python
# serve_fake.py: the gateway's real code, with its upstream replaced by a recorder
from app import main
main.get_client = lambda: fake_client_that_records_and_returns_text
uvicorn.run(main.app, host="127.0.0.1", port=8765)
```
```bash
python3 -m venv venv && venv/bin/pip install -r requirements.txt
java -Dhttp.nonProxyHosts='127.0.0.1|localhost' -cp out:android-all.jar ClientTest      # NO_PROXY=127.0.0.1 too
```
Make the base URL a static field the test can set. Check: the request shape the upstream actually received, a good key, a wrong key (401), the rate limit (429 with `Retry-After`), an upstream failure (502), and malformed replies. This also found a client bug: Java's fixed-length streaming mode discarded the error body on a 401 (see pitfalls).

**Negative tests.** After writing a checker, feed it something bad and confirm it fails (a planted key file, a broken page). A checker that never says no is worthless.

**Throwaway keystores** for signing logic: `keytool -genkeypair` a test key and run the real CI shell steps locally across every branch (secrets missing, bad base64, wrong store password, wrong alias, success).

## Layer 3: the app on a CI emulator

See `ci-and-releases.md` and `templates/screenshots.sh`. Order the script so the most important evidence is captured and uploaded first. Include, per visual change: the changed screen, one scroll position at a time down the page, dialogs, and the empty/loading state if it matters. For behaviour: grant permissions, send a test notification, force background jobs, and read `adb logcat` for your app's tag.

A run that ends in a launcher screen, or screenshots of 0 bytes, means the app or the emulator died. Read the host-side logcat for `FATAL EXCEPTION`, `Process: <package>` and `Caused by`. That is how the missing `ACCESS_NETWORK_STATE` crash was found: the stack trace named the line in `onCreate`.

## Layer 4: look at the output

Download the screenshots and read them. Build a contact sheet to compare several at once:

```python
from PIL import Image
ims = [Image.open(n).convert('RGB') for n in names]
w = 400; h = int(ims[0].height * w / ims[0].width)
sheet = Image.new('RGB', (len(ims) * (w + 8), h), 'white')
for i, im in enumerate(ims): sheet.paste(im.resize((w, h)), (i * (w + 8), 0))
```
Reading screenshots caught what code review and compilation did not: a flat band where the status bar met the background, a moon disc overlapping a button, a dialog that still used the stock style because it was shown through a different code path, a panel that looked like a card, text clipped under a pinned header, and a headline that disagreed with the numbers beneath it. For each: fix, push, look again.

Check numbers, not only looks. `scripts/contrast.py` for text (4.5:1) and borders (3:1); compare readings across sources for the same moment and explain differences instead of assuming a bug.

## When something cannot be tested

Say so plainly. Typical honest statements: "compiles and the logic passes 34 cases, but I did not run it on a phone"; "the live service refused my test address, so the parser was checked against a captured response"; "I have no client key, so the real call was verified up to the 401". Then say what the user can check and how.
