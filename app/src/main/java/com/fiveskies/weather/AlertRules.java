package com.fiveskies.weather;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;

/**
 * Decides which notifications are due for a city, from its forecast and the user's subscriptions.
 * Pure logic with no Android dependencies, so it can be tested without a device.
 */
final class AlertRules {
    interface Source {
        boolean on(AlertKind kind);
        double value(AlertKind kind, int param);
    }

    /** A notification that is due. {@code key} makes it fire once per event, not on every check. */
    static final class Candidate {
        final AlertKind kind;
        final String key, title, text;
        /** Briefs for several cities are merged into one notification. */
        final boolean grouped;

        Candidate(AlertKind kind, String key, String title, String text, boolean grouped) {
            this.kind = kind;
            this.key = key;
            this.title = title;
            this.text = text;
            this.grouped = grouped;
        }
    }

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final long HOUR = ForecastPlanner.HOUR;
    private static final double WET = 0.5;

    static String clock(long millis) { return Instant.ofEpochMilli(millis).atZone(Weather.IST).format(CLOCK); }

    private static String hourLabel(int h) { return (h % 12 == 0 ? 12 : h % 12) + (h < 12 || h == 24 ? " AM" : " PM"); }

    private static String deg(double t) { return Math.round(t) + "°"; }

    private static int dayIndex(Weather w, LocalDate date) {
        JSONArray days = w.daily.optJSONArray("time");
        for (int i = 0; days != null && i < days.length(); i++) if (date.toString().equals(days.optString(i))) return i;
        return -1;
    }

    private static boolean between(int hour, int from, int toExclusive) { return hour >= from && hour < toExclusive; }

    private static LocalDateTime local(Weather w, int i) { return LocalDateTime.parse(Weather.time(w.hourly, "time", i)); }

