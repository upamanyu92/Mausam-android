#!/usr/bin/env bash
# Installs the debug APK on a running emulator, seeds saved cities, and captures
# screenshots of the dashboard, forecast and dialogs in both themes.
# Usage: screenshots.sh <apk> <output-dir>
set -uo pipefail
APK="$1"; OUT="$2"
PKG=com.fiveskies.weather.glass
ACT="$PKG/com.fiveskies.weather.MainActivity"
mkdir -p "$OUT"

adb install -r "$APK" || { echo "install failed" >&2; exit 1; }

seed() { # $1 = appearance preference: 1 = light (Paper), 2 = dark (Noir)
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

shoot() { adb exec-out screencap -p > "$OUT/$1.png"; echo "captured $1"; }

# Taps the first UI node whose content-description contains $1.
tap_desc() {
  local xy
  for _ in 1 2 3 4 5 6; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    xy=$(python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    tree = ET.parse('/tmp/ui.xml')
except Exception:
    sys.exit(0)
for node in tree.iter('node'):
    if sys.argv[1] in (node.get('content-desc') or ''):
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', node.get('bounds')))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)
    if [ -n "$xy" ]; then adb shell input tap $xy; return 0; fi
    sleep 3
  done
  echo "no node with description: $1" >&2
  return 1
}

run_theme() { # $1 = file prefix, $2 = appearance value
  adb shell am force-stop "$PKG"
  seed "$2"
  adb shell am start -n "$ACT" >/dev/null
  sleep 35
  shoot "$1-1-dashboard"
  tap_desc "Open forecast for Mumbai" && sleep 30
  shoot "$1-2-forecast"
  adb shell input swipe 540 1800 540 600 400; sleep 2; shoot "$1-3-forecast-hourly"
  adb shell input swipe 540 1800 540 600 400; sleep 2; shoot "$1-4-forecast-daily"
  adb shell input swipe 540 1800 540 600 400; sleep 2; shoot "$1-5-forecast-more"
  adb shell input keyevent KEYCODE_BACK; sleep 3
  tap_desc "Appearance and data settings" && sleep 2
  shoot "$1-6-settings-dialog"
  adb shell input keyevent KEYCODE_BACK; sleep 2
  tap_desc "Manage cities" && sleep 2
  shoot "$1-7-manage-cities"
}

run_theme noir 2
run_theme paper 1
adb logcat -d -s AndroidRuntime:E Mausam:W '*:F' > "$OUT/logcat.txt" 2>&1 || true
ls -l "$OUT"
