#!/usr/bin/env bash
# Gathers, straight from an Android project's source, the facts a privacy policy and the Play Data safety
# form must state: permissions, network hosts, storage, sensitive APIs, libraries. Read the output, check
# anything surprising in the code, then write the policy from it. Never write a policy from memory.
# Usage: privacy-facts.sh [project-root]   (default: current directory)
root="${1:-.}"
manifest=$(find "$root" -name AndroidManifest.xml -path '*src/main*' -not -path '*/build/*' | head -1)
src=$(find "$root" -type d \( -path '*src/main/java' -o -path '*src/main/kotlin' \) -not -path '*/build/*')
echo "### Manifest: $manifest"
grep -E 'uses-permission|uses-feature' "$manifest" | sed 's/^[ \t]*/  /'
echo; echo "### Application flags"
grep -o -E 'android:(allowBackup|usesCleartextTraffic|debuggable|networkSecurityConfig|dataExtractionRules|fullBackupContent)="[^"]*"' "$manifest" | sed 's/^/  /'
echo "  (absent allowBackup defaults to true; absent usesCleartextTraffic defaults to true below API 28)"
echo; echo "### Exported components"
grep -E '<(activity|service|receiver|provider)' "$manifest" | grep -o -E 'android:name="[^"]*"|android:exported="[^"]*"' | paste - - 2>/dev/null | sed 's/^/  /'
echo; echo "### Network hosts named in the code (every one is a third party the policy must list)"
grep -rhoE 'https?://[A-Za-z0-9._-]+' $src 2>/dev/null | sort | uniq -c | sort -rn | sed 's/^/  /'
echo; echo "### Libraries (none means no third-party SDKs, so no hidden analytics or ads)"
find "$root" -name 'build.gradle' -o -name 'build.gradle.kts' | grep -v '/build/' | while read -r g; do
  echo "  $g:"; grep -E '^\s*(implementation|api|compileOnly|kapt|ksp|annotationProcessor)[ (]' "$g" | sed 's/^/    /' || true
done
echo; echo "### Local storage"
grep -rhoE 'getSharedPreferences\("[^"]+"' $src 2>/dev/null | sort -u | sed 's/^/  /'
grep -rhoE '(STORE|PREFS?|PREFERENCES?)[A-Za-z_]* *= *"[^"]+"' $src 2>/dev/null | sort -u | sed 's/^/  (named by a constant) /'
grep -rlE 'SQLiteOpenHelper|openOrCreateDatabase|Room\.databaseBuilder' $src 2>/dev/null | sed 's/^/  database code: /'
grep -rlE 'openFileOutput|getFilesDir|getExternalFilesDir|getCacheDir' $src 2>/dev/null | sed 's/^/  files code: /'
echo; echo "### Sensitive APIs (each needs a sentence in the policy and a Data safety answer)"
for pat in 'LocationManager|FusedLocation|getLastKnownLocation|requestLocationUpdates' 'WebView|setJavaScriptEnabled' 'TextToSpeech' \
           'ContactsContract|READ_CONTACTS' 'CameraX|android.hardware.camera|MediaStore\.ACTION_IMAGE' 'AudioRecord|MediaRecorder' \
           'AdvertisingIdClient|AdView|MobileAds' 'FirebaseAnalytics|Crashlytics|Sentry|Amplitude|Mixpanel|AppsFlyer' \
           'AccountManager|GoogleSignIn|FirebaseAuth' 'ClipboardManager' 'TelephonyManager|getDeviceId|ANDROID_ID'; do
  hit=$(grep -rlE "$pat" $src 2>/dev/null | head -3 | tr '\n' ' ')
  [ -n "$hit" ] && echo "  [$pat]  $hit"
done
echo "  (a line above means the API is used; no line means it is not)"
echo; echo "### Background work"
grep -rlE 'JobScheduler|WorkManager|AlarmManager|BroadcastReceiver|BOOT_COMPLETED|startForegroundService' $src 2>/dev/null | sed 's/^/  /'