    /** Alerts that come from a city's forecast. */
    static List<Candidate> forecast(Source s, Weather.City city, Weather w, long now) {
        List<Candidate> out = new ArrayList<>();
        if (w == null || now - w.savedAt > 12 * HOUR) return out;
        int cur = ForecastPlanner.covering(w, now);
        if (cur < 0) return out;
        int count = ForecastPlanner.count(w);
        ZonedDateTime z = Instant.ofEpochMilli(now).atZone(Weather.IST);
        LocalDate today = z.toLocalDate();
        int hour = z.getHour();
        String day = today.toString();
        String name = city.name;

        if (s.on(AlertKind.SEVERE)) {
            for (int j = cur; j < count && ForecastPlanner.millis(w, j) < now + 3 * HOUR; j++) {
                if (Weather.code(w.hourly, "code", j) == 95) {
                    long t = Math.max(now, ForecastPlanner.millis(w, j));
                    out.add(new Candidate(AlertKind.SEVERE, "severe|" + AlertSettings.key(city) + "|" + day,
                        "Thunderstorm soon · " + name, "Thunderstorm expected around " + clock(t) + " in " + name
                        + ". Stay indoors and away from open ground and tall trees.", false));
                    break;
                }
            }
        }

        if (s.on(AlertKind.RAIN_START)) {
            double threshold = s.value(AlertKind.RAIN_START, 0);
            double now1 = ForecastPlanner.n(w, "rain", cur);
            if (!(now1 >= threshold)) {
                for (int j = cur + 1; j < count && ForecastPlanner.millis(w, j) < now + 3 * HOUR + HOUR; j++) {
                    double rain = ForecastPlanner.n(w, "rain", j);
                    if (rain >= threshold) {
                        long start = ForecastPlanner.millis(w, j);
                        long minutes = Math.max(5, (start - now) / 60000);
                        String when = minutes <= 90 ? "in about " + (Math.round(minutes / 5.0) * 5) + " min" : "around " + clock(start);
                        out.add(new Candidate(AlertKind.RAIN_START, "rainstart|" + AlertSettings.key(city) + "|" + start,
                            "Rain " + when + " · " + name, "Rain expected " + when + " in " + name + " ("
                            + ForecastPlanner.num(rain) + " mm/h). Take an umbrella.", false));
                        break;
                    }
                }
            }
        }

        if (s.on(AlertKind.RAIN_STOP) && ForecastPlanner.n(w, "rain", cur) >= WET) {
            for (int j = cur + 1; j < count && ForecastPlanner.millis(w, j) < now + 6 * HOUR; j++) {
                double rain = ForecastPlanner.n(w, "rain", j);
                if (rain < 0.2) {
                    long stop = ForecastPlanner.millis(w, j);
                    out.add(new Candidate(AlertKind.RAIN_STOP, "rainstop|" + AlertSettings.key(city) + "|" + stop,
                        "Rain easing · " + name, "Rain in " + name + " should ease around " + clock(stop) + ".", false));
                    break;
                }
            }
        }

        if (s.on(AlertKind.WIND)) {
            double threshold = s.value(AlertKind.WIND, 0), peak = 0;
            long at = 0;
            for (int j = cur; j < count && ForecastPlanner.millis(w, j) < now + 6 * HOUR; j++) {
                double wind = ForecastPlanner.n(w, "wind", j);
                if (wind > peak) { peak = wind; at = Math.max(now, ForecastPlanner.millis(w, j)); }
            }
            if (peak >= threshold) {
                out.add(new Candidate(AlertKind.WIND, "wind|" + AlertSettings.key(city) + "|" + day,
                    "Strong wind · " + name, "Wind up to " + Math.round(peak) + " km/h around " + clock(at) + " in " + name
                    + ". Secure balcony items and drive carefully.", false));
            }
        }

        if (s.on(AlertKind.FOG)) {
            for (int j = cur; j < count && ForecastPlanner.millis(w, j) < now + 6 * HOUR; j++) {
                if (Weather.code(w.hourly, "code", j) == 45) {
                    long t = Math.max(now, ForecastPlanner.millis(w, j));
                    out.add(new Candidate(AlertKind.FOG, "fog|" + AlertSettings.key(city) + "|" + day,
                        "Fog · " + name, "Fog expected from " + clock(t) + " in " + name + ". Visibility may be low, so drive slowly.", false));
                    break;
                }
            }
        }

        int d0 = dayIndex(w, today);

        if (s.on(AlertKind.MORNING) && hour == (int) s.value(AlertKind.MORNING, 0) && d0 >= 0) {
            double hi = Weather.number(w.daily, "high", d0), lo = Weather.number(w.daily, "low", d0);
            String cond = Weather.condition(Weather.code(w.daily, "code", d0)).toLowerCase(Locale.ENGLISH);
            long rainAt = -1;
            for (int j = cur; j < count && ForecastPlanner.millis(w, j) < now + 12 * HOUR; j++) {
                if (ForecastPlanner.n(w, "rain", j) >= WET) { rainAt = Math.max(now, ForecastPlanner.millis(w, j)); break; }
            }
            String advice = rainAt >= 0 ? "Take an umbrella." : hi >= 38 ? "Hot: drink water and avoid the midday sun."
                : lo <= 8 ? "Chilly: wear a jacket." : "No umbrella needed.";
            out.add(new Candidate(AlertKind.MORNING, "morning|" + AlertSettings.key(city) + "|" + day, "Morning brief",
                name + ": " + cond + ", " + deg(hi) + " / " + deg(lo) + ". "
                + (rainAt >= 0 ? "Rain from " + clock(rainAt) + ". " : "") + advice, true));
        }

        if (s.on(AlertKind.EVENING) && hour == (int) s.value(AlertKind.EVENING, 0) && d0 >= 0 && dayIndex(w, today.plusDays(1)) == d0 + 1) {
            double hi0 = Weather.number(w.daily, "high", d0), hi1 = Weather.number(w.daily, "high", d0 + 1);
            double lo1 = Weather.number(w.daily, "low", d0 + 1);
            List<String> notes = new ArrayList<>();
            LocalDate tomorrow = today.plusDays(1);
            for (int j = cur; j < count; j++) {
                LocalDateTime t = local(w, j);
                if (t.toLocalDate().equals(tomorrow) && between(t.getHour(), 6, 22) && ForecastPlanner.n(w, "rain", j) >= WET) {
                    notes.add("rain from " + clock(ForecastPlanner.millis(w, j)));
                    break;
                }
            }
            if (hi1 - hi0 >= 5) notes.add("hotter, " + deg(hi1) + " (+" + Math.round(hi1 - hi0) + "°)");
            else if (hi0 - hi1 >= 5) notes.add("cooler, " + deg(hi1) + " (" + Math.round(hi1 - hi0) + "°)");
            else if (hi1 >= 40) notes.add("very hot, " + deg(hi1));
            if (lo1 <= 5) notes.add("cold morning, " + deg(lo1));
            if (!notes.isEmpty()) {
                out.add(new Candidate(AlertKind.EVENING, "evening|" + AlertSettings.key(city) + "|" + day, "Tomorrow heads-up",
                    name + ": " + String.join(", ", notes) + ".", true));
            }
        }

        if (s.on(AlertKind.WEEKEND) && z.getDayOfWeek() == DayOfWeek.FRIDAY && hour == (int) s.value(AlertKind.WEEKEND, 0)) {
            StringBuilder text = new StringBuilder(name + ": ");
            int shown = 0;
            for (int offset = 1; offset <= 2; offset++) {
                int d = dayIndex(w, today.plusDays(offset));
                if (d < 0) continue;
                if (shown++ > 0) text.append(" · ");
                text.append(offset == 1 ? "Sat " : "Sun ").append(deg(Weather.number(w.daily, "high", d))).append("/")
                    .append(deg(Weather.number(w.daily, "low", d))).append(" ")
                    .append(Weather.condition(Weather.code(w.daily, "code", d)).toLowerCase(Locale.ENGLISH));
            }
            if (shown > 0) out.add(new Candidate(AlertKind.WEEKEND, "weekend|" + AlertSettings.key(city) + "|" + day, "Weekend outlook", text.toString(), true));
        }

        if (s.on(AlertKind.COMMUTE) && z.getDayOfWeek().getValue() <= 5) {
            for (int p = 0; p < 2; p++) {
                int start = (int) s.value(AlertKind.COMMUTE, p);
                if (!between(hour, start - 3, start)) continue;
                double rain = 0, wind = 0;
                boolean thunder = false;
                for (int j = cur; j < count; j++) {
                    LocalDateTime t = local(w, j);
                    if (!t.toLocalDate().equals(today)) break;
                    if (!between(t.getHour(), start, start + 2)) continue;
                    rain = Math.max(rain, ForecastPlanner.n(w, "rain", j));
                    wind = Math.max(wind, ForecastPlanner.n(w, "wind", j));
                    thunder |= Weather.code(w.hourly, "code", j) == 95;
                }
                boolean wet = rain >= WET || thunder, windy = wind >= 35;
                if (!wet && !windy) continue;
                String window = hourLabel(start) + "–" + hourLabel(start + 2);
                String text = (wet ? (thunder ? "Thunderstorm" : "Rain up to " + ForecastPlanner.num(rain) + " mm/h") : "")
                    + (wet && windy ? " and " : "") + (windy ? "wind up to " + Math.round(wind) + " km/h" : "");
                text = text.substring(0, 1).toUpperCase(Locale.ENGLISH) + text.substring(1);
                out.add(new Candidate(AlertKind.COMMUTE, "commute|" + AlertSettings.key(city) + "|" + day + "|" + start,
                    (p == 0 ? "Morning" : "Evening") + " commute · " + name, text + " expected " + window + " in " + name
                    + ". " + (wet ? "Leave a little earlier and take an umbrella." : "Ride and drive carefully."), false));
            }
        }

        if (s.on(AlertKind.UV) && between(hour, 6, 12) && d0 >= 0) {
            double uv = Weather.number(w.daily, "uv", d0);
            if (uv >= s.value(AlertKind.UV, 0)) {
                out.add(new Candidate(AlertKind.UV, "uv|" + AlertSettings.key(city) + "|" + day, "High UV · " + name,
                    "Clear-sky UV index peaks near " + Math.round(uv) + " today in " + name
                    + ". Use sunscreen and a hat, and avoid the sun from 11 AM to 3 PM.", false));
            }
        }

        if (s.on(AlertKind.HEAT) && between(hour, 6, 13) && d0 >= 0) {
            double hi = Weather.number(w.daily, "high", d0);
            if (hi >= s.value(AlertKind.HEAT, 0)) {
                out.add(new Candidate(AlertKind.HEAT, "heat|" + AlertSettings.key(city) + "|" + day, "Heat · " + name,
                    "A high of " + deg(hi) + " is expected today in " + name + ". Drink water and avoid being outdoors from 12 to 4 PM.", false));
            }
        }

        if (s.on(AlertKind.COLD) && between(hour, 15, 24)) {
            double threshold = s.value(AlertKind.COLD, 0), low = Double.POSITIVE_INFINITY;
            long at = 0;
            for (int j = cur; j < count && ForecastPlanner.millis(w, j) < now + 14 * HOUR; j++) {
                double t = ForecastPlanner.n(w, "temperature", j);
                if (t < low) { low = t; at = ForecastPlanner.millis(w, j); }
            }
            if (low <= threshold) {
                out.add(new Candidate(AlertKind.COLD, "cold|" + AlertSettings.key(city) + "|" + day,
                    (low <= 2 ? "Frost risk · " : "Cold night · ") + name, "Down to " + deg(low) + " around " + clock(at) + " in " + name
                    + (low <= 2 ? ". Cover plants and protect outdoor pipes." : ". Keep warm tonight."), false));
            }
        }

        if (s.on(AlertKind.HUMIDITY) && between(hour, 17, 24)) {
            double threshold = s.value(AlertKind.HUMIDITY, 0), peak = 0;
            for (int j = cur; j < count && ForecastPlanner.millis(w, j) < now + 12 * HOUR; j++) {
                int h = local(w, j).getHour();
                if (h >= 21 || h < 6) peak = Math.max(peak, ForecastPlanner.n(w, "humidity", j));
            }
            if (peak >= threshold) {
                out.add(new Candidate(AlertKind.HUMIDITY, "humidity|" + AlertSettings.key(city) + "|" + day, "Muggy night · " + name,
                    "Humidity up to " + Math.round(peak) + "% tonight in " + name + ". Expect sticky, damp air that can disturb sleep and encourage mold.", false));
            }
        }

        if (s.on(AlertKind.GOLDEN) && !w.sunset.isEmpty() && Weather.code(w.hourly, "code", cur) <= 2) {
            try {
                long sunset = LocalDateTime.parse(w.sunset).atZone(Weather.IST).toInstant().toEpochMilli();
                long minutes = (sunset - now) / 60000;
                if (minutes > 0 && minutes <= (long) s.value(AlertKind.GOLDEN, 0)) {
                    out.add(new Candidate(AlertKind.GOLDEN, "golden|" + AlertSettings.key(city) + "|" + day, "Golden hour · " + name,
                        "Sunset at " + clock(sunset) + " in " + name + ", about " + minutes + " min away. The sky is clear enough for good light.", false));
                }
            } catch (Exception ignored) { /* Sunset is optional. */ }
        }
        return out;
    }

