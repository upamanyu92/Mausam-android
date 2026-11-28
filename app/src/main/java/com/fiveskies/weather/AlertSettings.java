package com.fiveskies.weather;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** What the user has subscribed to, and how and where notifications are delivered. */
final class AlertSettings implements AlertRules.Source {
    static final String STORE = "alert_subs";
    static final int[] DAILY_LIMITS = {3, 5, 8, 15};
    private final SharedPreferences prefs;
    private final SharedPreferences cities;

    AlertSettings(Context c) {
        prefs = c.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        cities = c.getSharedPreferences("weather", Context.MODE_PRIVATE);
    }

    @Override public boolean on(AlertKind kind) { return prefs.getBoolean("on_" + kind.id, false); }

    void setOn(AlertKind kind, boolean on) { prefs.edit().putBoolean("on_" + kind.id, on).apply(); }

    int index(AlertKind kind, int param) {
        AlertKind.Param p = kind.params[param];
        int i = prefs.getInt("p_" + kind.id + "_" + param, p.defaultIndex);
        return i < 0 || i >= p.values.length ? p.defaultIndex : i;
    }

    void setIndex(AlertKind kind, int param, int index) { prefs.edit().putInt("p_" + kind.id + "_" + param, index).apply(); }

    @Override public double value(AlertKind kind, int param) { return kind.params[param].values[index(kind, param)]; }

    int count() {
        int n = 0;
        for (AlertKind kind : AlertKind.values()) if (on(kind)) n++;
        return n;
    }

    /** Subscribes to a sensible starter set. */
    void recommended() {
        AlertKind[] starter = {AlertKind.OFFICIAL, AlertKind.SEVERE, AlertKind.RAIN_START, AlertKind.MORNING, AlertKind.AQI};
        for (AlertKind kind : AlertKind.values()) setOn(kind, false);
        for (AlertKind kind : starter) setOn(kind, true);
    }

    void allOff() { for (AlertKind kind : AlertKind.values()) setOn(kind, false); }

    // Quiet hours: non-urgent notifications wait until they end.
    int quietStart() { return prefs.getInt("quiet_start", 22); }
    int quietEnd() { return prefs.getInt("quiet_end", 6); }
    void setQuiet(int start, int end) { prefs.edit().putInt("quiet_start", start).putInt("quiet_end", end).apply(); }

    boolean quiet(int hour) {
        int start = quietStart(), end = quietEnd();
        if (start == end) return false;
        return start < end ? hour >= start && hour < end : hour >= start || hour < end;
    }

    int dailyLimit() { return prefs.getInt("daily_limit", 8); }
    void setDailyLimit(int limit) { prefs.edit().putInt("daily_limit", limit).apply(); }

    /** Saved cities that can be notified about. The current location is never used in the background. */
    List<Weather.City> savedCities() {
        List<Weather.City> list = new ArrayList<>();
        int count = cities.getInt("slot_count", 0);
        int current = Weather.cities().length;
        for (int i = 0; i < count; i++) {
            if (i == current) continue;
            String json = cities.getString("city_" + i, null);
            if (json == null || json.isEmpty()) continue;
            try { list.add(Weather.City.fromJson(json)); } catch (Exception ignored) { }
        }
        return list;
    }

    static String key(Weather.City city) { return String.format(Locale.US, "%.4f,%.4f", city.latitude, city.longitude); }

    /** Keys of cities the user opted out of. Everything is on by default. */
    Set<String> excluded() { return new HashSet<>(prefs.getStringSet("excluded_cities", new HashSet<>())); }

    void setExcluded(Set<String> keys) { prefs.edit().putStringSet("excluded_cities", keys).apply(); }

    List<Weather.City> selectedCities() {
        Set<String> excluded = excluded();
        List<Weather.City> list = new ArrayList<>();
        for (Weather.City city : savedCities()) if (!excluded.contains(key(city))) list.add(city);
        return list;
    }

    // Delivery bookkeeping: what has been sent, so nothing repeats.
    private SharedPreferences sent(Context c) { return c.getSharedPreferences("alert_delivery", Context.MODE_PRIVATE); }

    boolean alreadySent(Context c, String key) { return sent(c).contains("k:" + key); }

    int sentOn(Context c, String day) { return sent(c).getInt("n:" + day, 0); }

    void markSent(Context c, String key, String day, boolean counts, long now) {
        SharedPreferences.Editor e = sent(c).edit().putLong("k:" + key, now);
        if (counts) e.putInt("n:" + day, sentOn(c, day) + 1);
        // Forget old entries so the file stays small.
        for (java.util.Map.Entry<String, ?> entry : sent(c).getAll().entrySet()) {
            if (entry.getKey().startsWith("k:") && entry.getValue() instanceof Long
                    && now - (Long) entry.getValue() > 3 * 24 * 3600_000L) e.remove(entry.getKey());
        }
        e.apply();
    }
}
