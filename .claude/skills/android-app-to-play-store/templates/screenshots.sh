#!/usr/bin/env bash
# WORKED EXAMPLE from the Mausam weather app. The plumbing is reusable as it is: timeouts on every adb
# call, a progress log, a heartbeat and logcat stream that survive the emulator dying, incremental upload
# of each screenshot to a GitHub release, tap-by-text through uiautomator, and editing the app's
# SharedPreferences between launches. Lines marked "ADAPT" are specific to Mausam: replace the package,
# the launch activity, the seeded preferences and the screens that are captured with your own.
#
# Installs the debug APK on a running emulator, seeds app state, and captures screenshots.
# Usage: screenshots.sh <apk> <output-dir>
# Needs setpref.py next to it. Expects GH_TOKEN and GH_REPO in the environment to upload as it goes.
set -uo pipefail  # no -e: a failed tap should not stop the remaining screenshots
APK="$1"; OUT="$2"
PKG=com.example.app                                   # ADAPT: your applicationId
ACT="$PKG/com.example.app.MainActivity"               # ADAPT: your launch activity
mkdir -p "$OUT"

log() { echo "[$(date +%T)] $*" | tee -a "$OUT/progress.log"; }
# Every adb call gets a timeout so one stuck call cannot hang the whole job.
ADB_BIN="$(command -v adb)"
adb() { timeout --foreground 90 "$ADB_BIN" "$@" </dev/null; }
# Upload files to the ui-preview release as soon as they exist (survives later hangs).
publish() {
  [ -n "${GH_TOKEN:-}" ] || return 0
  timeout --foreground 90 gh release upload ui-preview "$@" --clobber >/dev/null 2>&1 || true
}

# Host-side logging that survives the emulator dying: a logcat stream and a heartbeat.
"$ADB_BIN" logcat -v time > "$OUT/logcat-stream.txt" 2>&1 </dev/null &
LOGCAT_PID=$!
(
  while true; do
    if timeout --foreground 6 "$ADB_BIN" shell echo ok </dev/null >/dev/null 2>&1; then st=up; else st=DOWN; fi
    echo "$(date +%T) $st" >> "$OUT/heartbeat.txt"
    sleep 3
  done
) >/dev/null 2>&1 </dev/null &
HEARTBEAT_PID=$!
# Background helpers must not outlive the script: they would hold the CI step's output pipe open
# and the step would only end at its timeout.
trap 'kill "$LOGCAT_PID" "$HEARTBEAT_PID" 2>/dev/null' EXIT
publish_diag() {
  tail -n 800 "$OUT/logcat-stream.txt" > "$OUT/logcat-tail.txt" 2>/dev/null
  publish "$OUT/logcat-tail.txt" "$OUT/heartbeat.txt" "$OUT/progress.log"
}
alive() { [ "$(timeout --foreground 10 "$ADB_BIN" get-state </dev/null 2>/dev/null)" = device ]; }

log "devices: $(adb devices | tail -n +2 | tr '\n' ' ')"
log "screen: $(adb shell wm size | tr -d '\r')  sdk: $(adb shell getprop ro.build.version.sdk | tr -d '\r')"
publish "$OUT/progress.log"
timeout --foreground 300 "$ADB_BIN" install -r "$APK" || { log "install failed"; publish "$OUT/progress.log"; exit 1; }
log "installed"

# ADAPT: write whatever preferences put your app into a useful, populated state without any typing.
seed() { # $1 = appearance preference
  cat > /tmp/weather.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
  <int name="slot_count" value="6" />
  <int name="appearance" value="$1" />
  <boolean name="asked_location" value="true" />
  <string name="city_0">{"name":"Mumbai","region":"Maharashtra","district":"","placeId":1275339,"latitude":19.076,"longitude":72.8777}</string>
  <string name="city_1">{"name":"Delhi","region":"Delhi","district":"","placeId":1273294,"latitude":28.6139,"longitude":77.209}</string>
  <string name="city_2">{"name":"Bhubaneswar","region":"Odisha","district":"","placeId":1275817,"latitude":20.2961,"longitude":85.8245}</string>
</map>
XML
  adb push /tmp/weather.xml /data/local/tmp/weather.xml >/dev/null
  adb shell chmod 644 /data/local/tmp/weather.xml
  adb shell run-as "$PKG" mkdir -p shared_prefs
  adb shell run-as "$PKG" cp /data/local/tmp/weather.xml shared_prefs/weather.xml
}

diag() {
  log "focus: $(adb shell dumpsys window | grep -m1 mCurrentFocus | tr -d '\r')"
  log "pid: $(adb shell pidof "$PKG" | tr -d '\r')"
}