    /** Air quality, from a Plume AQI reading (NaN when unavailable). */
    static List<Candidate> airQuality(Source s, Weather.City city, double aqi, long now) {
        List<Candidate> out = new ArrayList<>();
        if (!s.on(AlertKind.AQI) || !(aqi >= s.value(AlertKind.AQI, 0))) return out;
        String level = aqi >= 300 ? "hazardous" : aqi >= 200 ? "very unhealthy" : aqi >= 150 ? "unhealthy" : "moderate";
        String advice = aqi >= 200 ? "Avoid outdoor activity and keep windows closed; consider a mask."
            : aqi >= 150 ? "Limit outdoor exercise. Children, older adults and people with asthma should stay indoors."
            : "Sensitive groups should reduce long outdoor activity.";
        String day = Instant.ofEpochMilli(now).atZone(Weather.IST).toLocalDate().toString();
        out.add(new Candidate(AlertKind.AQI, "aqi|" + AlertSettings.key(city) + "|" + day, "Air quality " + level + " · " + city.name,
            "Plume AQI is " + Math.round(aqi) + " in " + city.name + ". " + advice, false));
        return out;
    }

    /** Official NDMA warnings that cover this city and have not expired. */
    static List<Candidate> official(Source s, Weather.City city, List<DisasterAlerts.Alert> alerts, long now) {
        List<Candidate> out = new ArrayList<>();
        if (!s.on(AlertKind.OFFICIAL) || alerts == null) return out;
        for (DisasterAlerts.Alert alert : alerts) {
            if (!alert.expires.isAfter(Instant.ofEpochMilli(now)) || !alert.matches(city)) continue;
            String until = alert.expires.atZone(Weather.IST).format(DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH));
            out.add(new Candidate(AlertKind.OFFICIAL, "official|" + alert.id + "|" + AlertSettings.key(city),
                alert.event + " · " + city.name, alert.headline + "\nIssued by " + alert.sender + " · until " + until + " IST", false));
        }
        return out;
    }
}
