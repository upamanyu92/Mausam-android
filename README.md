# Mausam

Mausam is a native Android weather dashboard. It opens to the current location when Android can provide an approximate fix. Select **Manage** on the overview to add, replace, or remove saved cities. There is no fixed cap on saved cities. City and town search works offline and supports alternate names where the directory provides them. State and district names distinguish places with the same name.

The app requires Android 8.0 or later and internet access for weather. Mausam uses the selected city’s coordinates or place identifier. Approximate location is optional and requested only for foreground use. The app rounds the location before querying weather providers and keeps current-location results in memory. Saved cities are available if access is declined or the device cannot supply a fix. Optional feeds accept personal provider keys.

## Sky theme

The whole screen is a sky that follows the weather. Sunny, partly cloudy, cloudy, fog, rain, thunderstorm and snow each have their own deep, saturated gradient, with a night version of every one. Daylight skies carry a sun glow and soft lens bokeh, and clear nights show a moon and stars. Cards, pills and dialogs are frosted glass tinted by the sky behind them, selected controls are white pills, and each city page opens with a centered name, a large thin temperature and the day's high and low.

Use the sun button for **Follow conditions** (the sky matches the city's weather and daylight), **Day sky** or **Night sky**. The dashboard follows the device's light or dark setting.

Mausam updates Mausam Desk and Five Skies Glass in place and keeps its saved cities and preferences.

## Animated weather scenes

Each city card shows an animated scene based on recent reported conditions from 1Weather, wttr.in or connected weather feeds, with a MET Norway forecast fallback. The scenes cover clear days and nights, partly cloudy skies, overcast, fog, drizzle, rain, showers, sleet, ice, snow, and thunderstorms. Android's animation setting is respected and off-screen scenes stop requesting frames.

## One-page dashboard

Mausam displays one city forecast at a time. Swipe left or right across a card or use the previous and next arrows. Scroll within the selected city for its forecast details. The **Cities** button opens a list so you can jump to any saved forecast. Each card displays temperature, rain prediction, the latest reported precipitation, wind speed and direction, and applicable official alerts. Rain prediction uses 1Weather’s next hourly precipitation probability when available, followed by wttr.in’s current three-hour rain probability and MET Norway’s expected one-hour rainfall amount. The latest precipitation is the provider's reported value with its observation time in IST. An unavailable observation stays blank. Weather refreshes in the foreground, subject to provider caching.

The extended forecast sits inside the Local conditions section, always visible. It contains the MET Norway hourly and seven-day forecast, feels-like temperature, humidity, pressure, dew point, cloud and fog coverage, clear-sky UV, sunrise, and sunset. Supplemental visibility, gusts, rain chance, and UV appear when available from wttr.in.

## City forecast

Tap a city in the **Cities** list to open its forecast. The hourly strip scrolls on its own, and the city page indicator shows where you are in the saved list. Use **Cities** or the Android back button to return to the dashboard. The hero displays conditions, current temperature or forecast fallback, and the day's available low and high. **Radar** opens recent RainViewer frames for that city.

The hourly strip covers the available model hours within 24 hours in IST. Each hour shows temperature, rain and wind together, and a summary line says when rain is likely and when the wind peaks. Wet hours are highlighted. Rain chances are shown when 1Weather supplies a recent value for that forecast time. The remaining hours display the available MET Norway precipitation amount in millimetres. Sunrise and sunset are inserted when their times are available within the strip. The daily outlook shows up to ten model days on a shared temperature scale with a marker for today's current reading. Available ranges can cover only the remaining forecast hours.

## Weather brief

Every open city forecast shows a short weather brief. Mausam sends recent displayed conditions, temperature, forecast precipitation and wind to the [NIM Gateway](https://github.com/upamanyu92/NIM_GATEWAY) (`https://nim-gateway.onrender.com`), which forwards them to NVIDIA Nemotron 3.5 Lightning 30B A3B. Requests omit coordinates, city names, news headlines and personal details. The app runs at most one AI request at a time, limits refreshes per city, and reuses successful briefs for up to 30 minutes while the weather inputs match. It shows a brief composed from the readings when AI is unavailable or is still generating. Official alerts remain in their own section.

The APK contains no key of any kind. Mausam never holds an NVIDIA key, because the gateway keeps it on its server. To turn the AI brief on, open the sun button, choose **AI weather brief** and paste the client key for your gateway. It is sent as `X-API-Key`, stored only in this app's private storage on your device, and checked against the gateway when you save it. Clear the field to remove it. Builds, releases and the repository never contain it. Without a key the app shows a brief composed from the readings and never contacts the gateway. The gateway runs on a free Render instance that sleeps when idle, so once a key is saved the app wakes it with the public `/v1/health` check when it opens and shows the readings-based brief until the AI one arrives. The gateway's errors are handled by code: a rate limit waits for `Retry-After`, a bad key or unconfigured gateway waits 30 minutes, and other failures retry in a minute.

## Local news

The Local news panel shows up to four headlines from the last seven days for the open city. It uses the India edition of Google News, matches the city name in the headline, and shows the publisher and publication time in IST. Tap a headline to open the article in the browser. News lookups send the city and region names and load only for the forecast you open.

## Weather providers

Each city card automatically checks 1Weather for local conditions and precipitation rate, the Plume Labs city report for Plume AQI and PM2.5, and RainViewer for the latest radar echo at the city centre. The 1Weather and Plume integrations use their public city reports and validate the requested coordinates or GeoNames ID. Page changes or unlisted places can make a report unavailable. RainViewer’s coverage mask distinguishes missing coverage from a clear radar pixel. Each result shows the provider’s report or frame time in IST. Cached reports survive reopening, with an earlier-report label for old readings.

Open **Weather providers** to compare reports and view a provider inside the city card. Windy.com and Windy.app use their published coordinate-based embeds. The Weather Channel, AccuWeather, 1Weather, Weawow, Yahoo Weather, Zoom Earth, Weather Underground, Plume Labs and IQAir offer inline provider pages subject to regional coverage, WebView compatibility and provider access controls. Some locations require selecting the city on the provider page. RainViewer also has an inline loop of up to five recent radar frames. CARROT’s app and widgets are accessible through its external shortcut.

**Connect** accepts an individual key for The Weather Company current conditions, AccuWeather Core Weather, MyRadar forecasts, Weather Underground-compatible PWS data, or IQAir AirVisual. Each key applies to all saved cities. Clearing it removes the associated cached readings. Personal keys are stored in app-private preferences with backups disabled. Each connected row reports the provider’s time or an access/coverage error. Weather Underground and IQAir identify the reporting station or nearest reporting city. The Plume AQI and IQAir US AQI are separate index scales.

The city card’s background responds to sky condition, wind, precipitation and available PM2.5. Current observations drive the scene when available. Forecast fallback, older reports and unknown values are identified on screen. The app honours Android’s reduced-motion setting. Radar frames and city-centre echo values use [RainViewer](https://www.rainviewer.com/api.html) for personal use.

## Official alerts

The dashboard reads the [NDMA SACHET public alert feed](https://sachet.ndma.gov.in/CapFeed). City matches are based on whether the saved location's coordinates fall within the published alert polygon or circle. Alerts display their issuing agency and expiry in IST. The list may be partial, and coverage depends on the available feed and geographic boundaries. Feed failures and missing matches are shown separately. The dashboard links to the [IMD cyclone outlook](https://rsmcnewdelhi.imd.gov.in/) for basin-scale updates.

## Data attribution

Forecast and solar times are adapted from [MET Norway](https://api.met.no/), licensed under [CC BY 4.0](https://api.met.no/license_data.html). Mausam computes temperature ranges in India Standard Time, converts wind speed to km/h, and maps weather symbols to its icons. A range marked “remaining” covers the available hours of that day.

Additional weather from [wttr.in](https://wttr.in/). The city directory uses the [GeoNames India export](https://download.geonames.org/export/dump/IN.zip) with GeoNames administrative names, licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The bundled directory indexes 547,298 listed populated places. Disused and historical entries and sections of larger populated areas were filtered out. The directory is a snapshot and coverage follows GeoNames. For an updated snapshot, run `tools/build_city_catalog.py` with the India archive, the GeoNames admin1 and admin2 name tables, and the asset output path.

## Build

Open this folder in Android Studio, install Android SDK Platform 36 if prompted, sync the project and run the app. From the command line, use JDK 17 with Gradle 8.13 and run `gradle :app:assembleDebug`. The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

Every push to `main` and every pull request builds the debug APK in GitHub Actions (`.github/workflows/android.yml`); download it from the run's artifacts.

Before broader distribution, add a support contact to the app's User-Agent in `AppInfo.java` and review the [MET Weather API terms](https://docs.api.met.no/doc/TermsOfService.html).

## Mausam 2.4 · Planning and appearance

Use the sun button above the city card or city list for Follow conditions, Day sky or Night sky. It also controls low-data mode and the brief language. Low-data mode keeps saved-city forecasts and download times available on device, suppresses automatic provider, news and AI requests, and turns off radar views and animated scenery. Forecast and official-alert refreshes continue when possible. Personal watches remain enabled.

The city card ranks upcoming one-hour windows for walks, commutes, and events. It uses temperature, precipitation, wind and activity preferences, and identifies missing hourly coverage. Forecast revisions compare matching timestamps in the current and previously viewed MET Norway forecasts. The trip tool compares departure and arrival at user-selected local dates and times. All planning times use IST.

Personal watches support recurring daily windows, including overnight, and thresholds for hourly rain, wind or observed Plume AQI. Event watches cover a named venue within the selected forecast city with a start, end and rain or wind threshold. The local Android scheduler checks watches approximately hourly when connected, subject to system scheduling and notification permission. A matching rule sends at most one notification per day. Event forecasts appear as hourly coverage becomes available.

Local news can be filtered to weather-impact headlines. Select English, Hindi or Odia for generated and fallback weather briefs. Listen uses the device's matching speech voice. Select cities in Household digest to preview and share a weather card using the Android share sheet. Very large digests share as text.

## Colour theme

Sky gradients, glass tints and text colours are defined in `SkyTheme.java`; `SkyBackdrop.java` paints the sky and `GlassSurface.java` draws the frosted surfaces, reading the current sky at draw time. `res/values/colors.xml` only holds window defaults. Text colours are the same in every sky, and every gradient is kept deep enough that text meets WCAG AA contrast (4.5:1) over the gradient, the glass cards, the pills and the dialogs, in all seven skies by day and night. Weather illustrations (scenes, icons, radar) keep their own artwork colours.

## Screenshots

Pushing a `release/*` branch also installs the debug APK on an Android emulator in CI and captures the live forecast, every sky, the dashboard and the dialogs. They are attached to the `ui-preview` release. For this, the app reads an optional `sky_preview` preference such as `RAIN:night`, which only overrides the backdrop.

## Releases

Every commit pushed to `main` builds the debug APK in GitHub Actions and publishes it as its own release, tagged `v<versionName>-build.<run number>` (for example `v2.7-build.35`), with the commit message as the release notes. The newest one is marked **Latest**. Put `[skip release]` in a commit message to build without publishing.

All builds are signed with the debug key in `app/debug.keystore`, so each release installs over the previous one without uninstalling. The key is public and only for debug builds. Google Play uploads need a separate private upload key. `versionCode` rises with the CI run number. Releases are not pruned automatically, and each one holds a roughly 21 MB APK, so delete old ones from the Releases page when you no longer need them.

## Notifications

Open **Notifications** on the dashboard (or from the sun button) and switch on only what you want. Nothing is sent until you do, and **Recommended** turns on a sensible starter set.

| Group | You can subscribe to |
| --- | --- |
| Safety and severe weather | Official NDMA and IMD alerts, thunderstorm within 3 hours, strong wind, fog |
| Rain and travel | Rain starting soon, rain easing, weekday commute weather (morning and evening windows) |
| Daily briefs | Morning brief, tomorrow heads-up (only when notably different), Friday weekend outlook |
| Health and air | Air quality (Plume AQI), high UV, heat, cold and frost, muggy night |
| Little extras | Golden hour before sunset |

Each subscription has its own options, such as the time of day, the wind speed, the AQI level or the temperature that triggers it. Under **Delivery** you choose which saved cities to hear about, quiet hours and a daily limit. Official alerts and imminent thunderstorms ignore quiet hours and the limit. **Send a test notification** checks that permission and channels work. Each group is also its own Android notification channel, so it can be muted from Android settings.

How it works: one background job runs about every 30 minutes and uses your saved cities only. It never uses your current location. It reuses cached MET Norway forecasts until they expire, so it stays light on data and battery. Every alert fires once per event, so a rain warning is not repeated at each check, and briefs for several cities arrive as one notification. Rain timing is hourly, taken from the MET Norway forecast, so an alert says "in about 40 min" or "around 6:00 PM", not to the minute. Pollen is not offered because no pollen data source is connected.

## Why temperatures can differ from other apps

Mausam shows the latest real reading it can find (1Weather, then wttr.in) and says which one and when. Where there is none it uses the MET Norway forecast, interpolated to the current minute. Weather apps disagree by a degree or two because they use different stations or models, measure at different times and round differently. Within Mausam the hourly strip starts from the latest reading and eases back to the MET forecast over eight hours, and today's high and low always include the current temperature, so one screen does not show two different "now" values.

## Sources compared

Local conditions shows a **Sources compared** table: for each parameter it lines up what every source reported, instead of picking one. The columns are MET Norway (forecast model), wttr.in and 1Weather (live readings), Open-Meteo (an independent model, including CAMS air quality) and Plume Labs (air quality). Parameters are temperature, feels like, humidity, dew point, wind, gusts, wind direction, pressure, cloud cover, rain now, rain chance, UV, visibility and air quality. A value that is the odd one out of three or more sources is shown in amber, and a line at the top says how many readings agree. Sources with no recent reading are left as a dash. The sky description and reading time of each source are listed underneath.

Air quality is shown on several scales, because apps use different ones. PM2.5 is compared directly, Open-Meteo reports a US AQI, and values marked ≈ are worked out from PM2.5 to the US AQI (EPA 2024 breakpoints) and the Indian CPCB scale. They are approximations, because the official indices also weigh other pollutants. When three or more sources report a temperature, the headline is their median and the line under it names any source that differs, so one stale or distant reading cannot skew it. Otherwise the headline uses the newest live reading. The last Open-Meteo reading is kept across restarts.

Weather and air-quality data from [Open-Meteo.com](https://open-meteo.com/), licensed [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Open-Meteo's free service is for non-commercial use, so a commercial release needs one of its paid plans.

## Signed release bundle for Google Play

Every commit to `main` also builds a release bundle and a release APK signed with the private upload key, and attaches them to the release beside the debug APK: `Mausam-<tag>-release.aab` (for the Play Console) and `Mausam-<tag>-release.apk` (the same build, signed with the upload key). The signing key never lives in the repository. CI reads four repository secrets:

| Secret | Holds |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | the keystore file, base64-encoded |
| `ANDROID_KEYSTORE_PASSWORD` | the keystore password |
| `ANDROID_KEY_ALIAS` | the key alias inside the keystore |
| `ANDROID_KEY_PASSWORD` | the key password (for a PKCS12 keystore this is normally the keystore password) |

CI decodes the keystore to a temporary file, checks that it opens and contains the alias, builds with `gradle :app:bundleRelease :app:assembleRelease`, verifies both signatures and that they come from the same certificate, and states the result and the certificate's SHA-256 fingerprint in the release notes. If a secret is missing or wrong, the release notes say which part failed and the debug APK is still published. Pull requests from forks have no access to the secrets, so they build unsigned. Locally, set `ANDROID_KEYSTORE_PATH` and the three other values as environment variables or Gradle properties to sign a release build.

The release APK is signed with a different key from the debug APKs, so it cannot update a debug install in place: uninstall the debug build first. Google Play with Play App Signing keeps this key as the upload key and re-signs for users. `versionCode` rises with each CI run, which Play requires.

## Website and privacy policy

The project website and the privacy policy are static pages in `docs/`, published with GitHub Pages:

- Website: https://upamanyu92.github.io/Mausam-android/
- Privacy policy: https://upamanyu92.github.io/Mausam-android/privacy.html (use this URL in the Play Console)

Edit `docs/privacy.html` whenever the app's data practices change: a new service the app contacts, a new permission, or new data it stores. Update the "Last updated" date at the top. Changes under `docs/` do not trigger an app build or release.

### If the Play Console says the bundle is signed with the wrong key

Play accepts a bundle only if it is signed with the upload key registered for the app. The release notes of every build state the SHA-1 of the certificate it was signed with and whether it matches `PLAY_UPLOAD_SHA1` in `.github/workflows/android.yml`, which holds the fingerprint Play expects. There are two ways to fix a mismatch:

1. **Use the registered key.** Find the keystore whose SHA-1 matches, with `keytool -list -v -keystore your.jks`, and put it in the four signing secrets (`base64 -w0 your.jks` for `ANDROID_KEYSTORE_BASE64` on Linux).
2. **Reset the upload key.** In the Play Console open the app, then Test and release, Setup, App signing, and choose *Request upload key reset*. Give it the `…-upload-certificate.pem` attached to the latest release. That file is the public certificate only. After Google approves it, update `PLAY_UPLOAD_SHA1` here to the new fingerprint.

## Release playbook (agent skill)

`.claude/skills/android-app-to-play-store/` is a playbook for taking this app, or another native Android app, from a commit to the Play Store: verifying UI with the CI emulator, per-commit releases, signing the bundle, the privacy policy and website, the Play Console steps, and a list of every problem hit along the way. Claude Code loads it automatically in this repository. To use it in other projects, copy the folder to `~/.claude/skills/`.