shoot() {
  adb shell screencap -p /sdcard/shot.png
  adb pull /sdcard/shot.png "$OUT/$1.png" >/dev/null
  local size; size=$(stat -c %s "$OUT/$1.png" 2>/dev/null || echo 0)
  log "captured $1 ($size bytes)"
  alive || { log "EMULATOR NOT AVAILABLE"; publish_diag; exit 2; }
  if [ "$size" -eq 0 ]; then diag; else publish "$OUT/$1.png"; fi
  publish "$OUT/progress.log"
}

# Taps the first UI node whose content-description or text contains $1.
tap_desc() {
  local xy
  for _ in 1 2 3 4 5 6; do
    rm -f /tmp/ui.xml
    dump=$(timeout --foreground 40 "$ADB_BIN" shell uiautomator dump /sdcard/ui.xml </dev/null 2>&1 | tr -d '\r' | head -3)
    adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    [ -s /tmp/ui.xml ] || log "uiautomator: $dump"
    xy=$(python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    tree = ET.parse('/tmp/ui.xml')
except Exception:
    sys.exit(0)
for node in tree.iter('node'):
    if sys.argv[1] in (node.get('content-desc') or '') or sys.argv[1] in (node.get('text') or ''):
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', node.get('bounds')))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)
    if [ -n "$xy" ]; then log "tap '$1' at $xy"; adb shell input tap $xy; return 0; fi
    sleep 3
  done
  log "no node with description: $1"
  return 1
}

# Changes one preference of the installed app (the app must not be running).
setpref() { # name type value ("" removes the entry)
  adb exec-out run-as "$PKG" cat shared_prefs/weather.xml > /tmp/w.xml
  python3 "$(dirname "$0")/setpref.py" /tmp/w.xml "$1" "$2" "$3"
  adb push /tmp/w.xml /data/local/tmp/weather.xml >/dev/null
  adb shell chmod 644 /data/local/tmp/weather.xml
  adb shell run-as "$PKG" cp /data/local/tmp/weather.xml shared_prefs/weather.xml
}

launch() { # $1 = seconds to wait for the first frame
  adb shell am force-stop "$PKG"
  adb shell am start -n "$ACT" >/dev/null
  for _ in $(seq 1 "$1"); do
    sleep 1
  done
  alive || { log "EMULATOR WENT AWAY after launch"; publish_diag; exit 2; }
}

# Sky preview: SCENE:day|night overrides only the backdrop, so every sky can be shown on one forecast.
sky() { # $1 = file label, $2 = preview value
  setpref sky_preview string "$2"
  log "== sky $1 ($2) =="
  launch 14
  shoot "sky-$1"
}

# Baseline: a stock app must survive and be capturable before we blame Mausam.
log "baseline: opening system Settings"
adb shell am start -a android.settings.SETTINGS >/dev/null
sleep 10
if alive; then
  shoot baseline-settings
  log "baseline ok"
else
  log "BASELINE FAILED: emulator died on a stock app"; publish_diag; exit 2
fi

adb shell am force-stop "$PKG"
seed 0
log "seeded prefs"
launch 40
diag
shoot "01-live-conditions"

sky 02-clear-day CLEAR:day
sky 03-clear-night CLEAR:night
sky 04-partly-cloudy PARTLY_CLOUDY:day
sky 05-cloudy CLOUDY:day
sky 06-fog FOG:day
sky 07-rain RAIN:day
sky 08-thunder-night THUNDER:night
sky 09-snow SNOW:day

# Cards, outlook and the rest of the page on a clear day sky.
setpref sky_preview string CLEAR:day
launch 14
adb shell input swipe 540 1800 540 600 400; sleep 2; shoot "page-1-cards"
adb shell input swipe 540 1800 540 600 400; sleep 2; shoot "page-2-outlook"
adb shell input swipe 540 1800 540 600 400; sleep 2; shoot "page-3-providers"
adb shell input swipe 540 1800 540 600 400; sleep 2; shoot "page-4-local-conditions"
adb shell input swipe 540 1800 540 600 400; sleep 2; shoot "page-5-extended-forecast"
adb shell input swipe 540 1800 540 600 400; sleep 2; shoot "page-6-sources-compared"
adb shell input swipe 540 1800 540 600 400; sleep 2; shoot "page-7-sources-compared-more"
adb shell input keyevent KEYCODE_BACK; sleep 3
shoot "ui-1-dashboard-day"
tap_desc "Appearance and data settings" && sleep 2
shoot "ui-2-settings-dialog"
adb shell input keyevent KEYCODE_BACK; sleep 2
tap_desc "Manage cities" && sleep 2
shoot "ui-3-manage-cities"

# The same screens with the night sky forced.
adb shell am force-stop "$PKG"
setpref appearance int 2
setpref sky_preview string ""
launch 14
adb shell input keyevent KEYCODE_BACK; sleep 3
shoot "ui-4-dashboard-night"
tap_desc "Manage cities" && sleep 2
shoot "ui-5-manage-cities-night"

# Screen recording of the app in use: scrolling, swiping between cities, switching skies.
record_demo() {
  log "== demo recording =="
  adb shell am force-stop "$PKG"
  setpref appearance int 0
  setpref sky_preview string ""
  launch 16
  adb shell rm -f /sdcard/demo.mp4
  "$ADB_BIN" shell screenrecord --size 540x1200 --bit-rate 1800000 --time-limit 62 /sdcard/demo.mp4 </dev/null >/dev/null 2>&1 &
  local rec=$!
  sleep 3
  for _ in 1 2 3; do adb shell input swipe 540 1800 540 700 800; sleep 1.5; done
  for _ in 1 2 3; do adb shell input swipe 540 700 540 1800 800; sleep 1; done
  adb shell input swipe 950 1300 120 1300 350; sleep 5          # next city
  tap_desc "Appearance and data settings" && sleep 2
  tap_desc "Night sky" && sleep 5
  adb shell input swipe 540 1800 540 800 800; sleep 3
  adb shell input swipe 540 800 540 1800 800; sleep 2
  tap_desc "Appearance and data settings" && sleep 2
  tap_desc "Day sky" && sleep 5
  adb shell input swipe 120 1300 950 1300 350; sleep 4          # previous city
  wait "$rec" 2>/dev/null
  sleep 2
  adb pull /sdcard/demo.mp4 "$OUT/demo-run.mp4" >/dev/null 2>&1
  log "recorded demo: $(stat -c %s "$OUT/demo-run.mp4" 2>/dev/null || echo missing) bytes"
  [ -s "$OUT/demo-run.mp4" ] && publish "$OUT/demo-run.mp4"
  publish "$OUT/progress.log"
}
record_demo

# Notification subscriptions: open the screen, send a test, then force the background job.
alerts_demo() {
  log "== alerts demo =="
  adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS
  adb shell am force-stop "$PKG"
  setpref sky_preview string ""
  {
    echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>"
    echo "<map>"
    for id in official severe wind fog rain_start rain_stop commute morning evening weekend aqi uv heat cold humidity golden; do
      echo "  <boolean name=\"on_$id\" value=\"true\" />"
    done
    # Permissive thresholds so something is likely to be due, no quiet hours, generous daily limit.
    for key in p_rain_start_0 p_wind_0 p_aqi_0 p_uv_0 p_heat_0 p_cold_0 p_humidity_0; do echo "  <int name=\"$key\" value=\"0\" />"; done
    echo "  <int name=\"quiet_start\" value=\"0\" />"
    echo "  <int name=\"quiet_end\" value=\"0\" />"
    echo "  <int name=\"daily_limit\" value=\"15\" />"
    echo "</map>"
  } > /tmp/alert_subs.xml
  adb push /tmp/alert_subs.xml /data/local/tmp/alert_subs.xml >/dev/null
  adb shell chmod 644 /data/local/tmp/alert_subs.xml
  adb shell run-as "$PKG" cp /data/local/tmp/alert_subs.xml shared_prefs/alert_subs.xml
  launch 16
  adb shell input keyevent KEYCODE_BACK; sleep 3
  tap_desc "Choose which weather notifications to receive" && sleep 3
  shoot "alerts-1-settings"
  adb shell input swipe 540 1700 540 700 500; sleep 2; shoot "alerts-2-settings-more"
  adb shell input swipe 540 1700 540 700 500; sleep 2; shoot "alerts-3-settings-health"
  adb shell input swipe 540 700 540 1900 500; adb shell input swipe 540 700 540 1900 500; adb shell input swipe 540 700 540 1900 500; sleep 1
  tap_desc "Send a test notification" && sleep 3
  adb shell cmd statusbar expand-notifications; sleep 3
  shoot "alerts-4-test-notification"
  adb shell cmd statusbar collapse; sleep 1
  adb shell cmd jobscheduler run -f "$PKG" 317 >/dev/null 2>&1
  log "forced the background job"
  sleep 50
  adb logcat -d -s Mausam:I | grep 'Alerts checked' | tail -3 | while read -r line; do log "job: $line"; done
  adb shell dumpsys notification --noredact | grep -E "pkg=$PKG|android.title=|android.text=" | tr -d '\r' > "$OUT/alerts-dump.txt"
  log "notifications posted by the app: $(grep -c "pkg=$PKG" "$OUT/alerts-dump.txt")"
  adb shell cmd statusbar expand-notifications; sleep 3
  shoot "alerts-5-notification-shade"
  adb shell cmd statusbar collapse
  publish "$OUT/alerts-dump.txt" "$OUT/progress.log"
}
alerts_demo

publish_diag
log "done"
ls -l "$OUT"
