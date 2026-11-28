package com.fiveskies.weather;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Runs in the background: gathers data for subscribed alerts, applies delivery rules and posts notifications. */
final class AlertEngine {
    private static final long FORECAST_MAX_AGE = 12 * 3600_000L;
    private static final long AQI_TTL = 60 * 60_000L;

    private AlertEngine() { }

    /** One notification channel per category so each can also be muted in Android settings. */
    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        for (AlertKind.Category category : AlertKind.Category.values()) {
            nm.createNotificationChannel(new NotificationChannel(category.channel, category.channelName, category.importance));
        }
    }

    static void run(Context c) {
        AlertSettings settings = new AlertSettings(c);
        if (settings.count() == 0) return;
        long now = System.currentTimeMillis();
        List<AlertRules.Candidate> due = new ArrayList<>();
        List<Weather.City> cities = settings.selectedCities();

        boolean needsForecast = false;
        for (AlertKind kind : AlertKind.values()) {
            if (kind != AlertKind.OFFICIAL && kind != AlertKind.AQI && settings.on(kind)) needsForecast = true;
        }
        for (Weather.City city : cities) {
            if (Thread.currentThread().isInterrupted()) return;
            if (needsForecast) {
                try { due.addAll(AlertRules.forecast(settings, city, forecast(c, city, now), now)); } catch (Exception ignored) { }
            }
            if (settings.on(AlertKind.AQI)) {
                try { due.addAll(AlertRules.airQuality(settings, city, airQuality(c, city, now), now)); } catch (Exception ignored) { }
            }
        }
        if (settings.on(AlertKind.OFFICIAL) && !cities.isEmpty()) {
            try {
                DisasterAlerts feed = DisasterAlerts.fetch();
                for (Weather.City city : cities) due.addAll(AlertRules.official(settings, city, feed.alerts, now));
            } catch (Exception ignored) { /* Try again at the next check. */ }
        }
        int sent = deliver(c, settings, due, now);
        android.util.Log.i("Mausam", "Alerts checked: " + cities.size() + " cities, " + due.size() + " due, " + sent + " sent");
    }

    /** Posts a sample notification so the user can confirm that permission and channels work. Returns false if blocked. */
    static boolean sendTest(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        channels(c);
        NotificationChannel channel = nm.getNotificationChannel(AlertKind.Category.RAIN.channel);
        if (!nm.areNotificationsEnabled() || channel == null || channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return false;
        PendingIntent open = PendingIntent.getActivity(c, 7, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String text = "This is how a rain alert looks. Rain expected around 6:00 PM (1.2 mm/h). Take an umbrella.";
        nm.notify(7, new Notification.Builder(c, channel.getId()).setSmallIcon(R.drawable.ic_stat_weather)
            .setContentTitle("Test · Rain in about 40 min").setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build());
        return true;
    }

    /** Uses a cached forecast until MET Norway says it is stale, so background checks stay light. */
    private static Weather forecast(Context c, Weather.City city, long now) throws Exception {
        SharedPreferences cache = c.getSharedPreferences("alert_cache", Context.MODE_PRIVATE);
        String key = AlertSettings.key(city);
        String payload = cache.getString("f:" + key, null);
        long saved = cache.getLong("fs:" + key, 0), refresh = cache.getLong("fr:" + key, 0);
        if (payload != null && now < refresh) {
            try { return new Weather(payload, saved, refresh, Instant.now()); } catch (Exception ignored) { }
        }
        try {
            Weather fresh = Weather.fetch(city, null);
            cache.edit().putString("f:" + key, fresh.payload).putLong("fs:" + key, fresh.savedAt)
                .putLong("fr:" + key, fresh.refreshAt).apply();
            return fresh;
        } catch (Exception error) {
            if (payload != null && now - saved < FORECAST_MAX_AGE) return new Weather(payload, saved, refresh, Instant.now());
            throw error;
        }
    }

    private static double airQuality(Context c, Weather.City city, long now) throws Exception {
        SharedPreferences cache = c.getSharedPreferences("alert_cache", Context.MODE_PRIVATE);
        String key = "a:" + AlertSettings.key(city);
        if (now - cache.getLong(key + ":t", 0) < AQI_TTL) return Double.longBitsToDouble(cache.getLong(key, Double.doubleToLongBits(Double.NaN)));
        if (city.placeId == 0) {
            for (Weather.City candidate : CityCatalog.search(c, city.name)) {
                if (city.samePlace(candidate)) { city.placeId = candidate.placeId; break; }
            }
        }
        double aqi = Double.NaN;
        ProviderReadings.Reading reading = ProviderReadings.fetch(WeatherProviders.Link.PLUME, city, "");
        String prefix = "Plume AQI ";
        if (reading != null && reading.recent() && reading.title.startsWith(prefix)) {
            aqi = Double.parseDouble(reading.title.substring(prefix.length()).trim());
        }
        cache.edit().putLong(key, Double.doubleToLongBits(aqi)).putLong(key + ":t", now).apply();
        return aqi;
    }

    private static final class Item {
        final AlertKind kind;
        final String title;
        final StringBuilder text = new StringBuilder();
        final List<String> keys = new ArrayList<>();
        int lines;

        Item(AlertKind kind, String title) { this.kind = kind; this.title = title; }
    }

    static int deliver(Context c, AlertSettings settings, List<AlertRules.Candidate> due, long now) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (!nm.areNotificationsEnabled() || due.isEmpty()) return 0;
        channels(c);
        int sentCount = 0;
        ZonedDateTime z = Instant.ofEpochMilli(now).atZone(Weather.IST);
        String day = z.toLocalDate().toString();

        // Briefs for several cities become one notification with a line per city.
        Map<String, Item> items = new LinkedHashMap<>();
        for (AlertRules.Candidate candidate : due) {
            if (settings.alreadySent(c, candidate.key)) continue;
            String id = candidate.grouped ? "group|" + candidate.kind.id + "|" + day : candidate.key;
            Item item = items.get(id);
            if (item == null) { item = new Item(candidate.kind, candidate.title); items.put(id, item); }
            if (item.lines++ > 0) item.text.append('\n');
            item.text.append(candidate.text);
            item.keys.add(candidate.key);
        }

        // Urgent items first so they are never crowded out by the daily limit.
        List<Item> ordered = new ArrayList<>();
        for (Item item : items.values()) if (item.kind.urgent()) ordered.add(item);
        for (Item item : items.values()) if (!item.kind.urgent()) ordered.add(item);

        for (Item item : ordered) {
            boolean urgent = item.kind.urgent();
            if (!urgent && settings.quiet(z.getHour())) continue;
            if (!urgent && settings.sentOn(c, day) >= settings.dailyLimit()) continue;
            NotificationChannel channel = nm.getNotificationChannel(item.kind.category.channel);
            if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) continue;
            PendingIntent open = PendingIntent.getActivity(c, item.keys.get(0).hashCode(),
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            String text = item.text.toString();
            String firstLine = text.contains("\n") ? text.substring(0, text.indexOf('\n')) : text;
            Notification.Builder builder = new Notification.Builder(c, item.kind.category.channel)
                .setSmallIcon(R.drawable.ic_stat_weather).setContentTitle(item.title).setContentText(firstLine)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true)
                .setCategory(urgent ? Notification.CATEGORY_ALARM : Notification.CATEGORY_RECOMMENDATION);
            nm.notify(item.keys.get(0).hashCode(), builder.build());
            for (int i = 0; i < item.keys.size(); i++) settings.markSent(c, item.keys.get(i), day, i == 0 && !urgent, now);
            sentCount++;
        }
        return sentCount;
    }
}
