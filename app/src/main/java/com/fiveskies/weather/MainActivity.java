package com.fiveskies.weather;

import static com.fiveskies.weather.GlassSurface.Tone.ACTIVE;
import static com.fiveskies.weather.GlassSurface.Tone.DIALOG;
import static com.fiveskies.weather.GlassSurface.Tone.FROST;
import static com.fiveskies.weather.GlassSurface.Tone.HERO;
import static com.fiveskies.weather.GlassSurface.Tone.INSET;
import static com.fiveskies.weather.GlassSurface.Tone.PLUNK;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.EnumMap;
import com.fiveskies.weather.WeatherProviders.Link;
import com.fiveskies.weather.ProviderReadings.Reading;
import java.util.Locale;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    // Text colours are identical in every sky; see SkyTheme.
    private static final int INK = SkyTheme.ON_ACTIVE, DIVIDER = SkyTheme.DIVIDER, TEXT = SkyTheme.TEXT,
        MUTED = SkyTheme.MUTED, ACCENT = SkyTheme.ACCENT, AMBER = SkyTheme.AMBER, CYAN = SkyTheme.CYAN,
        RIPPLE = SkyTheme.RIPPLE;
    /** The sky currently painted behind the app. Glass surfaces read it at draw time. */
    private SkyTheme sky = SkyTheme.of(WeatherSceneKind.CLEAR, false);
    /** 0 = follow conditions, 1 = always day sky, 2 = always night sky. */
    private int appearance;
    /** Optional sky override for screenshots, from the "sky_preview" preference, e.g. RAIN:night. */
    private WeatherSceneKind previewKind;
    private boolean previewNight;
    private static final ZoneId IST = Weather.IST;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH);
    private static final long RETRY_INTERVAL_MS = 60 * 1000;

    // The first slots keep the identifiers used by older installs.
    private static final int CURRENT_LOCATION = Weather.cities().length;
    private final java.util.ArrayList<CitySlot> cities = new java.util.ArrayList<>();
    private final ExecutorService workers = Executors.newFixedThreadPool(5);
    private final ExecutorService searches = Executors.newSingleThreadExecutor();
    private final ExecutorService supplements = Executors.newFixedThreadPool(2);
    private final ExecutorService briefWorker = Executors.newSingleThreadExecutor();
    private boolean briefInFlight;
    private long briefRetryAfter;
    private final ExecutorService newsWorker = Executors.newFixedThreadPool(2);
    private final ExecutorService alertWorker = Executors.newSingleThreadExecutor();
    private final ExecutorService providerWorkers = Executors.newFixedThreadPool(5);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private DisasterAlerts alertFeed;
    private boolean alertLoading, alertFailed;
    private long lastAlertAttempt;
    private ProviderPanel panel;
    private final Runnable paintReports = () -> { if (!isDestroyed() && !isFinishing()) render(true); };

    private static final class CitySlot {
        Weather.City city;
        Weather forecast;
        AdditionalWeather extra;
        OpenMeteo meteo;
        Future<?> request, extraRequest, newsRequest, meteoRequest;
        long meteoAttempt;
        long newsAttempt, briefAttempt, briefAt;
        String briefText, briefFingerprint;
        boolean newsError;
        List<LocalNews.Bulletin> bulletins;
        long extraAttempt;
        boolean error, providersExpanded;
        String changeVersion, changeResult;
        boolean impacts;
        final EnumMap<Link, SourceState> sources = new EnumMap<>(Link.class);
    }

    private static final class SourceState {
        Reading data;
        String issue;
        long attempted;
        boolean loading;
    }
    private final Runnable liveRefresh = new Runnable() {
        @Override public void run() {
            findCurrentLocation(false);
            refresh(false);
            ui.postDelayed(this, 5 * 60_000L);
        }
    };
    private boolean fahrenheit;
    private int focusedCity = -1, slideDirection;
    private CitySwipeLayout pager;
    private boolean deferredRender;
    private int pending;
    private long lastAttempt;
    private LinearLayout root;
    private ScrollView scroll;
    private TextView refreshButton;

    @Override public void onCreate(Bundle savedInstanceState) {
        prefs=getSharedPreferences("weather",MODE_PRIVATE);
        appearance=prefs.getInt("appearance",0);
        readSkyPreview();
        WeatherWatches.schedule(this);
        language=prefs.getString("brief_language","en");lowData=prefs.getBoolean("low_data",false);
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        prefs = getSharedPreferences("weather", MODE_PRIVATE);
        panel = new ProviderPanel(this);
        boolean migrateLegacyCities = !prefs.contains("slot_count") && !prefs.getAll().isEmpty();
        Weather.City[] legacyDefaults = Weather.cities();
        int count = Math.max(CURRENT_LOCATION + 1, prefs.getInt("slot_count", 0));
        SharedPreferences.Editor migration = prefs.edit().putInt("slot_count", count);
        for (int i = 0; i < count; i++) {
            CitySlot slot = new CitySlot();
            cities.add(slot);
            if (i == CURRENT_LOCATION) continue;
            if (migrateLegacyCities && i < legacyDefaults.length) {
                slot.city = legacyDefaults[i];
            }
            String savedCity = prefs.getString("city_" + i, null);
            if ("".equals(savedCity)) cities.get(i).city = null;
            else if (savedCity != null) {
                try {
                    cities.get(i).city = Weather.City.fromJson(savedCity);
                } catch (JSONException ignored) {
                    prefs.edit().remove("city_" + i).apply();
                }
            }
            if (slot.city != null && savedCity == null) {
                try { migration.putString("city_" + i, slot.city.toJson().toString()); }
                catch (JSONException ignored) { }
            }
            if (cities.get(i).city == null) continue;
            for (Link link : Link.values()) {
                String saved = prefs.getString(reportKey(i,link), null);
                if (saved == null) continue;
                try {
                    JSONObject entry = new JSONObject(saved);
                    if (entry.getDouble("lat") != cities.get(i).city.latitude || entry.getDouble("lon") != cities.get(i).city.longitude) continue;
                    SourceState state = new SourceState();
                    state.data = Reading.fromJson(entry);
                    state.attempted = Math.min(System.currentTimeMillis(),entry.optLong("fetched"));
                    cities.get(i).sources.put(link,state);
                } catch (Exception ignored) { prefs.edit().remove(reportKey(i,link)).apply(); }
            }
            String savedMeteo = prefs.getString("om_" + i, null);
            if (savedMeteo != null) {
                try { cities.get(i).meteo = OpenMeteo.fromJson(new JSONObject(savedMeteo)); }
                catch (Exception ignored) { prefs.edit().remove("om_" + i).apply(); }
            }
            String cached = prefs.getString("met_forecast_" + i, null);
            if (cached == null) continue;
            try {
                cities.get(i).forecast = new Weather(cached, prefs.getLong("met_saved_" + i, 0),
                    prefs.getLong("met_refresh_" + i, 0), Instant.now());
            } catch (Exception ignored) {
                prefs.edit().remove("met_forecast_" + i).remove("met_saved_" + i)
                    .remove("met_refresh_" + i).apply();
            }
        }
        migration.apply();
        fahrenheit = prefs.getBoolean("fahrenheit", false);
        root = column();
        setSky(WeatherSceneKind.CLEAR, !deviceNight());
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        setContentView(root);
        root.requestApplyInsets();
        if (savedInstanceState != null) {
            int restored = savedInstanceState.getInt("forecast_city", -1);
            if (restored >= 0 && restored < cities.size() && cities.get(restored).city != null) {
                focusedCity = restored;
                defaultToLocation = false;
            }
        } else {
            List<Integer> pages = forecastPages();
            if (!pages.isEmpty()) focusedCity = pages.get(0);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (!lowData) supplements.execute(() -> { if (WeatherBrief.configured(this)) WeatherBrief.warmUp(); });
        if (!hasLocationPermission() && cities.get(CURRENT_LOCATION).city != null) {
            if (focusedCity == CURRENT_LOCATION) focusedCity = -1;
            changeCity(CURRENT_LOCATION, null);
        }
        if (pending == 0 && System.currentTimeMillis() - lastAttempt >= RETRY_INTERVAL_MS) refresh(false);
        else render(true);
        ui.postDelayed(liveRefresh, 5 * 60_000L);
        findCurrentLocation(openAfterPermission && hasLocationPermission());
        if (hasLocationPermission()) openAfterPermission = false;
    }

    @Override protected void onPause() {
        foreground = false;
        if (locating) lastLocationAttempt = 0;
        cancelLocation();
        ui.removeCallbacks(liveRefresh);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if(speech!=null)speech.shutdown();
        panel.close();
        providerWorkers.shutdownNow();
        workers.shutdownNow();
        searches.shutdownNow();
        supplements.shutdownNow();
        alertWorker.shutdownNow();
        newsWorker.shutdownNow();
        briefWorker.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private static final int LOCATION_PERMISSION = 101;
    private android.location.LocationListener locationListener;
    private boolean locating, defaultToLocation = true, foreground, openAfterPermission;
    private int locationGeneration;
    private long lastLocationAttempt;
    private String locationStatus = "Use current location";
    private final Runnable locationTimeout = () -> {
        cancelLocation();
        locationStatus = "Location unavailable · Retry";
        render(true);
    };

    private boolean hasLocationPermission() {
        return checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
            == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void findCurrentLocation(boolean manual) {
        if (!hasLocationPermission()) {
            if (manual || !prefs.getBoolean("asked_location", false)) {
                openAfterPermission = manual;
                prefs.edit().putBoolean("asked_location", true).apply();
                requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_PERMISSION);
            }
            return;
        }
        if (locating || (!manual && System.currentTimeMillis() - lastLocationAttempt < 300_000)) return;
        lastLocationAttempt = System.currentTimeMillis();
        android.location.LocationManager manager = getSystemService(android.location.LocationManager.class);
        if (manager == null) return;
        locating = true;
        locationStatus = "Finding current location…";
        android.location.Location latest = null;
        for (String provider : manager.getProviders(true)) {
            try {
                android.location.Location cached = manager.getLastKnownLocation(provider);
                if (cached != null && (latest == null || cached.getElapsedRealtimeNanos() > latest.getElapsedRealtimeNanos())) {
                    latest = cached;
                }
            } catch (SecurityException | IllegalArgumentException ignored) { }
        }
        if (latest != null && android.os.SystemClock.elapsedRealtimeNanos() - latest.getElapsedRealtimeNanos()
                < java.util.concurrent.TimeUnit.MINUTES.toNanos(5)) {
            acceptLocation(latest, manual);
            return;
        }
        locationListener = new android.location.LocationListener() {
            @Override public void onLocationChanged(android.location.Location location) {
                if (locationListener == this) acceptLocation(location, manual);
            }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { }
        };
        boolean watching = false;
        for (String provider : manager.getProviders(true)) {
            try {
                manager.requestLocationUpdates(provider, 0, 0, locationListener, Looper.getMainLooper());
                watching = true;
            } catch (SecurityException | IllegalArgumentException ignored) { }
        }
        if (watching) {
            ui.postDelayed(locationTimeout, 16_000);
            render(true);
        } else {
            locationTimeout.run();
        }
    }

    private void cancelLocation() {
        ui.removeCallbacks(locationTimeout);
        locationGeneration++;
        locating = false;
        if (locationListener != null) {
            android.location.LocationManager manager = getSystemService(android.location.LocationManager.class);
            try { if (manager != null) manager.removeUpdates(locationListener); }
            catch (SecurityException ignored) { }
            locationListener = null;
        }
    }

    private void acceptLocation(android.location.Location location, boolean manual) {
        cancelLocation();
        locating = true;
        int generation = locationGeneration;
        double latitude = Math.round(location.getLatitude() * 100) / 100d;
        double longitude = Math.round(location.getLongitude() * 100) / 100d;
        searches.execute(() -> {
            Weather.City place;
            try { place = CityCatalog.nearest(this, latitude, longitude); }
            catch (Exception ignored) { place = null; }
            Weather.City matched = place;
            ui.post(() -> {
                if (!foreground || generation != locationGeneration || !hasLocationPermission()) return;
                locating = false;
                Weather.City previous = cities.get(CURRENT_LOCATION).city;
                if (manual || defaultToLocation) {
                    focusedCity = CURRENT_LOCATION;
                    defaultToLocation = false;
                }
                if (previous != null && previous.latitude == latitude && previous.longitude == longitude) {
                    render(true);
                    return;
                }
                Weather.City city = matched == null
                    ? new Weather.City("Nearby weather", "Approximate location", latitude, longitude)
                    : new Weather.City(matched.name, matched.region, matched.district, latitude, longitude, matched.placeId);
                changeCity(CURRENT_LOCATION, city);
            });
        });
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if(code==302){if(results.length==0 || results[0]!=0)message("Allow notifications in Android settings to receive alerts.");return;}
        if(code==301){if(results.length==0 || results[0]!=0)message("Watch saved. Enable notifications in Android settings to receive it.");return;}
        if (code != LOCATION_PERMISSION) return;
        if (hasLocationPermission()) {
            if (foreground) {
                findCurrentLocation(openAfterPermission);
                openAfterPermission = false;
            }
        } else {
            openAfterPermission = false;
            locationStatus = "Use current location";
            render(true);
        }
    }

    private void refresh(boolean manual) {
        if (manual && hasLocationPermission()) findCurrentLocation(false);
        refreshSlot(CURRENT_LOCATION);
        loadExtra(CURRENT_LOCATION);
        loadMeteo(CURRENT_LOCATION);
        loadReports(CURRENT_LOCATION, manual);
        lastAttempt = System.currentTimeMillis();
        for (int i = 0; i < cities.size(); i++) {
            if (i == CURRENT_LOCATION) continue;
            refreshSlot(i);
            loadExtra(i);
            loadMeteo(i);
            loadReports(i, manual);
        }
        loadAlerts();
        render(true);
        if (manual && pending == 0 && cityCount() > 0) {
            android.widget.Toast.makeText(this, "Showing the latest downloaded forecasts",
                android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshSlot(int index) {
        Weather.City city = cities.get(index).city;
        if (city == null || cities.get(index).request != null) return;
        Weather previous = cities.get(index).forecast;
        long now = System.currentTimeMillis();
        if (previous != null && now < previous.refreshAt) {
            try {
                cities.get(index).forecast = new Weather(previous.payload, previous.savedAt, previous.refreshAt,
                    Instant.ofEpochMilli(now));
                return;
            } catch (Exception error) {
                android.util.Log.w("Mausam", "Unable to read saved forecast", error);
            }
        }
        pending++;
        cities.get(index).request = workers.submit(() -> {
            Weather result = null;
            try {
                result = Weather.fetch(city, previous);
            } catch (Exception error) {
                android.util.Log.w("Mausam", "Weather request failed for " + city.name, error);
            }
            Weather forecast = result;
            runOnUiThread(() -> finishRefresh(index, city, forecast));
        });
    }

    private void finishRefresh(int index, Weather.City city, Weather forecast) {
        if (isDestroyed() || isFinishing() || cities.get(index).city != city) return;
        cities.get(index).request = null;
        cities.get(index).error = forecast == null;
        if (forecast != null) {
            cities.get(index).forecast = forecast;
            if (index != CURRENT_LOCATION) {
                prefs.edit().putString("met_forecast_" + index, forecast.payload)
                    .putLong("met_saved_" + index, forecast.savedAt)
                    .putLong("met_refresh_" + index, forecast.refreshAt).apply();
            }
        }
        pending--;
        ui.removeCallbacks(paintReports);
        ui.postDelayed(paintReports, 180);
    }

    private int cityCount() {
        int count = 0;
        for (int i = 0; i < cities.size(); i++) if (i != CURRENT_LOCATION && cities.get(i).city != null) count++;
        return count;
    }

    private void changeCity(int index, Weather.City city) {
        boolean adding = index == cities.size();
        SharedPreferences.Editor editor = prefs.edit();
        try {
            if (index != CURRENT_LOCATION) editor.putString("city_" + index, city == null ? "" : city.toJson().toString());
        } catch (JSONException error) {
            android.widget.Toast.makeText(this, "Unable to save this city", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        if (adding) {
            cities.add(new CitySlot());
            editor.putInt("slot_count", cities.size());
        }
        if (cities.get(index).request != null) {
            cities.get(index).request.cancel(true);
            cities.get(index).request = null;
            pending--;
        }
        if (cities.get(index).extraRequest != null) cities.get(index).extraRequest.cancel(true);
        cities.get(index).extraRequest = null;
        cities.get(index).extraAttempt = 0;
        cities.get(index).extra = null;
        if (cities.get(index).meteoRequest != null) cities.get(index).meteoRequest.cancel(true);
        cities.get(index).meteoRequest = null;
        cities.get(index).meteoAttempt = 0;
        cities.get(index).meteo = null;
        editor.remove("om_" + index);
        for (Link link : Link.values()) editor.remove(reportKey(index,link));
        cities.get(index).sources.clear();
        if (panel.slot == index) panel.close();
        CitySlot slot = cities.get(index);
        if (slot.newsRequest != null) slot.newsRequest.cancel(true);
        slot.newsRequest = null;
        slot.newsAttempt = 0;
        slot.newsError = false;
        slot.bulletins = null;
        slot.briefText = null;
        slot.briefFingerprint = null;
        slot.briefAttempt = 0;
        slot.briefAt = 0;
        slot.changeVersion=null;slot.changeResult=null;slot.impacts=false;
        slot.city = city;
        cities.get(index).forecast = null;
        cities.get(index).error = false;
        cities.get(index).providersExpanded = false;
        editor.remove("met_forecast_" + index).remove("met_saved_" + index)
            .remove("met_refresh_" + index).apply();
        refreshSlot(index);
        loadExtra(index);
        loadMeteo(index);
        loadReports(index, false);
        render(true);
    }

    private static String reportKey(int slot, Link source) {
        return "city_report_" + slot + "_" + source.name();
    }

    private void loadReports(int index, boolean manual) {
        if(lowData)return;
        Weather.City city = cities.get(index).city;
        if (city == null) return;
        for (Link link : Link.values()) {
            String key = prefs.getString("provider_" + link.name(), "");
            if (!ProviderReadings.automatic(link) && !(ProviderReadings.needsKey(link) && !key.isEmpty())) continue;
            EnumMap<Link, SourceState> states = cities.get(index).sources;
            SourceState state = states.get(link);
            if (state == null) { state = new SourceState(); states.put(link, state); }
            long now = System.currentTimeMillis();
            long ttl = state.issue != null ? (manual ? 0 : 300000) : link == Link.RAINVIEWER ? 600000 : 900000;
            if (state.loading || now - state.attempted < ttl) continue;
            state.loading = true;
            state.attempted = now;
            final SourceState requested = state;
            providerWorkers.execute(() -> {
                Reading reading = null;
                String issue = null;
                try {
                    // Older saved selections did not contain a GeoNames identifier.
                    if (link == Link.PLUME && city.placeId == 0) {
                        for (Weather.City c : CityCatalog.search(this,city.name)) {
                            if (city.samePlace(c) && city.region.equals(c.region)) { city.placeId=c.placeId; break; }
                        }
                    }
                    reading = ProviderReadings.fetch(link,city,key);
                } catch (Exception e) {
                    String reason = e.getMessage();
                    issue = "HTTP 401".equals(reason) || "HTTP 403".equals(reason) ? "Provider denied access"
                        : "HTTP 429".equals(reason) ? "Provider request limit reached"
                        : "HTTP 404".equals(reason) ? "No city report available" : "Report unavailable";
                }
                Reading result = reading;
                String error = issue;
                ui.post(() -> {
                    if (isDestroyed() || isFinishing() || cities.get(index).city != city || states.get(link) != requested) return;
                    requested.loading = false;
                    requested.issue = error;
                    if (result != null) {
                        requested.data = result;
                        try {
                            JSONObject entry = result.toJson().put("lat",city.latitude).put("lon",city.longitude)
                                .put("fetched",requested.attempted);
                            if (index != CURRENT_LOCATION) prefs.edit().putString(reportKey(index,link),entry.toString()).apply();
                        } catch (JSONException ignored) { /* Keep the reading for this session. */ }
                    }
                    ui.removeCallbacks(paintReports);
                    ui.postDelayed(paintReports,180);
                });
            });
        }
    }

    private Reading reading(int index, Link link) {
        SourceState state=cities.get(index).sources.get(link);
        return state == null ? null : state.data;
    }

    private String reportStatus(int index,Link link) {
        SourceState state=cities.get(index).sources.get(link);
        if (state == null) return "Awaiting report";
        if (state.data != null) return state.data.details + " · " + state.data.caption()
            + (state.issue == null ? "" : " · Refresh failed");
        return state.issue == null ? "Checking city report…" : state.issue;
    }

    private void loadExtra(int index) {
        if(lowData)return;
        Weather.City city = cities.get(index).city;
        long now = System.currentTimeMillis();
        long wait = cities.get(index).extra == null ? 5 * 60_000L : 15 * 60_000L;
        if (city == null || cities.get(index).extraRequest != null || now - cities.get(index).extraAttempt < wait) return;
        cities.get(index).extraAttempt = now;
        cities.get(index).extraRequest = supplements.submit(() -> {
            AdditionalWeather result;
            try {
                result = AdditionalWeather.fetch(city);
            } catch (Exception error) {
                android.util.Log.w("Mausam", "Additional weather unavailable for " + city.name, error);
                result = null;
            }
            AdditionalWeather data = result;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing() || cities.get(index).city != city) return;
                cities.get(index).extraRequest = null;
                if (data != null) cities.get(index).extra = data;
                ui.removeCallbacks(paintReports);
                ui.postDelayed(paintReports, 180);
            });
        });
    }

    /** Open-Meteo is an independent model source, shown beside the others for comparison. The last reading is kept. */
    private void loadMeteo(int index) {
        if (lowData) return;
        CitySlot slot = cities.get(index);
        Weather.City city = slot.city;
        long now = System.currentTimeMillis();
        long wait = slot.meteo == null ? 3 * 60_000L : 10 * 60_000L;
        if (city == null || slot.meteoRequest != null || now - slot.meteoAttempt < wait) return;
        slot.meteoAttempt = now;
        slot.meteoRequest = supplements.submit(() -> {
            OpenMeteo result;
            try {
                result = OpenMeteo.fetch(city);
            } catch (Exception error) {
                android.util.Log.w("Mausam", "Open-Meteo unavailable for " + city.name, error);
                result = null;
            }
            OpenMeteo data = result;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing() || cities.get(index).city != city) return;
                cities.get(index).meteoRequest = null;
                if (data != null) {
                    cities.get(index).meteo = data;
                    try { prefs.edit().putString("om_" + index, data.toJson(System.currentTimeMillis()).toString()).apply(); }
                    catch (JSONException ignored) { }
                }
                ui.removeCallbacks(paintReports);
                ui.postDelayed(paintReports, 180);
            });
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("forecast_city", focusedCity);
    }

    private void render(boolean preserveScroll) {
        if (preserveScroll && pager != null && pager.isTrackingGesture()) {
            deferredRender = true;
            return;
        }
        deferredRender = false;
        int priorScroll = preserveScroll && scroll != null ? scroll.getScrollY() : 0;
        root.removeAllViews();
        pager = null;
        boolean forecast = focusedCity >= 0 && cities.get(focusedCity).city != null;
        if (!forecast) setSky(WeatherSceneKind.CLEAR, !deviceNight());
        if (forecast) {
            LinearLayout controls = column();
            controls.setPadding(dp(18), dp(12), dp(18), dp(6));
            cityNavigation(controls);
            root.addView(controls, new LinearLayout.LayoutParams(-1, -2));
        }
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        if (forecast) {
            pager = new CitySwipeLayout(this, new CitySwipeLayout.Navigation() {
                @Override public boolean canMove(int direction) { return adjacentCity(direction) >= 0; }
                @Override public void move(int direction) { stepCity(direction); }
                @Override public void gestureEnded() {
                    if (deferredRender) render(true);
                }
            });
            pager.addView(scroll, new android.widget.FrameLayout.LayoutParams(-1, -1));
            root.addView(pager, new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        }

        LinearLayout content = column();
        int availableWidth = getResources().getConfiguration().screenWidthDp;
        int width = availableWidth > 620 ? dp(620) : -1;
        android.widget.FrameLayout.LayoutParams contentSize = new android.widget.FrameLayout.LayoutParams(
            width, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(18), dp(forecast ? 2 : 12), dp(18), dp(24));
        scroll.addView(content, contentSize);

        if (forecast) {
            add(content, cityCard(focusedCity), 0);
        } else {
            header(content);
            dashboard(content);
        }

        TextView footer = label("Forecast adapted from MET Norway", 12, MUTED, false);
        action(footer, "Forecast adapted from MET Norway, opens in browser", () -> openLink(Weather.LICENSE));
        footer.setGravity(Gravity.CENTER);
        footer.setMinHeight(dp(48));
        add(content, footer, 12);
        ScrollView currentScroll = scroll;
        if (priorScroll > 0) currentScroll.post(() -> currentScroll.scrollTo(0, priorScroll));
        int direction = slideDirection;
        slideDirection = 0;
        if (forecast && direction != 0 && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            currentScroll.setTranslationX(direction * dp(90));
            currentScroll.setAlpha(.6f);
            currentScroll.animate().translationX(0).alpha(1).setDuration(210).start();
        }
    }

    private void header(LinearLayout content) {
        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(getString(R.string.app_name).toUpperCase(Locale.ROOT), 22, TEXT, true);
        title.setLetterSpacing(.22f);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        TextView unit = button(fahrenheit ? "°F" : "°C", FROST, TEXT);
        action(unit, fahrenheit ? "Switch to Celsius" : "Switch to Fahrenheit", () -> {
            fahrenheit = !fahrenheit;
            prefs.edit().putBoolean("fahrenheit", fahrenheit).apply();
            render(true);
        });
        top.addView(control("☼",this::settings));
        top.addView(unit);
        refreshButton = button(pending == 0 ? "↻" : "···", FROST, TEXT);
        refreshButton.setTextSize(23);
        refreshButton.setMinWidth(dp(48));
        LinearLayout.LayoutParams refreshSize = new LinearLayout.LayoutParams(-2, -2);
        refreshSize.leftMargin = dp(7);
        action(refreshButton, pending == 0 ? "Refresh weather for all cities" : "Updating weather", () -> refresh(true));
        top.addView(refreshButton, refreshSize);
        add(content, top, 0);
    }

    private void dashboard(LinearLayout content) {
        add(content, eyebrow(LocalDate.now(IST).format(DATE), ACCENT), 26);
        LinearLayout title = row();
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.addView(label("Your cities", 30, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView manage = button("Manage " + cityCount(), ACTIVE, INK);
        action(manage, "Manage cities, " + cityCount() + " saved", this::manageCities);
        title.addView(manage);
        add(content, title, 3);
        if (pending > 0) add(content, label("Updating forecasts…", 13, MUTED, false), 5);
        else {
            for (CitySlot slot : cities) {
                if (slot.error) {
                    add(content, label("Some cities could not refresh. Tap ↻ to retry.", 13, MUTED, false), 5);
                    break;
                }
            }
        }

        if (cities.get(CURRENT_LOCATION).city != null) {
            add(content, eyebrow("Current location", CYAN), 16);
            addCityShortcut(content, CURRENT_LOCATION);
        } else {
            TextView location = button(locationStatus, FROST, CYAN);
            action(location, locationStatus, () -> findCurrentLocation(true));
            add(content, location, 10);
        }
        int subscribed = new AlertSettings(this).count();
        TextView notifications = button("Notifications · " + (subscribed == 0 ? "off" : subscribed + " on"), FROST, TEXT);
        action(notifications, "Choose which weather notifications to receive", this::notificationSettings);
        add(content, notifications, 10);
        if (cityCount() > 0 || cities.get(CURRENT_LOCATION).city != null) nationalWarnings(content);
        else add(content, label("Add an Indian city to see its forecast.", 15, MUTED, false), 12);
        for (int i = 0; i < cities.size(); i++) {
            if (i != CURRENT_LOCATION && cities.get(i).city != null) addCityShortcut(content, i);
        }
    }

    private void loadAlerts() {
        long now = System.currentTimeMillis();
        if (alertLoading || now - lastAlertAttempt < 5 * 60_000L) return;
        lastAlertAttempt = now;
        alertLoading = true;
        alertWorker.execute(() -> {
            DisasterAlerts result = null;
            try {
                result = DisasterAlerts.fetch();
            } catch (Exception error) {
                android.util.Log.w("Mausam", "NDMA/SACHET unavailable", error);
            }
            DisasterAlerts data = result;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                alertLoading = false;
                alertFailed = data == null;
                if (data != null) alertFeed = data;
                render(true);
            });
        });
    }

    private void nationalWarnings(LinearLayout content) {
        LinearLayout panel = column();
        panel.setPadding(dp(15), dp(13), dp(15), dp(11));
        raise(panel, FROST, 22, 3);
        panel.addView(label("Weather alerts", 18, TEXT, true));
        String status = alertStatus();
        add(panel, label(status, 12, MUTED, false), 5);
        if (alertFeed != null) {
            int count = 0;
            java.util.Set<String> offices = new java.util.HashSet<>();
            for (DisasterAlerts.Alert alert : alertFeed.alerts) {
                if (alert.cyclone() && alert.expires.isAfter(Instant.now())
                        && offices.add(alert.sender)) {
                    alertLine(panel, alert, true);
                    if (++count == 2) break;
                }
            }
        }
        LinearLayout links = row();
        TextView official = button("NDMA / SACHET", FROST, TEXT);
        action(official, "Open official NDMA SACHET alerts", () -> openLink(DisasterAlerts.PORTAL));
        links.addView(official);
        TextView cyclone = button("IMD cyclone outlook", FROST, TEXT);
        action(cyclone, "Open official IMD cyclone outlook", () -> openLink(DisasterAlerts.CYCLONES));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, -2, 1);
        size.leftMargin = dp(7);
        links.addView(cyclone, size);
        add(panel, links, 8);
        add(content, panel, 12);
    }

    private String alertStatus() {
        if (alertLoading) return "Checking official alerts…";
        if (alertFailed) return alertFeed == null ? "Alert feed unavailable. Check NDMA directly."
            : "Refresh failed. Showing last retrieved alerts.";
        if (alertFeed == null) return "Alert feed unavailable. Check NDMA directly.";
        return (alertFeed.partial ? "Partial NDMA feed" : "NDMA feed checked") + " · "
            + alertFeed.checkedAt.atZone(IST).format(CLOCK) + " IST";
    }

    private LinearLayout cityCard(int index) {
        Weather.City city = cities.get(index).city;
        Weather weather = cities.get(index).forecast;
        AdditionalWeather supplemental = cities.get(index).extra;
        ZonedDateTime now = ZonedDateTime.now(IST);
        boolean current = supplemental != null && supplemental.recentObservation(now);
        boolean validSlot = supplemental != null && !now.isBefore(supplemental.forecastTime)
            && now.isBefore(supplemental.forecastTime.plusHours(3));
        JSONObject forecast = weather == null ? null : weather.current;
        double expected = weather == null ? Double.NaN : Weather.number(weather.hourly, "rain", weather.hour);
        int forecastCode = currentCode(weather);
        WeatherSceneKind observedScene = current ? WeatherSceneKind.fromObservation(supplemental.conditionCode)
            : WeatherSceneKind.UNKNOWN;
        boolean useObservation = observedScene != WeatherSceneKind.UNKNOWN;
        boolean day = sceneDaylight(weather, now);
        WeatherSceneKind scene = useObservation ? observedScene : WeatherSceneKind.fromForecast(forecastCode, expected);
        String condition = useObservation && scene != WeatherSceneKind.CLEAR && !supplemental.description.isEmpty()
            ? supplemental.description : scene.description(day);
        if (!useObservation && scene != WeatherSceneKind.UNKNOWN) {
            condition += weather.expired() || cities.get(index).error ? " · Saved forecast" : " · Forecast";
        }
        Reading one = reading(index, Link.ONE_WEATHER);
        boolean recentOne = one != null && one.recent();
        boolean useOne = recentOne && (!current || one.time.isAfter(supplemental.observedAt.toInstant()));
        WeatherSceneKind providerSky = recentOne ? WeatherSceneKind.fromText(one.condition) : WeatherSceneKind.UNKNOWN;
        if (useOne && providerSky != WeatherSceneKind.UNKNOWN) {
            scene = providerSky;
            condition = one.condition + " · 1Weather";
        }
        Instant skyTime = useOne && providerSky != WeatherSceneKind.UNKNOWN ? one.time
            : useObservation ? supplemental.observedAt.toInstant() : Instant.EPOCH;
        for (Link source : new Link[]{Link.WEATHER_CHANNEL,Link.ACCUWEATHER,Link.MYRADAR}) {
            Reading report = reading(index,source);
            if (report == null || !report.recent() || !report.time.isAfter(skyTime)) continue;
            String skyText = source == Link.MYRADAR ? report.title : report.condition;
            WeatherSceneKind localSky = WeatherSceneKind.fromText(skyText);
            if (localSky != WeatherSceneKind.UNKNOWN) {
                skyTime = report.time;
                scene = localSky;
                condition = skyText + " · " + source.name;
            }
        }
        boolean hasWind = current && Double.isFinite(supplemental.windSpeed) && Double.isFinite(supplemental.windBearing);
        double speed = hasWind ? supplemental.windSpeed : forecast == null ? Double.NaN : forecast.optDouble("wind_speed") * 3.6;
        double bearing = hasWind ? supplemental.windBearing : forecast == null ? Double.NaN : forecast.optDouble("wind_from_direction");
        if (useOne && Double.isFinite(one.speed)) {
            speed = one.speed;
            String[] compass = {"N","NNE","NE","ENE","E","ESE","SE","SSE","S","SSW","SW","WSW","W","WNW","NW","NNW"};
            int point = java.util.Arrays.asList(compass).indexOf(one.wind);
            bearing = point < 0 ? Double.NaN : point * 22.5;
        }
        Reading air = reading(index, Link.PLUME);
        double pm = air != null && air.recent() ? air.pm : Double.NaN;
        setSky(scene, day);
        LinearLayout card = lowData ? column() : new CityAtmosphere(this, scene, day, city.name.hashCode(), speed, bearing, pm,
            recentOne ? one.rate : expected);
        raise(card, HERO, 24, 0);
        card.setPadding(0, dp(2), 0, dp(12));
        double temperature = current && Double.isFinite(supplemental.temperature) ? supplemental.temperature
            : weather == null ? Double.NaN : weather.temperatureAt(System.currentTimeMillis());
        String readingTime = current ? supplemental.observedAt.format(CLOCK) + " IST · wttr.in"
            : forecast == null ? "Observation unavailable" : "MET Norway forecast";
        if (useOne) {
            temperature = one.temperature;
            readingTime = one.caption() + " · 1Weather";
        }
        // With three or more sources reporting, the headline is their median, so one stale or distant
        // reading cannot pull it away from the others. The table below still shows every source.
        SourceTable.Table comparison = SourceTable.build(weather, supplemental, one, cities.get(index).meteo, air,
            System.currentTimeMillis());
        SourceTable.Row temperatureRow = comparison.row("Temperature °C");
        boolean consensus = temperatureRow != null && temperatureRow.count() >= 3;
        if (consensus) {
            temperature = temperatureRow.reference();
            StringBuilder odd = new StringBuilder();
            for (int i = 0; i < SourceTable.NAMES.length; i++) {
                if (temperatureRow.odd[i]) odd.append(odd.length() > 0 ? ", " : "").append(SourceTable.NAMES[i]);
            }
            readingTime = "Median of " + temperatureRow.count() + " sources" + (odd.length() > 0 ? " · " + odd + " differs" : "");
        }
        String prediction;
        String predictionTime;
        if (recentOne && one.precipHour != null && Double.isFinite(one.precipChance)
                && !one.precipHour.isBefore(now.toInstant()) && !one.precipHour.isAfter(now.toInstant().plusSeconds(3600))) {
            prediction = value(one.precipChance, 0, "%");
            predictionTime = "Precip. chance · " + one.precipHour.atZone(IST).format(CLOCK) + " IST · 1Weather";
        } else if (validSlot && Double.isFinite(supplemental.rainChance)) {
            prediction = value(supplemental.rainChance, 0, "%");
            predictionTime = "Until " + supplemental.forecastTime.plusHours(3).format(CLOCK) + " IST";
        } else {
            prediction = value(expected, 1, " mm");
            predictionTime = Double.isFinite(expected) ? "1-hour forecast · MET Norway" : "Forecast unavailable";
        }
        boolean observation = consensus || useOne || current && Double.isFinite(supplemental.temperature);
        boolean forecastUsable = weather != null && !weather.expired() && !cities.get(index).error;
        String wind = value(speed, 0, " km/h") + (Double.isFinite(bearing) ? " " + direction(bearing) : "");
        boolean observedWind = useOne && Double.isFinite(one.speed) || hasWind;
        boolean recentRain = prediction.endsWith("%") || forecastUsable;
        WeatherBrief.Snapshot brief = new WeatherBrief.Snapshot(
            (forecastUsable || useObservation || !skyTime.equals(Instant.EPOCH))
                && scene != WeatherSceneKind.UNKNOWN ? scene.description(day) : "",
            Double.isFinite(temperature) && (observation || forecastUsable)
                ? temp(temperature) + (fahrenheit ? "F" : "C") : "",
            observation ? "Observed" : "Forecast",
            recentRain && !prediction.equals("—") ? prediction : "",
            recentRain ? predictionTime : "",
            Double.isFinite(speed) && (observedWind || forecastUsable)
                ? wind + (observedWind ? " (observed)" : " (forecast)") : "");
        forecastHero(card, city, weather, scene, day, condition, temperature, readingTime);
        planner(card,index);
        weatherBriefSection(card, index, city, brief);
        newsSection(card, index, city);
        if (weather != null) {
            double metNow = weather.temperatureAt(System.currentTimeMillis());
            double offset = observation && Double.isFinite(temperature) && Double.isFinite(metNow)
                ? Math.max(-6, Math.min(6, temperature - metNow)) : 0;
            forecastTimeline(card, weather, index, offset);
            temperatureOutlook(card, weather, temperature);
        } else {
            add(card, label(emptyStatus(index), 13, MUTED, false), 15);
        }
        section(card, "Local conditions");
        dashboardPair(card, "Temperature", temp(temperature), readingTime,
            "Rain prediction", prediction, predictionTime);

        String provenance = hasWind ? "Reported · wttr.in" : forecast == null ? "Wind unavailable" : "MET Norway forecast";
        if (useOne && Double.isFinite(one.speed)) provenance = "Reported · 1Weather";
        if (useOne && Double.isFinite(one.rate)) {
            dashboardPair(card, "Precipitation rate", value(one.rate, 1, " mm/h"), readingTime, "Wind",
                value(speed, 0, " km/h") + (Double.isFinite(bearing) ? " " + direction(bearing) : ""), provenance);
        } else dashboardPair(card, "Latest precipitation", value(current ? supplemental.precipitation : Double.NaN, 1, " mm"),
            current ? supplemental.observedAt.format(CLOCK) + " IST · wttr.in" : "Observation unavailable", "Wind",
            value(speed, 0, " km/h") + (Double.isFinite(bearing) ? " " + direction(bearing) : ""), provenance);
        Reading radar = reading(index, Link.RAINVIEWER);
        dashboardPair(card, "Air quality", air == null ? "—" : air.title, "Plume Labs · " + reportStatus(index,Link.PLUME),
            "City radar", radar == null ? "—" : radar.title, "RainViewer · " + reportStatus(index,Link.RAINVIEWER));
        if (!comparison.empty()) sourceComparison(card, comparison);
        // Extended forecast is part of Local conditions and always visible.
        if (weather != null) {
            metrics(card, weather);
            additionalMetrics(card, index);
        }
        cityWarnings(card, city);
        if(!lowData)providerSection(card, city, index);
        else add(card,label("Low-data mode · provider downloads and weather animation paused",12,MUTED,false),8);
        return card;
    }

    /** Every source's own reading side by side, so nothing is hidden behind one chosen value. */
    private void sourceComparison(LinearLayout parent, SourceTable.Table table) {
        LinearLayout panel = column();
        panel.setPadding(dp(10), dp(12), dp(10), dp(10));
        raise(panel, FROST, 18, 2);
        TextView heading = label("Sources compared", 17, TEXT, true);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        add(panel, heading, 0);
        add(panel, label(table.summary(), 11, MUTED, false), 4);

        int labelWidth = dp(96);
        LinearLayout header = row();
        header.addView(new View(this), labelWidth, 1);
        for (String name : SourceTable.COLUMNS) {
            TextView column = label(name, 10, CYAN, true);
            column.setGravity(Gravity.CENTER);
            header.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
        }
        add(panel, header, 10);

        for (SourceTable.Row rowData : table.rows) {
            divider(panel);
            LinearLayout line = row();
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setMinimumHeight(dp(34));
            TextView name = label(rowData.label, 11, MUTED, false);
            line.addView(name, new LinearLayout.LayoutParams(labelWidth, -2));
            StringBuilder spoken = new StringBuilder(rowData.label);
            for (int i = 0; i < SourceTable.COLUMNS.length; i++) {
                String text = rowData.cell(i);
                boolean missing = text.equals("—");
                TextView cell = label(text, 12, missing ? MUTED : rowData.odd[i] ? AMBER : TEXT, !missing);
                cell.setGravity(Gravity.CENTER);
                if (missing) cell.setAlpha(.45f);
                line.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
                if (!missing) spoken.append(", ").append(SourceTable.NAMES[i]).append(' ').append(text)
                    .append(rowData.odd[i] ? " (differs from the others)" : "");
            }
            line.setContentDescription(spoken.toString());
            line.setFocusable(true);
            add(panel, line, 0);
        }

        StringBuilder sky = new StringBuilder();
        StringBuilder times = new StringBuilder();
        for (int i = 0; i < SourceTable.COLUMNS.length; i++) {
            if (table.sky[i] != null && !table.sky[i].isEmpty()) {
                if (sky.length() > 0) sky.append(" · ");
                sky.append(SourceTable.COLUMNS[i]).append(' ').append(table.sky[i]);
            }
            if (table.times[i] != null) {
                String t = table.times[i];
                if (t.contains("T")) t = t.substring(t.indexOf('T') + 1);
                if (times.length() > 0) times.append(" · ");
                times.append(SourceTable.COLUMNS[i]).append(' ').append(t.length() > 5 ? t.substring(0, 5) : t);
            }
        }
        if (sky.length() > 0) add(panel, label("Sky: " + sky, 11, TEXT, false), 10);
        if (times.length() > 0) add(panel, label("Reading times (IST): " + times, 10, MUTED, false), 6);
        add(panel, label("MET = MET Norway, wttr = wttr.in, 1W = 1Weather, OM = Open-Meteo, Plume = Plume Labs. "
            + "≈ is worked out from PM2.5, so scales can be compared. Wind and pressure are sea-level and 10 m values.", 10, MUTED, false), 6);
        TextView credit = label("Open-Meteo.com weather and air-quality data, CC BY 4.0  ↗", 10, CYAN, false);
        action(credit, "Open Open-Meteo, opens in browser", () -> openLink(OpenMeteo.ATTRIBUTION));
        credit.setMinHeight(dp(40));
        credit.setGravity(Gravity.CENTER_VERTICAL);
        add(panel, credit, 2);
        add(parent, panel, 12);
    }

    private void weatherBriefSection(LinearLayout card, int index, Weather.City city, WeatherBrief.Snapshot snapshot) {
        LinearLayout block = column();
        block.setPadding(dp(12), dp(10), dp(12), dp(11));
        raise(block, FROST, 18, 2);
        add(card, block, 12);
        TextView heading = label("Weather brief", 16, TEXT, true);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        add(block, heading, 0);

        String fallback = snapshot.localized(language);
        if (fallback.isEmpty()) {
            add(block, label(language.equals("hi")?"मौसम की जानकारी की प्रतीक्षा है।":language.equals("or")?"ପାଣିପାଗ ତଥ୍ୟକୁ ଅପେକ୍ଷା କରାଯାଇଛି।":"Waiting for weather readings.", 13, MUTED, false), 5);
            return;
        }
        CitySlot slot = cities.get(index);
        long now = System.currentTimeMillis();
        String fingerprint = language+"|"+snapshot.fingerprint();
        boolean cached = slot.briefText != null && fingerprint.equals(slot.briefFingerprint)
            && now - slot.briefAt < 30 * 60_000L;
        if (!lowData && !cached && !briefInFlight && now >= briefRetryAfter && now - slot.briefAttempt >= 5 * 60_000L
                && WeatherBrief.configured(this)) {
            requestBrief(slot, city, snapshot, fingerprint, now);
        }
        add(block, label(cached ? slot.briefText : fallback, 14, TEXT, false), 6);
        String note = cached ? "AI summary · " + alertDate(Instant.ofEpochMilli(slot.briefAt)) + " IST"
            : "From the latest available readings";
        add(block, label(note, 11, CYAN, false), 6);
        add(block,control("Listen · "+language,()->speak(cached?slot.briefText:fallback)),6);
    }

    private void requestBrief(CitySlot slot, Weather.City city, WeatherBrief.Snapshot snapshot,
                              String fingerprint, long now) {
        final String requestedLanguage=language;
        briefInFlight = true;
        slot.briefAttempt = now;
        briefWorker.execute(() -> {
            String result;
            long delay = 60_000L;
            try { result = WeatherBrief.generate(getApplicationContext(), snapshot, requestedLanguage); }
            catch (Exception error) {
                result = null;
                delay = WeatherBrief.retryDelayMillis(error);
                android.util.Log.w("Mausam", "Weather brief unavailable: " + error.getMessage());
            }
            String brief = result;
            long retryDelay = delay;
            ui.post(() -> {
                if (isDestroyed() || isFinishing()) return;
                briefInFlight = false;
                long finished = System.currentTimeMillis();
                if (brief == null) briefRetryAfter = finished + retryDelay;
                else if (slot.city == city) {
                    slot.briefText = brief;
                    slot.briefFingerprint = fingerprint;
                    slot.briefAt = finished;
                }
                if (focusedCity >= 0) {
                    ui.removeCallbacks(paintReports);
                    ui.postDelayed(paintReports, 180);
                }
            });
        });
    }

    private void loadNews(CitySlot slot, Weather.City city, boolean retry) {
        if(lowData)return;
        long now = System.currentTimeMillis();
        long interval = slot.newsError ? 3 * 60_000L : 20 * 60_000L;
        if (slot.newsRequest != null || (!retry && now - slot.newsAttempt < interval)) return;
        slot.newsAttempt = now;
        slot.newsRequest = newsWorker.submit(() -> {
            List<LocalNews.Bulletin> result;
            try { result = LocalNews.fetch(city); }
            catch (Exception ignored) { result = null; }
            List<LocalNews.Bulletin> response = result;
            ui.post(() -> {
                if (isDestroyed() || isFinishing() || slot.city != city) return;
                slot.newsRequest = null;
                slot.newsError = response == null;
                if (response != null) slot.bulletins = response;
                if (focusedCity >= 0 && cities.get(focusedCity) == slot) {
                    ui.removeCallbacks(paintReports);
                    ui.postDelayed(paintReports, 180);
                }
            });
        });
    }

    private void newsSection(LinearLayout card, int index, Weather.City city) {
        section(card, "Local news");
        LinearLayout block = column();
        block.setPadding(dp(12), dp(10), dp(12), dp(5));
        raise(block, FROST, 18, 2);
        add(card, block, 8);
        if (index == CURRENT_LOCATION && city.region.equals("Approximate location")) {
            add(block, label("Choose a city to see its local news.", 13, MUTED, false), 0);
            return;
        }
        CitySlot slot = cities.get(index);
        add(block,control(slot.impacts?"Weather impacts  ▾":"All headlines  ▾",()->dialog().setItems(new String[]{"All headlines","Weather impacts"},(d,i)->{
            slot.impacts=i==1;render(true);}).show()),3);
        loadNews(slot, city, false);
        if (slot.bulletins != null && !slot.bulletins.isEmpty()) {
            int visible=0;
            for (LocalNews.Bulletin item : slot.bulletins) {
                if(slot.impacts && !LocalNews.impact(item.headline))continue;
                if(++visible>4)break;
                LinearLayout article = column();
                article.setPadding(0, dp(8), 0, dp(8));
                add(article, label(item.headline, 14, TEXT, true), 0);
                add(article, label(item.publisher + " · " + alertDate(item.published) + " IST", 11, ACCENT, false), 4);
                action(article, item.headline + ", " + item.publisher + ", opens article", () -> openLink(item.url));
                add(block, article, 0);
                divider(block);
            }
            if(visible==0)add(block,label("No weather-impact headlines found for this city.",13,MUTED,false),5);
        } else {
            String status = lowData ? "News downloads paused in low-data mode." : slot.newsRequest != null ? "Loading local headlines…"
                : slot.newsError ? "Headlines are unavailable right now." : "No recent city headlines found.";
            add(block, label(status, 13, MUTED, false), 2);
        }
        if (slot.newsError && slot.newsRequest == null) {
            TextView retry = button("Retry news", FROST, TEXT);
            action(retry, "Retry local news", () -> { loadNews(slot, city, true); render(true); });
            add(block, retry, 8);
        }
        TextView more = button("More from Google News  ↗", FROST, CYAN);
        action(more, "More local news for " + city.name, () -> openLink(LocalNews.searchPage(city)));
        add(block, more, 8);
    }

    private List<Integer> forecastPages() {
        List<Integer> pages = new java.util.ArrayList<>();
        if (cities.get(CURRENT_LOCATION).city != null) pages.add(CURRENT_LOCATION);
        for (int i = 0; i < cities.size(); i++) {
            if (i != CURRENT_LOCATION && cities.get(i).city != null) pages.add(i);
        }
        return pages;
    }

    private int adjacentCity(int direction) {
        List<Integer> pages = forecastPages();
        int position = pages.indexOf(focusedCity);
        int target = position + direction;
        return position >= 0 && target >= 0 && target < pages.size() ? pages.get(target) : -1;
    }

    private void stepCity(int direction) {
        int next = adjacentCity(direction);
        if (next >= 0) {
            slideDirection = direction;
            openCity(next);
        }
    }

    private void addCityShortcut(LinearLayout content, int index) {
        Weather.City city = cities.get(index).city;
        TextView shortcut = button(city.name + "  ›", FROST, TEXT);
        shortcut.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        action(shortcut, "Open forecast for " + city.name, () -> openCity(index));
        add(content, shortcut, 8);
    }

    private void openCity(int index) {
        defaultToLocation = false;
        if (focusedCity != index && panel.slot >= 0) panel.close();
        cities.get(index).changeResult=null;
        focusedCity = index;
        render(false);
    }

    @Override public void onBackPressed() {
        defaultToLocation = false;
        if (focusedCity < 0) {
            super.onBackPressed();
            return;
        }
        focusedCity = -1;
        if (panel.slot >= 0) panel.close();
        render(false);
    }

    private void cityNavigation(LinearLayout content) {
        LinearLayout bar = row();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = button("‹  Cities", FROST, TEXT);
        action(back, "Back to all cities", this::onBackPressed);
        bar.addView(back);
        TextView title = label(getString(R.string.app_name).toUpperCase(Locale.ROOT), 15, TEXT, true);
        title.setLetterSpacing(.22f);
        title.setGravity(Gravity.CENTER);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView units = button(fahrenheit ? "°F" : "°C", FROST, TEXT);
        action(units, "Change temperature unit", () -> {
            fahrenheit = !fahrenheit;
            prefs.edit().putBoolean("fahrenheit", fahrenheit).apply();
            render(true);
        });
        bar.addView(control("☼",this::settings));
        bar.addView(units);
        add(content, bar, 0);

        List<Integer> pages = forecastPages();
        if (pages.size() < 2) return;
        LinearLayout position = row();
        position.setGravity(Gravity.CENTER_VERTICAL);
        TextView previous = button("‹", FROST, TEXT);
        action(previous, "Previous city", () -> stepCity(-1));
        previous.setEnabled(adjacentCity(-1) >= 0);
        previous.setAlpha(previous.isEnabled() ? 1f : .4f);
        position.addView(previous);
        TextView count = label((pages.indexOf(focusedCity) + 1) + " of " + pages.size() + "  ·  Swipe to change city", 12, CYAN, true);
        count.setGravity(Gravity.CENTER);
        position.addView(count, new LinearLayout.LayoutParams(0, -2, 1));
        TextView next = button("›", FROST, TEXT);
        action(next, "Next city", () -> stepCity(1));
        next.setEnabled(adjacentCity(1) >= 0);
        next.setAlpha(next.isEnabled() ? 1f : .4f);
        position.addView(next);
        add(content, position, 8);
    }

    private void forecastHero(LinearLayout parent, Weather.City city, Weather weather, WeatherSceneKind kind,
                              boolean day, String condition, double temperature, String readingTime) {
        LinearLayout hero = column();
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView place = eyebrow(focusedCity == CURRENT_LOCATION ? "Current location" : city.location(), MUTED);
        place.setGravity(Gravity.CENTER);
        add(hero, place, 6);
        TextView name = label(city.name, 34, TEXT, false);
        name.setGravity(Gravity.CENTER);
        name.setShadowLayer(dp(8), 0, dp(1), 0x40000000);
        if (Build.VERSION.SDK_INT >= 28) name.setAccessibilityHeading(true);
        add(hero, name, 2);

        LinearLayout figure = row();
        figure.setGravity(Gravity.CENTER_VERTICAL);
        TextView degrees = label(temp(temperature), 96, TEXT, false);
        degrees.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        degrees.setLetterSpacing(-.02f);
        degrees.setShadowLayer(dp(10), 0, dp(2), 0x33000000);
        figure.addView(degrees);
        if (!lowData) {
            int width = Math.min(120, Math.max(72, getResources().getConfiguration().screenWidthDp * 24 / 100));
            LinearLayout.LayoutParams art = new LinearLayout.LayoutParams(dp(width), dp(width * .85f));
            art.leftMargin = dp(2);
            figure.addView(new WeatherScene(this, kind, day, city.name.hashCode()), art);
        }
        LinearLayout.LayoutParams figureSize = new LinearLayout.LayoutParams(-2, -2);
        figureSize.topMargin = dp(0);
        hero.addView(figure, figureSize);

        TextView conditionLine = label(condition, 20, TEXT, false);
        conditionLine.setGravity(Gravity.CENTER);
        conditionLine.setShadowLayer(dp(6), 0, dp(1), 0x33000000);
        add(hero, conditionLine, 0);
        if (weather != null) {
            TextView range = label(highLow(weather, temperature), 17, TEXT, false);
            range.setGravity(Gravity.CENTER);
            add(hero, range, 4);
        }
        TextView observed = label(readingTime, 12, MUTED, false);
        observed.setGravity(Gravity.CENTER);
        add(hero, observed, 6);
        if (!lowData) {
            TextView radar = button("Radar  ↗", FROST, CYAN);
            action(radar, "Open radar for " + city.name, () -> showRadar(city));
            LinearLayout.LayoutParams radarSize = new LinearLayout.LayoutParams(-2, -2);
            radarSize.topMargin = dp(10);
            hero.addView(radar, radarSize);
        }
        add(parent, hero, 4);
    }

    private void showRadar(Weather.City city) {
        RadarLoop radar = new RadarLoop(this, city);
        LinearLayout container = column();
        container.setPadding(dp(16), dp(12), dp(16), dp(12));
        container.addView(radar, -1, dp(265));
        AlertDialog dialog = dialog()
            .setTitle(city.name + " radar").setView(container).setPositiveButton("Done", null).create();
        dialog.setOnDismissListener(ignored -> radar.release());
        showPopDialog(dialog);
    }

    private void forecastTimeline(LinearLayout parent, Weather weather, int index, double offset) {
        LinearLayout panel = column();
        panel.setPadding(dp(10), dp(10), dp(10), dp(8));
        raise(panel, FROST, 18, 2);
        add(panel, label("Hourly · 24 h", 16, TEXT, true), 0);
        Reading one = reading(index, Link.ONE_WEATHER);
        boolean probabilities = one != null && one.recent() && one.hourlyChance.length() > 0;
        String source = "Temperature, rain and wind · " + (probabilities ? "1Weather and MET Norway" : "MET Norway")
            + (Math.abs(offset) >= .5 ? " · temperatures eased from the latest reading" : "")
            + (weather.expired() || cities.get(index).error ? " · Saved" : "");
        add(panel, label(source, 11, MUTED, false), 4);

        LocalDateTime start = LocalDateTime.parse(Weather.time(weather.hourly, "time", weather.hour));
        LocalDateTime cutoff = start.plusHours(24);
        String[] events = {weather.sunrise, weather.sunset};
        int length = weather.hourly.optJSONArray("time").length();
        LinearLayout tiles = row();
        LocalDateTime firstRain = null;
        LocalDateTime windiest = null;
        double strongestWind = Double.NEGATIVE_INFINITY;
        for (int i = weather.hour; i < length; i++) {
            LocalDateTime time = LocalDateTime.parse(Weather.time(weather.hourly, "time", i));
            if (!time.isBefore(cutoff)) break;
            int code = Weather.code(weather.hourly, "code", i);
            String description = Weather.condition(code);
            // The forecast is a model. Start from the latest real reading and let the model take over over 8 hours.
            double ahead = Math.max(0, (ForecastPlanner.millis(weather, i) - System.currentTimeMillis()) / (double) ForecastPlanner.HOUR);
            double temperature = Weather.number(weather.hourly, "temperature", i) + offset * Math.max(0, 1 - ahead / 8);
            double amount = Weather.number(weather.hourly, "rain", i);
            double chance = probabilities ? one.chanceAt(time.atZone(IST).toInstant()) : Double.NaN;
            double wind = Weather.number(weather.hourly, "wind", i);
            double bearing = Weather.number(weather.hourly, "bearing", i);

            // Rain: chance when 1Weather supplies it, otherwise the MET Norway amount. Wet hours are highlighted.
            String rain;
            boolean wet;
            if (Double.isFinite(chance)) {
                rain = value(chance, 0, "%");
                wet = chance >= 50;
            } else if (Double.isFinite(amount)) {
                rain = amount < .05 ? "Dry" : value(amount, 1, " mm");
                wet = amount >= .5;
            } else {
                rain = "—";
                wet = false;
            }
            if (wet && firstRain == null) firstRain = time;
            if (Double.isFinite(wind) && wind > strongestWind) {
                strongestWind = wind;
                windiest = time;
            }
            String windText = value(wind, 0, " km/h") + (Double.isFinite(bearing) ? " " + direction(bearing) : "");
            addTimelineTile(tiles, time.format(CLOCK), code, Weather.code(weather.hourly, "daylight", i) != 0,
                temp(temperature), rain, wet, windText, description);

            LocalDateTime until = i + 1 == length ? time.plusHours(1)
                : LocalDateTime.parse(Weather.time(weather.hourly, "time", i + 1));
            for (int event = 0; event < events.length; event++) {
                if (events[event].isEmpty()) continue;
                LocalDateTime sun = LocalDateTime.parse(events[event]);
                if (!sun.isBefore(time) && sun.isBefore(until) && sun.isBefore(cutoff)
                        && sun.isAfter(LocalDateTime.now(IST))) {
                    addTimelineTile(tiles, sun.format(CLOCK), 0, true, event == 0 ? "Sunrise" : "Sunset",
                        "", false, "", "");
                }
            }
        }
        add(panel, timelineSummary(firstRain, windiest, strongestWind), 10);
        add(panel, horizontal(tiles), 10);
        add(parent, panel, 15);
    }

    /** One line that reads the next 24 hours instead of asking the user to switch views. */
    private TextView timelineSummary(LocalDateTime firstRain, LocalDateTime windiest, double strongestWind) {
        String text;
        boolean alert = firstRain != null;
        if (firstRain != null) text = "Rain likely from " + firstRain.format(CLOCK) + " IST";
        else text = "No rain likely in the next 24 h";
        if (windiest != null && strongestWind >= 25) {
            text += " · Windiest around " + windiest.format(CLOCK) + " (" + value(strongestWind, 0, " km/h") + ")";
        }
        TextView view = label(text, 13, alert ? CYAN : TEXT, true);
        view.setContentDescription(text);
        return view;
    }

    private void addTimelineTile(LinearLayout tiles, String time, int code, boolean day, String temperature,
                                 String rain, boolean wet, String wind, String description) {
        LinearLayout tile = column();
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(4), dp(8), dp(4), dp(8));
        raise(tile, INSET, 14, 0);
        tile.addView(label(time, 11, MUTED, true));
        tile.addView(new SkyIcon(this, code, day, false), dp(35), dp(35));
        tile.addView(label(temperature, 15, TEXT, true));
        if (!rain.isEmpty()) add(tile, label(rain, 11, wet ? CYAN : MUTED, wet), 3);
        if (!wind.isEmpty()) add(tile, label(wind, 10, MUTED, false), 2);
        String spoken = time + ", " + description + ", " + temperature
            + (rain.isEmpty() ? "" : ", rain " + rain) + (wind.isEmpty() ? "" : ", wind " + wind);
        tile.setContentDescription(spoken);
        tile.setFocusable(true);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(
            dp(getResources().getConfiguration().fontScale > 1.3f ? 128 : 92), -2);
        size.rightMargin = dp(6);
        tiles.addView(tile, size);
    }

    private void temperatureOutlook(LinearLayout parent, Weather weather, double temperature) {
        JSONObject daily = weather.daily;
        int count = daily.optJSONArray("time").length();
        double minimum = Double.POSITIVE_INFINITY, maximum = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            double low = Weather.number(daily, "low", i), high = Weather.number(daily, "high", i);
            if (Double.isFinite(temperature) && LocalDate.parse(Weather.time(daily, "time", i)).equals(LocalDate.now(IST))) {
                low = Math.min(low, temperature);
                high = Math.max(high, temperature);
            }
            if (Double.isFinite(low)) minimum = Math.min(low, minimum);
            if (Double.isFinite(high)) maximum = Math.max(high, maximum);
        }
        LinearLayout list = column();
        list.setPadding(dp(10), dp(12), dp(10), dp(4));
        raise(list, FROST, 18, 2);
        add(list, label(count + "-day outlook", 17, TEXT, true), 0);
        add(list, label("Daily low and high · MET Norway", 11, MUTED, false), 4);
        for (int i = 0; i < count; i++) {
            if (i != 0) divider(list);
            LinearLayout item = row();
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setMinimumHeight(dp(49));
            LocalDate date = LocalDate.parse(Weather.time(daily, "time", i));
            boolean today = date.equals(LocalDate.now(IST));
            String dateLabel = today ? "Today" : date.format(DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH));
            boolean partial = daily.optJSONArray("partial").optBoolean(i);
            int code = Weather.code(daily, "code", i);
            double low = Weather.number(daily, "low", i), high = Weather.number(daily, "high", i);
            if (today && Double.isFinite(temperature)) {
                low = Math.min(low, temperature);
                high = Math.max(high, temperature);
            }
            TextView name = label(dateLabel + (partial ? "*" : ""), 12, TEXT, true);
            name.setMinWidth(dp(55));
            item.addView(name);
            item.addView(new SkyIcon(this, code, true, false), dp(31), dp(31));
            metricColumn(item, temp(low), MUTED, 32);
            item.addView(new TemperatureRange(this, low, high, minimum, maximum, today ? temperature : Double.NaN),
                new LinearLayout.LayoutParams(0, dp(24), 1));
            metricColumn(item, temp(high), AMBER, 32);
            item.setContentDescription(dateLabel + (partial ? ", remaining hours" : "") + ", " + Weather.condition(code)
                + ", low " + temp(low) + ", high " + temp(high));
            item.setFocusable(true);
            add(list, item, 0);
        }
        add(list, label("* Remaining hours where marked · Dot shows the current temperature", 10, MUTED, false), 7);
        add(parent, list, 10);
    }

    private void providerSection(LinearLayout card, Weather.City city, int index) {
        boolean open = cities.get(index).providersExpanded;
        TextView toggle = button(open ? "Hide weather providers" : "Weather providers", FROST, TEXT);
        toggle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        action(toggle, toggle.getText() + " for " + city.name, () -> {
            cities.get(index).providersExpanded = !open;
            if (open && panel.slot == index) panel.close();
            render(true);
        });
        add(card, toggle, 8);
        if (!open) return;

        LinearLayout section = column();
        section.setPadding(dp(11), dp(10), dp(11), dp(11));
        raise(section, FROST, 18, 2);

        for (WeatherProviders.Group group : WeatherProviders.Group.values()) {
            TextView heading = eyebrow(group.title, ACCENT);
            if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
            add(section, heading, 13);
            for (WeatherProviders.Link provider : WeatherProviders.Link.values()) {
                if (provider.group != group) continue;
                add(section, providerRow(provider, city, index), 6);
                if (panel.slot == index && panel.source == provider) panel.attach(section);
            }
        }
        add(card, section, 7);
    }

    private View providerRow(Link provider, Weather.City city, int index) {
        LinearLayout item = column();
        item.setPadding(dp(10), dp(9), dp(10), dp(6));
        raise(item, FROST, 14, 1);
        item.addView(label(provider.name, 14, TEXT, true));
        Reading r = reading(index,provider);
        boolean keyed = ProviderReadings.needsKey(provider);
        boolean configured = keyed && !prefs.getString("provider_"+provider.name(),"").isEmpty();
        String summary = r != null ? (Double.isFinite(r.temperature) ? temp(r.temperature) + (fahrenheit ? "F" : "C") : r.title) + " · " + reportStatus(index,provider)
            : configured || ProviderReadings.automatic(provider) ? reportStatus(index,provider)
            : provider == Link.CARROT ? "Custom widgets and forecast available in CARROT."
            : provider == Link.WINDY_COM ? "Animated local wind map"
            : provider == Link.WINDY_APP ? "Local wind and weather forecast"
            : provider == Link.YAHOO || provider == Link.WEAWOW ? "Provider’s city forecast"
            : provider == Link.ZOOM_EARTH ? "Satellite and radar map"
            : keyed ? "A provider key enables readings in this card." : provider.detail;
        add(item,label(summary,13,MUTED,false),5);
        LinearLayout actions = row();
        boolean viewable = provider != Link.CARROT && provider != Link.MYRADAR;
        if (viewable) {
            boolean showing = panel.slot == index && panel.source == provider;
            TextView show=button(showing ? "Close view" : "View here",FROST,TEXT);
            action(show,(showing ? "Close " : "Show ")+provider.name+" inside "+city.name,()->{
                panel.toggle(index,provider,city); render(true);
            });
            actions.addView(show);
        }
        if (keyed) {
            TextView edit=button(configured ? "Edit key" : "Connect",FROST,CYAN);
            action(edit,"Connect "+provider.name+" data",()->providerKey(provider));
            actions.addView(edit);
        }
        TextView external=button("↗",FROST,ACCENT);
        action(external,"Open "+provider.name+" externally",()->openLink(provider.forCity(city)));
        actions.addView(external);
        add(item,actions,5);
        return item;
    }

    private void providerKey(Link link) {
        EditText field=new EditText(this);
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setHint("Provider API key");
        field.setText(prefs.getString("provider_"+link.name(),""));
        field.setSelectAllOnFocus(true);
        dialog().setTitle(link.name)
            .setMessage("Use your own provider key for readings across your saved cities. Clear the field to disconnect.")
            .setView(field).setNegativeButton("Cancel",null).setPositiveButton("Save",(dialog,which)->{
                prefs.edit().putString("provider_"+link.name(),field.getText().toString().trim()).apply();
                for(int i=0;i<cities.size();i++){
                    prefs.edit().remove(reportKey(i,link)).apply();
                    cities.get(i).sources.remove(link);
                    loadReports(i,false);
                }
                render(true);
            }).show();
    }

    private void dashboardPair(LinearLayout card, String title1, String value1, String caption1,
                               String title2, String value2, String caption2) {
        LinearLayout pair = row();
        pair.addView(dashboardMetric(title1, value1, caption1), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -2, 1);
        right.leftMargin = dp(8);
        pair.addView(dashboardMetric(title2, value2, caption2), right);
        add(card, pair, 8);
    }

    private View dashboardMetric(String title, String reading, String caption) {
        LinearLayout tile = metric(title, reading);
        add(tile, label(caption, 11, MUTED, false), 5);
        return tile;
    }

    private void cityWarnings(LinearLayout card, Weather.City city) {
        add(card, eyebrow("Official alerts", ACCENT), 12);
        int matches = 0;
        if (alertFeed != null) {
            Instant now = Instant.now();
            for (DisasterAlerts.Alert alert : alertFeed.alerts) {
                if (alert.expires.isAfter(now) && alert.matches(city)) {
                    alertLine(card, alert, false);
                    matches++;
                }
            }
        }
        if (matches == 0) {
            String status = alertLoading ? "Checking NDMA / SACHET…"
                : alertFailed || alertFeed == null ? "Unable to verify city alerts."
                : alertFeed.partial ? "No city match in the partial feed." : "No city match in the checked feed.";
            add(card, label(status, 12, MUTED, false), 4);
        }
    }

    private void alertLine(LinearLayout parent, DisasterAlerts.Alert alert, boolean regional) {
        LinearLayout tile = column();
        tile.setPadding(dp(11), dp(9), dp(11), dp(9));
        raise(tile, FROST, 15, 1);
        String heading = alert.event + (alert.severity.isEmpty() ? "" : " · " + alert.severity);
        if (regional) heading = "Regional · " + heading;
        tile.addView(label(heading, 14, AMBER, true));
        if (!alert.headline.equals(alert.event)) add(tile, label(alert.headline, 13, TEXT, false), 4);
        if (!alert.area.isEmpty()) add(tile, label(alert.area, 12, MUTED, false), 4);
        String begins = alert.onset.isAfter(Instant.now()) ? "From " + alertDate(alert.onset) + " · " : "";
        add(tile, label(begins + "Until " + alertDate(alert.expires) + " IST · " + alert.sender,
            11, MUTED, false), 5);
        add(parent, tile, 7);
    }

    private String alertDate(Instant time) {
        return time.atZone(IST).format(DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH));
    }

    private static String direction(double bearing) {
        String[] points = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return points[Math.floorMod((int) Math.round(bearing / 45), points.length)];
    }

    private void manageCities() {
        defaultToLocation = false;
        LinearLayout content = column();
        content.setPadding(dp(20), dp(8), dp(20), dp(12));
        ScrollView container = new ScrollView(this);
        container.addView(content);
        AlertDialog dialog = dialog().setTitle("Manage cities")
            .setView(container).setNegativeButton("Done", null).create();
        int freeSlot = cities.size();
        for (int i = 0; i < cities.size(); i++) {
            if (i != CURRENT_LOCATION && cities.get(i).city == null) { freeSlot = i; break; }
        }
        int addSlot = freeSlot;
        TextView addCity = button("Add Indian city", ACTIVE, INK);
        action(addCity, "Add Indian city", () -> {
            dialog.dismiss();
            searchCities(addSlot);
        });
        add(content, addCity, 10);
        for (int index = 0; index < cities.size(); index++) {
            if (index == CURRENT_LOCATION) continue;
            final int slot = index;
            Weather.City city = cities.get(index).city;
            if (city == null) continue;
            add(content, label(city.name, 17, TEXT, true), 12);
            add(content, label(city.location(), 12, MUTED, false), 3);
            LinearLayout buttons = row();
            TextView replace = button("Replace", FROST, TEXT);
            action(replace, "Replace " + city.name, () -> {
                dialog.dismiss();
                searchCities(slot);
            });
            TextView remove = button("Remove", FROST, TEXT);
            action(remove, "Remove " + city.name, () -> {
                changeCity(slot, null);
                dialog.dismiss();
                manageCities();
            });
            buttons.addView(replace);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, -2);
            size.leftMargin = dp(8);
            buttons.addView(remove, size);
            add(content, buttons, 5);
            divider(content);
        }
        showPopDialog(dialog);
    }

    private void searchCities(int slot) {
        LinearLayout content = column();
        content.setPadding(dp(20), dp(4), dp(20), dp(6));
        EditText query = new EditText(this);
        query.setHint("Search by city or town");
        query.setSingleLine(true);
        query.setTextColor(TEXT);
        query.setHintTextColor(MUTED);
        query.setBackground(surface(FROST, 16));
        query.setPadding(dp(13), dp(12), dp(13), dp(12));
        query.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        add(content, query, 0);
        TextView message = label("Loading city directory…", 13, MUTED, false);
        add(content, message, 6);
        LinearLayout results = column();
        ScrollView list = new ScrollView(this);
        list.addView(results);
        int visibleHeight = Math.min(330, Math.max(140, getResources().getConfiguration().screenHeightDp / 3));
        content.addView(list, new LinearLayout.LayoutParams(-1, dp(visibleHeight)));
        TextView attribution = label("City directory by GeoNames", 12, MUTED, false);
        attribution.setMinHeight(dp(36));
        attribution.setGravity(Gravity.CENTER_VERTICAL);
        action(attribution, "GeoNames city directory and attribution", () ->
            openLink("https://www.geonames.org/about.html"));
        add(content, attribution, 4);

        AlertDialog dialog = dialog().setTitle("Find an Indian city")
            .setView(content).setNegativeButton("Back", (d, w) -> manageCities()).create();
        Runnable search = () -> {
            String term = query.getText().toString().trim();
            if (term.length() == 1) {
                message.setText("Type at least two characters");
                return;
            }
            searches.execute(() -> {
                try {
                    List<Weather.City> matches = CityCatalog.search(getApplicationContext(), term);
                    ui.post(() -> {
                        if (!dialog.isShowing() || !query.getText().toString().trim().equals(term)) return;
                        results.removeAllViews();
                        list.scrollTo(0, 0);
                        message.setText(matches.isEmpty() ? "No matching place. Try a shorter name."
                            : term.isEmpty() ? "Popular cities" : "Matching places");
                        for (Weather.City city : matches) {
                            LinearLayout item = column();
                            item.setMinimumHeight(dp(55));
                            item.setGravity(Gravity.CENTER_VERTICAL);
                            item.setPadding(dp(8), dp(6), dp(8), dp(6));
                            item.setBackground(new RippleDrawable(ColorStateList.valueOf(RIPPLE),
                                surface(FROST, 12), null));
                            item.addView(label(city.name, 15, TEXT, true));
                            add(item, label(city.location(), 12, MUTED, false), 3);
                            action(item, city.name + ", " + city.location(), () -> {
                                for (int i = 0; i < cities.size(); i++) {
                                    if (i != slot && i != CURRENT_LOCATION && city.samePlace(cities.get(i).city)) {
                                        android.widget.Toast.makeText(this, "This city is already on your dashboard",
                                            android.widget.Toast.LENGTH_SHORT).show();
                                        return;
                                    }
                                }
                                dialog.dismiss();
                                changeCity(slot, city);
                                manageCities();
                            });
                            add(results, item, 5);
                        }
                    });
                } catch (Exception error) {
                    ui.post(() -> {
                        if (dialog.isShowing() && query.getText().toString().trim().equals(term)) {
                            message.setText("Could not open the city directory. Try again.");
                        }
                    });
                }
            });
        };
        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                results.removeAllViews();
                message.setText("Searching…");
                ui.removeCallbacks(search);
                ui.postDelayed(search, 180);
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        dialog.setOnDismissListener(d -> ui.removeCallbacks(search));
        showPopDialog(dialog);
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        search.run();
    }

    private void showPopDialog(AlertDialog dialog) {
        dialog.show();
        android.view.Window window = dialog.getWindow();
        window.setBackgroundDrawable(surface(DIALOG, 26));
        window.setDimAmount(.5f);
        if (Build.VERSION.SDK_INT >= 31) window.setBackgroundBlurRadius(dp(28));
        TextView title = dialog.findViewById(getResources().getIdentifier("alertTitle", "id", "android"));
        if (title != null) title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    private void openLink(String url) {
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException ignored) {
            android.widget.Toast.makeText(this, url, android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void metrics(LinearLayout content, Weather w) {
        section(content, "Weather details");
        JSONObject c = w.current;
        String wind = value(c.optDouble("wind_speed") * 3.6, 0, " km/h");
        double bearing = c.optDouble("wind_from_direction");
        if (!Double.isNaN(bearing) && !wind.equals("—")) {
            wind += " " + direction(bearing);
        }
        metricPair(content, "Feels like", temp(c.optDouble("apparent_air_temperature")),
            "Humidity", value(c.optDouble("relative_humidity"), 0, "%"));
        metricPair(content, "Wind", wind, "Dew point", temp(c.optDouble("dew_point_temperature")));
        metricPair(content, "1-hour precipitation", value(Weather.number(w.hourly, "rain", w.hour), 1, " mm"),
            "Cloud cover", value(c.optDouble("cloud_area_fraction"), 0, "%"));
        metricPair(content, "Pressure", value(c.optDouble("air_pressure_at_sea_level"), 0, " hPa"),
            "Fog coverage", value(c.optDouble("fog_area_fraction"), 0, "%"));
        metricPair(content, "Sunrise", clock(w.sunrise), "Sunset", clock(w.sunset));
        metricPair(content, "Clear-sky UV", value(c.optDouble("ultraviolet_index_clear_sky"), 1, ""),
            "Clear-sky UV peak", value(Weather.number(w.daily, "uv", 0), 1, ""));
    }

    private void additionalMetrics(LinearLayout content, int index) {
        section(content, "Additional conditions");
        AdditionalWeather data = cities.get(index).extra;
        if (data == null) {
            add(content, label(cities.get(index).extraRequest != null ? "Loading from wttr.in…"
                : "Visibility, gusts, rain chance and UV are unavailable from wttr.in right now.",
                13, MUTED, false), 8);
            return;
        }
        metricPair(content, "Visibility", value(data.visibility, 0, " km"),
            "Wind gusts", value(data.windGust, 0, " km/h"));
        metricPair(content, "Rain chance", value(data.rainChance, 0, "%"),
            "UV index", value(data.uv, 0, ""));
        TextView source = label("wttr.in · Gust and rain forecast from "
            + data.forecastTime.format(CLOCK) + " IST", 12, MUTED, false);
        source.setMinHeight(dp(40));
        source.setGravity(Gravity.CENTER_VERTICAL);
        action(source, "Additional conditions from wttr.in", () -> openLink("https://wttr.in/"));
        add(content, source, 3);
    }

    private void metricPair(LinearLayout content, String name1, String value1, String name2, String value2) {
        LinearLayout pair = row();
        pair.addView(metric(name1, value1), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, -2, 1);
        size.leftMargin = dp(8);
        pair.addView(metric(name2, value2), size);
        add(content, pair, 8);
    }

    private LinearLayout metric(String name, String reading) {
        LinearLayout tile = column();
        tile.setPadding(dp(12), dp(11), dp(12), dp(11));
        raise(tile, FROST, 18, 2);
        tile.addView(label(name, 13, ACCENT, false));
        add(tile, label(reading, 19, TEXT, true), 4);
        return tile;
    }

    private void section(LinearLayout content, String title) {
        TextView heading = label(title, 20, TEXT, true);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        add(content, heading, 20);
    }

    private void metricColumn(LinearLayout row, String value, int color, int minWidth) {
        TextView text = label(value, 12, color, true);
        text.setMinWidth(dp(minWidth));
        text.setGravity(Gravity.END);
        row.addView(text);
    }

    /** Today's high and low. A real reading outside the forecast range widens it, so the high is never below "now". */
    private String highLow(Weather weather, double current) {
        double high = Weather.number(weather.daily, "high", 0), low = Weather.number(weather.daily, "low", 0);
        if (Double.isFinite(current)) { high = Math.max(high, current); low = Math.min(low, current); }
        return (weather.daily.optJSONArray("partial").optBoolean(0) ? "Remaining  " : "") + "H " + temp(high) + "   L " + temp(low);
    }

    private static int currentCode(Weather weather) {
        return weather == null ? -1 : Weather.code(weather.hourly, "code", weather.hour);
    }

    private static boolean sceneDaylight(Weather weather, ZonedDateTime now) {
        if (weather != null && !weather.sunrise.isEmpty() && !weather.sunset.isEmpty()) {
            LocalDateTime time = now.toLocalDateTime();
            LocalDateTime sunrise = LocalDateTime.parse(weather.sunrise);
            LocalDateTime sunset = LocalDateTime.parse(weather.sunset);
            if (sunrise.toLocalDate().equals(time.toLocalDate()) && sunset.toLocalDate().equals(time.toLocalDate())) {
                return !time.isBefore(sunrise) && time.isBefore(sunset);
            }
        }
        int code = currentCode(weather);
        if (code >= 0 && code <= 2) return Weather.code(weather.hourly, "daylight", weather.hour) == 1;
        return now.getHour() >= 6 && now.getHour() < 18;
    }

    private String emptyStatus(int index) {
        if (cities.get(index).error) return "Weather unavailable";
        return cities.get(index).request != null ? "Updating weather…" : "Weather unavailable";
    }

    private String temp(double celsius) {
        return value(fahrenheit ? celsius * 9 / 5 + 32 : celsius, 0, "°");
    }

    private static String value(double number, int decimalPlaces, String unit) {
        if (!Double.isFinite(number)) return "—";
        return String.format(Locale.ENGLISH, decimalPlaces == 0 ? "%.0f%s" : "%.1f%s", number, unit);
    }

    private static String clock(String time) {
        return time.isEmpty() ? "—" : LocalDateTime.parse(time).format(CLOCK);
    }

    private void divider(LinearLayout parent) {
        View divider = new View(this);
        divider.setBackgroundColor(DIVIDER);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, dp(1));
        size.leftMargin = size.rightMargin = dp(12);
        parent.addView(divider, size);
    }

    private HorizontalScrollView horizontal(LinearLayout children) {
        HorizontalScrollView horizontal = new HorizontalScrollView(this);
        horizontal.setHorizontalScrollBarEnabled(false);
        horizontal.addView(children, new android.widget.FrameLayout.LayoutParams(-2, -2));
        return horizontal;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setClipChildren(false);
        layout.setClipToPadding(false);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setClipChildren(false);
        return layout;
    }

    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = dp(top);
        parent.addView(child, size);
    }

    private TextView label(String text, float sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        view.setIncludeFontPadding(false);
        return view;
    }

    /** Small uppercase, letter-spaced section label. */
    private TextView eyebrow(String text, int color) {
        TextView view = label(text.toUpperCase(Locale.ROOT), 12, color, true);
        view.setLetterSpacing(.08f);
        return view;
    }

    private TextView button(String text, GlassSurface.Tone tone, int foreground) {
        TextView button = label(text, 13, foreground, true);
        button.setSingleLine();
        button.setMinHeight(dp(48));
        button.setMinWidth(dp(48));
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setPadding(dp(16), 0, dp(16), 0);
        button.setGravity(Gravity.CENTER);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(RIPPLE),
            surface(tone == FROST ? PLUNK : tone, 24), rippleMask(24)));
        return button;
    }

    private void action(View view, String description, Runnable listener) {
        view.setContentDescription(description);
        view.setFocusable(true);
        view.setOnClickListener(v -> listener.run());
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Button");
            }
        });
    }

    private GlassSurface surface(GlassSurface.Tone tone, int radius) {
        return new GlassSurface(() -> sky, tone, dp(radius), getResources().getDisplayMetrics().density);
    }

    private void raise(View view, GlassSurface.Tone tone, int radius, int elevation) {
        view.setBackground(surface(tone, radius));
    }

    private GradientDrawable rippleMask(int radius) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(dp(radius));
        return mask;
    }

    private boolean lowData, speechReady;
    private android.speech.tts.TextToSpeech speech;
    private String language;
    private int dialogTheme() { return R.style.PopDialog; }
    /** Builder whose show() always applies the flat pop surface and heading style. */
    private final class PopBuilder extends AlertDialog.Builder {
        PopBuilder() { super(MainActivity.this, dialogTheme()); }
        @Override public AlertDialog show() {
            AlertDialog created = create();
            showPopDialog(created);
            return created;
        }
    }
    private AlertDialog.Builder dialog() { return new PopBuilder(); }
    private void message(String s) { android.widget.Toast.makeText(this,s,android.widget.Toast.LENGTH_LONG).show(); }
    private TextView control(String title,Runnable click) {
        TextView v=button(title,FROST,TEXT); action(v,title.equals("☼")?"Appearance and data settings":title,click); return v;
    }
    private boolean deviceNight() { return (getResources().getConfiguration().uiMode & 48) == 32; }

    private void readSkyPreview() {
        String value = prefs.getString("sky_preview", null);
        if (value == null) return;
        try {
            String[] parts = value.split(":");
            previewKind = WeatherSceneKind.valueOf(parts[0].trim().toUpperCase(Locale.ROOT));
            previewNight = parts.length > 1 && parts[1].trim().equalsIgnoreCase("night");
        } catch (IllegalArgumentException ignored) {
            previewKind = null;
        }
    }

    /** Paints the sky for the given conditions behind the whole app and tints the system bars to match. */
    private void setSky(WeatherSceneKind kind, boolean day) {
        boolean night = appearance == 1 ? false : appearance == 2 ? true : !day;
        if (previewKind != null) { kind = previewKind; night = previewNight; }
        sky = SkyTheme.of(kind, night);
        // Edge to edge: the sky runs under transparent system bars; the root view pads for the insets.
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (root != null) root.setBackground(new SkyBackdrop(sky));
    }
    // ---- Notification subscriptions -------------------------------------------------------------

    private static final String[] QUIET_LABELS = {"Off", "9 PM – 7 AM", "10 PM – 6 AM", "11 PM – 7 AM", "12 AM – 6 AM"};
    private static final int[][] QUIET_HOURS = {{0, 0}, {21, 7}, {22, 6}, {23, 7}, {0, 6}};

    private void notificationSettings() {
        AlertSettings settings = new AlertSettings(this);
        AlertEngine.channels(this);
        LinearLayout body = column();
        body.setPadding(dp(20), dp(4), dp(20), dp(8));
        Runnable[] again = new Runnable[1];
        again[0] = () -> fillNotificationSettings(body, settings, again[0]);
        again[0].run();
        AlertDialog dialog = dialog().setTitle("Notifications").setView(wrapped(body))
            .setPositiveButton("Done", null).create();
        dialog.setOnDismissListener(d -> { WeatherWatches.schedule(this); render(true); });
        showPopDialog(dialog);
    }

    private void fillNotificationSettings(LinearLayout body, AlertSettings st, Runnable again) {
        body.removeAllViews();
        int on = st.count();
        add(body, label(on == 0 ? "Choose what you want to hear about. Nothing is sent until you turn something on."
            : on + " on. Mausam checks about every 30 minutes in the background, for your saved cities.", 13, MUTED, false), 4);

        LinearLayout quick = row();
        TextView recommended = button("Recommended", ACTIVE, INK);
        action(recommended, "Turn on the recommended notifications", () -> {
            st.recommended(); requestNotificationPermission(); WeatherWatches.schedule(this); again.run();
        });
        TextView off = button("Turn all off", FROST, TEXT);
        action(off, "Turn all notifications off", () -> { st.allOff(); WeatherWatches.schedule(this); again.run(); });
        quick.addView(recommended);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
        gap.leftMargin = dp(8);
        quick.addView(off, gap);
        add(body, quick, 12);

        add(body, eyebrow("Delivery", ACCENT), 18);
        List<Weather.City> saved = st.savedCities();
        int included = st.selectedCities().size();
        TextView cityScope = button("Cities · " + (saved.isEmpty() ? "none saved"
            : included == saved.size() ? "all " + saved.size() : included + " of " + saved.size()), FROST, TEXT);
        action(cityScope, "Choose which saved cities to be notified about", () -> chooseAlertCities(st, again));
        add(body, cityScope, 8);
        int quietIndex = 0;
        for (int i = 0; i < QUIET_HOURS.length; i++) {
            if (QUIET_HOURS[i][0] == st.quietStart() && QUIET_HOURS[i][1] == st.quietEnd()) quietIndex = i;
        }
        TextView quiet = button("Quiet hours · " + QUIET_LABELS[quietIndex], FROST, TEXT);
        action(quiet, "Set quiet hours. Official alerts and imminent thunderstorms are still delivered.", () ->
            dialog().setTitle("Quiet hours").setMessage("Official alerts and thunderstorm warnings still come through.")
                .setItems(QUIET_LABELS, (d, i) -> { st.setQuiet(QUIET_HOURS[i][0], QUIET_HOURS[i][1]); again.run(); }).show());
        add(body, quiet, 8);
        TextView limit = button("Daily limit · " + st.dailyLimit() + " notifications", FROST, TEXT);
        String[] limits = new String[AlertSettings.DAILY_LIMITS.length];
        for (int i = 0; i < limits.length; i++) limits[i] = AlertSettings.DAILY_LIMITS[i] + " a day";
        action(limit, "Set the daily limit. Official alerts and imminent thunderstorms do not count.", () ->
            dialog().setTitle("Daily limit").setMessage("Official alerts and thunderstorm warnings never count against it.")
                .setItems(limits, (d, i) -> { st.setDailyLimit(AlertSettings.DAILY_LIMITS[i]); again.run(); }).show());
        add(body, limit, 8);
        TextView test = button("Send a test notification", FROST, CYAN);
        action(test, "Send a test notification", () -> {
            requestNotificationPermission();
            message(AlertEngine.sendTest(this) ? "Test notification sent." : "Notifications are blocked. Allow them in Android settings.");
        });
        add(body, test, 8);

        AlertKind.Category current = null;
        for (AlertKind kind : AlertKind.values()) {
            if (kind.category != current) {
                current = kind.category;
                add(body, eyebrow(current.title, ACCENT), 22);
            }
            alertRow(body, kind, st, again);
        }
        add(body, label("Pollen is not included because no pollen data source is connected.", 11, MUTED, false), 20);
    }

    private void alertRow(LinearLayout parent, AlertKind kind, AlertSettings st, Runnable again) {
        LinearLayout row = row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout copy = column();
        copy.addView(label(kind.title, 15, TEXT, true));
        add(copy, label(kind.hint, 12, MUTED, false), 2);
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        android.widget.Switch toggle = new android.widget.Switch(this);
        toggle.setChecked(st.on(kind));
        toggle.setContentDescription(kind.title);
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states, new int[]{0xFFFFFFFF, 0xFFE9F0FB}));
        toggle.setTrackTintList(new ColorStateList(states, new int[]{0xFF34C759, 0x59FFFFFF}));
        toggle.setOnCheckedChangeListener((view, checked) -> {
            st.setOn(kind, checked);
            if (checked) requestNotificationPermission();
            WeatherWatches.schedule(this);
            again.run();
        });
        LinearLayout.LayoutParams toggleSize = new LinearLayout.LayoutParams(-2, -2);
        toggleSize.leftMargin = dp(12);
        row.addView(toggle, toggleSize);
        add(parent, row, 14);
        if (!st.on(kind)) return;
        LinearLayout options = row();
        for (int p = 0; p < kind.params.length; p++) {
            AlertKind.Param param = kind.params[p];
            int index = p;
            TextView choice = button(param.label + " · " + param.options[st.index(kind, p)], FROST, CYAN);
            choice.setTextSize(12);
            choice.setMinHeight(dp(40));
            action(choice, kind.title + ": " + param.label, () ->
                dialog().setTitle(param.label).setSingleChoiceItems(param.options, st.index(kind, index), (d, i) -> {
                    st.setIndex(kind, index, i);
                    d.dismiss();
                    again.run();
                }).show());
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, -2);
            if (p > 0) size.leftMargin = dp(8);
            options.addView(choice, size);
        }
        add(parent, horizontal(options), 8);
    }

    private void chooseAlertCities(AlertSettings st, Runnable again) {
        List<Weather.City> saved = st.savedCities();
        if (saved.isEmpty()) { message("Add a city first. Notifications use your saved cities."); return; }
        java.util.Set<String> excluded = st.excluded();
        String[] names = new String[saved.size()];
        boolean[] checked = new boolean[saved.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = saved.get(i).name + ", " + saved.get(i).region;
            checked[i] = !excluded.contains(AlertSettings.key(saved.get(i)));
        }
        dialog().setTitle("Notify me about").setMultiChoiceItems(names, checked, (d, i, on) -> {
            if (on) excluded.remove(AlertSettings.key(saved.get(i))); else excluded.add(AlertSettings.key(saved.get(i)));
            st.setExcluded(excluded);
        }).setPositiveButton("Done", (d, w) -> again.run()).show();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 302);
        }
    }

    /** The gateway key is pasted here and kept only in this app's private storage. It is never part of the APK. */
    private void aiBriefKey() {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setHint("Gateway API key");
        field.setText(prefs.getString(WeatherBrief.KEY_PREF, ""));
        field.setSelectAllOnFocus(true);
        dialog().setTitle("AI weather brief")
            .setMessage("Paste the client key for your NIM Gateway (" + WeatherBrief.GATEWAY + "). It is stored only on this device. "
                + "Without a key, the brief is built from the readings. Clear the field to remove the key.")
            .setView(field).setNegativeButton("Cancel", null).setPositiveButton("Save", (d, which) -> {
                String key = field.getText().toString().trim();
                if (key.isEmpty()) {
                    prefs.edit().remove(WeatherBrief.KEY_PREF).apply();
                    message("Key removed. The brief uses the readings only.");
                } else {
                    prefs.edit().putString(WeatherBrief.KEY_PREF, key).apply();
                    briefRetryAfter = 0;
                    for (CitySlot slot : cities) slot.briefAttempt = 0;
                    message("Key saved. Checking it with the gateway…");
                    supplements.execute(() -> {
                        String result;
                        try { result = WeatherBrief.verify(key) ? "The gateway accepted the key." : "The gateway rejected that key."; }
                        catch (Exception unreachable) { result = "Saved, but the gateway could not be reached to check it."; }
                        String text = result;
                        runOnUiThread(() -> { if (!isDestroyed()) message(text); });
                    });
                }
                render(true);
            }).show();
    }

    private void settings() {
        int subscribed=new AlertSettings(this).count();
        String[] modes={"Follow conditions","Day sky","Night sky","Low-data mode · "+(lowData?"on":"off"),"Brief language · "+language,
            "Notifications · "+(subscribed==0?"off":subscribed+" on"),
            "AI weather brief · "+(WeatherBrief.configured(this)?"key saved":"no key")};
        dialog().setTitle("Appearance & data").setItems(modes,(d,i)->{
            if(i<3){prefs.edit().putInt("appearance",i).apply();recreate();}
            else if(i==3){lowData=!lowData;prefs.edit().putBoolean("low_data",lowData).apply();panel.close();refresh(false);}
            else if(i==4) chooseLanguage();
            else if(i==5) notificationSettings();
            else aiBriefKey();
        }).show();
    }
    private void chooseLanguage() {
        String[] codes={"en","hi","or"};
        dialog().setTitle("Weather brief language").setSingleChoiceItems(new String[]{"English","हिन्दी","ଓଡ଼ିଆ"},
            java.util.Arrays.asList(codes).indexOf(language),(d,i)->{
                language=codes[i]; prefs.edit().putString("brief_language",language).apply();
                for(CitySlot c:cities)c.briefAttempt=0;
                if(speech!=null)speech.stop();
                d.dismiss();render(true);
            }).show();
    }
    private void speak(String text){
        if(speech==null) {
            speech=new android.speech.tts.TextToSpeech(this,status->{
                if(isDestroyed())return;
                speechReady=status==android.speech.tts.TextToSpeech.SUCCESS;
                if(speechReady)speak(text);else message("Speech playback is unavailable.");
            });return;
        }
        if(!speechReady || speech.setLanguage(Locale.forLanguageTag(language+"-IN"))<0) {
            message("A matching voice is unavailable on this device.");return;
        }
        speech.speak(text,android.speech.tts.TextToSpeech.QUEUE_FLUSH,null,"city-brief");
    }
    private String cityKey(Weather.City city){return "viewed_"+city.latitude+"_"+city.longitude;}
    private String changes(CitySlot slot,boolean save) {
        Weather w=slot.forecast;
        if(w==null)return "Waiting for the first hourly forecast.";
        String key=cityKey(slot.city);
        if(slot.changeResult!=null && w.updatedAt.toString().equals(slot.changeVersion))return slot.changeResult;
        try {
            JSONObject entry=new JSONObject(prefs.getString(key,"{}"));
            String version=w.updatedAt.toString();
            if(version.equals(entry.optString("version"))) {
                if(!save)return entry.optString("result");
                slot.changeVersion=version;
                slot.changeResult="No new forecast issued since your previous check.";
                return slot.changeResult;
            }
            JSONObject hours=ForecastPlanner.snapshot(w,System.currentTimeMillis());
            String result=ForecastPlanner.changes(entry.optJSONObject("hours"),hours);
            if(save && hours.length()>0) {
                slot.changeVersion=version;slot.changeResult=result;
                prefs.edit().putString(key,new JSONObject().put("version",version).put("hours",hours).put("result",result).toString()).apply();
            }
            return result;
        }catch(Exception e){return "Forecast comparison unavailable.";}
    }
    private void planner(LinearLayout card,int index) {
        CitySlot slot=cities.get(index);
        Weather w=slot.forecast;
        LinearLayout block=column();block.setPadding(dp(13),dp(12),dp(13),dp(12));
        raise(block,FROST,20,2);add(card,block,12);
        int profile=prefs.getInt("activity",0);
        add(block,label("Best time to go out",17,TEXT,true),0);
        add(block,label(ForecastPlanner.best(w,profile,System.currentTimeMillis()),14,TEXT,false),6);
        add(block,control(ForecastPlanner.ACTIVITIES[profile]+"  ▾",()->dialog().setTitle("Plan for")
            .setItems(ForecastPlanner.ACTIVITIES,(d,i)->{prefs.edit().putInt("activity",i).apply();render(true);}).show()),8);
        divider(block);
        add(block,label("Since your last check",15,TEXT,true),6);
        add(block,label(changes(slot,true),14,MUTED,false),5);
        if(w!=null)add(block,label("MET Norway · downloaded "+ForecastPlanner.at(w.savedAt)+" IST",12,CYAN,false),5);
        add(block,control("Travel, watches & household digest",()->toolsMenu(index)),8);
    }
    private void toolsMenu(int index){
        dialog().setTitle(cities.get(index).city.name).setItems(new String[]{"Compare a trip","Personal alerts","Outdoor event watch","Share household digest"},
            (d,i)->{if(i==0)trip(index);else if(i==3)digest();else watches(index,i==2);}).show();
    }
    private LinearLayout form(){LinearLayout b=column();b.setPadding(dp(20),dp(8),dp(20),dp(12));return b;}
    private View wrapped(LinearLayout form){ScrollView v=new ScrollView(this);v.addView(form);return v;}
    private void selectMoment(long initial,java.util.function.LongConsumer selected) {
        ZonedDateTime z=Instant.ofEpochMilli(initial).atZone(IST);
        android.app.DatePickerDialog dates=new android.app.DatePickerDialog(this,dialogTheme(),(v,y,m,d)->
            new android.app.TimePickerDialog(this,dialogTheme(),(tv,h,min)->selected.accept(
                LocalDate.of(y,m+1,d).atTime(h,min).atZone(IST).toInstant().toEpochMilli()),z.getHour(),z.getMinute(),true).show(),
            z.getYear(),z.getMonthValue()-1,z.getDayOfMonth());
        showPopDialog(dates);
    }
    private TextView moment(LinearLayout b,String title,long[] times,int i) {
        TextView v=button(title+" · "+ForecastPlanner.at(times[i]),FROST,TEXT);
        action(v,title+" in India time",()->selectMoment(times[i],t->{times[i]=t;v.setText(title+" · "+ForecastPlanner.at(t));}));
        add(b,v,6);return v;
    }
    private void trip(int index) {
        List<Integer> pages=forecastPages();pages.remove(Integer.valueOf(index));
        if(pages.isEmpty()){message("Add a second city to compare departure and arrival.");return;}
        String[] names=new String[pages.size()];
        for(int i=0;i<names.length;i++)names[i]=cities.get(pages.get(i)).city.name;
        dialog().setTitle("Destination from "+cities.get(index).city.name).setItems(names,(d,chosen)->{
            CitySlot origin=cities.get(index),dest=cities.get(pages.get(chosen));
            long now=System.currentTimeMillis();long[] times={now,now+2*ForecastPlanner.HOUR};
            LinearLayout b=form();moment(b,"Depart (IST)",times,0);moment(b,"Arrive (IST)",times,1);
            TextView result=label("",15,TEXT,false);add(b,result,12);
            Runnable compare=()->result.setText(times[1]<times[0]?"Arrival must follow departure.":
                origin.city.name+" · "+ForecastPlanner.at(times[0])+"\n"+ForecastPlanner.travel(origin.forecast,times[0])
                +"\n\n"+dest.city.name+" · "+ForecastPlanner.at(times[1])+"\n"+ForecastPlanner.travel(dest.forecast,times[1]));
            add(b,control("Compare times",compare),10);compare.run();
            dialog().setTitle("Trip comparison").setView(wrapped(b)).setPositiveButton("Done",null).show();
        }).show();
    }
    private void watches(int index,boolean event) {
        CitySlot slot=cities.get(index);
        LinearLayout b=form();
        AlertDialog list=dialog().setTitle(event?"Outdoor event watch":"Personal alerts").setView(wrapped(b)).setPositiveButton("Done",null).create();
        add(b,control(event?"Add an outdoor event":"Add a personal alert",()->{list.dismiss();editWatch(index,event);}),0);
        for(java.util.Map.Entry<String,?> entry:WeatherWatches.rules(this).getAll().entrySet())try{
            JSONObject r=new JSONObject((String)entry.getValue());
            if(event!=r.has("start") || !slot.city.samePlace(Weather.City.fromJson(r.getJSONObject("city").toString())))continue;
            String id=entry.getKey();
            String interval=event?ForecastPlanner.at(r.getLong("start"))+" – "+ForecastPlanner.at(r.getLong("end")):
                String.format(Locale.ENGLISH,"Daily %02d:00–%02d:00",r.optInt("from"),r.optInt("to"));
            String hit=WeatherWatches.match(r,slot.forecast,reading(index,Link.PLUME),System.currentTimeMillis());
            add(b,label(r.optString("label"),16,TEXT,true),14);
            add(b,label(interval+" IST · "+WeatherWatches.METRICS[r.optInt("metric")]+" ≥ "+ForecastPlanner.num(r.optDouble("limit")),13,MUTED,false),4);
            if(event)add(b,label(eventForecast(slot.forecast,r),13,MUTED,false),4);
            add(b,label(hit.isEmpty()?"No threshold match in available readings.":hit,13,CYAN,false),4);
            add(b,control("Remove watch",()->{WeatherWatches.rules(this).edit().remove(id).apply();WeatherWatches.schedule(this);message("Watch removed.");list.dismiss();watches(index,event);}),5);
        }catch(Exception ignored){}
        add(b,label("Personal notifications are checked periodically while connected. Official alerts appear separately on your city card.",12,MUTED,false),12);
        showPopDialog(list);
    }
    private String eventForecast(Weather w,JSONObject r) {
        double wind=Double.NaN,rain=Double.NaN;int known=0;
        long start=Math.max(System.currentTimeMillis(),r.optLong("start")),end=r.optLong("end"),covered=0;
        if(end<=start)return "Event finished.";
        for(int i=0;i<ForecastPlanner.count(w);i++){
            long t=ForecastPlanner.millis(w,i); long overlap=Math.min(end,t+ForecastPlanner.HOUR)-Math.max(start,t);
            if(overlap<=0)continue;
            double a=ForecastPlanner.n(w,"rain",i),b=ForecastPlanner.n(w,"wind",i);
            if(!Double.isFinite(a+b))continue;
            rain=known==0?a:Math.max(rain,a);wind=known==0?b:Math.max(wind,b);known++;covered+=overlap;
        }
        return known==0?"Waiting for hourly coverage.":(covered<end-start?"Partial coverage · ":"")+"Peak hourly rain "+ForecastPlanner.num(rain)+" mm · wind "+ForecastPlanner.num(wind)+" km/h · MET Norway";
    }
    private void editWatch(int index,boolean event){
        Weather.City city=cities.get(index).city;
        LinearLayout b=form();EditText venue=new EditText(this);venue.setTextColor(TEXT);venue.setHintTextColor(MUTED);
        if(event){venue.setHint("Venue or event name");add(b,venue,0);}
        String[] metrics=event?new String[]{WeatherWatches.METRICS[0],WeatherWatches.METRICS[1]}:WeatherWatches.METRICS;
        int[] metric={0}; TextView type=button(metrics[0],FROST,TEXT);
        action(type,"Choose threshold measurement",()->dialog().setItems(metrics,(d,i)->{metric[0]=i;type.setText(metrics[i]);}).show());add(b,type,6);
        add(b,label("Notify at or above",13,MUTED,true),8);
        EditText limit=new EditText(this);limit.setTextColor(TEXT);limit.setInputType(8194);limit.setText("1");add(b,limit,3);
        long now=System.currentTimeMillis();long[] times={now+ForecastPlanner.HOUR,now+3*ForecastPlanner.HOUR};
        int[] hours={7,20};
        if(event){moment(b,"Starts (IST)",times,0);moment(b,"Ends (IST)",times,1);}
        else for(int j=0;j<2;j++){
            final int i=j;String title=i==0?"From":"Until";
            TextView time=button(title+" "+hours[i]+":00 IST",FROST,TEXT);
            action(time,title,()->{String[] options=new String[24];for(int k=0;k<24;k++)options[k]=String.format(Locale.ENGLISH,"%02d:00",k);
                dialog().setItems(options,(d,k)->{hours[i]=k;time.setText(title+" "+options[k]+" IST");}).show();});add(b,time,5);
        }
        AlertDialog editor=dialog().setTitle(event?"New event · "+city.name:"New alert · "+city.name).setView(wrapped(b))
            .setPositiveButton("Save",null).setNegativeButton("Cancel",null).create();
        showPopDialog(editor);editor.getButton(-1).setOnClickListener(v->{
            try{
                double threshold=Double.parseDouble(limit.getText().toString());
                if(!Double.isFinite(threshold)||threshold<=0)throw new Exception();
                String name=venue.getText().toString().trim();
                if(event && (name.isEmpty()||times[1]<=times[0]||times[1]<=System.currentTimeMillis())){
                    message("Enter a venue and an end time after the start and current time.");return;}
                JSONObject r=new JSONObject().put("city",city.toJson()).put("metric",metric[0]).put("limit",threshold)
                    .put("label",event?name+" · "+city.name:"Personal alert · "+city.name).put("from",hours[0]).put("to",hours[1]);
                if(event)r.put("start",times[0]).put("end",times[1]);
                WeatherWatches.rules(this).edit().putString(java.util.UUID.randomUUID().toString(),r.toString()).apply();
                WeatherWatches.schedule(this);editor.dismiss();watches(index,event);message("Watch saved.");
                if(Build.VERSION.SDK_INT>=33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},301);
            }catch(Exception e){message("Enter a positive numeric threshold.");}
        });
    }
    private void digest(){
        List<Integer> pages=forecastPages();String[] names=new String[pages.size()];boolean[] selected=new boolean[names.length];
        for(int i=0;i<names.length;i++){names[i]=cities.get(pages.get(i)).city.name;selected[i]=i==0;}
        dialog().setTitle("Household weather digest").setMultiChoiceItems(names,selected,(d,i,on)->selected[i]=on)
            .setPositiveButton("Preview",(d,b)->{
                StringBuilder s=new StringBuilder();
                for(int i=0;i<names.length;i++)if(selected[i]){
                    CitySlot slot=cities.get(pages.get(i));String line=null;
                    if(alertFeed!=null)for(DisasterAlerts.Alert a:alertFeed.alerts)
                        if(a.expires.isAfter(Instant.now()) && a.matches(slot.city)){line=a.headline+" · "+a.sender+" · until "+ForecastPlanner.at(a.expires.toEpochMilli())+" IST";break;}
                    if(line==null && slot.forecast!=null)line=ForecastPlanner.travel(slot.forecast,System.currentTimeMillis())+"\n"+changes(slot,false);
                    s.append(names[i]).append("\n").append(line==null?"Forecast unavailable.":line).append("\n\n");
                }
                if(s.length()==0){message("Select at least one city.");return;}
                String text=getString(R.string.app_name)+" · Household digest\n"+ForecastPlanner.at(System.currentTimeMillis())+" IST\n\n"+s.toString().trim();
                dialog().setTitle("Share preview").setMessage(text).setPositiveButton("Share",(v,k)->DigestShare.send(this,text))
                    .setNegativeButton("Cancel",null).show();
            }).setNegativeButton("Cancel",null).show();
    }

    private int dp(float amount) {
        return Math.round(amount * getResources().getDisplayMetrics().density);
    }
}
