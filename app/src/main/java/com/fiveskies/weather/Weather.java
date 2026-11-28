package com.fiveskies.weather;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

final class Weather {
    static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    static final String LICENSE = "https://api.met.no/license_data.html";
    static final long MIN_CACHE_MS = 3 * 60 * 60 * 1000L;
    private static final String API = "https://api.met.no/weatherapi/";
    private static final String USER_AGENT = AppInfo.USER_AGENT;

    static final class City {
        final String name, region, district;
        final double latitude, longitude;
        volatile int placeId;

        City(String name, String region, double latitude, double longitude) {
            this(name, region, "", latitude, longitude);
        }

        City(String name, String region, String district, double latitude, double longitude) {
            this(name, region, district, latitude, longitude, 0);
        }

        City(String name, String region, String district, double latitude, double longitude, int placeId) {
            this.placeId = placeId;
            this.name = name;
            this.region = region;
            this.district = district;
            this.latitude = latitude;
            this.longitude = longitude;
        }

        String location() { return district.isEmpty() || district.equals(name) ? region : district + ", " + region; }

        JSONObject toJson() throws JSONException {
            return new JSONObject().put("name", name).put("region", region).put("district", district)
                .put("placeId", placeId).put("latitude", latitude).put("longitude", longitude);
        }

        static City fromJson(String data) throws JSONException {
            JSONObject city = new JSONObject(data);
            return new City(city.getString("name"), city.getString("region"), city.optString("district"),
                city.getDouble("latitude"), city.getDouble("longitude"), city.optInt("placeId"));
        }

        boolean samePlace(City other) {
            if (other == null) return false;
            return name.equalsIgnoreCase(other.name)
                && Math.abs(latitude - other.latitude) < 0.03 && Math.abs(longitude - other.longitude) < 0.03
                || Double.compare(latitude, other.latitude) == 0 && Double.compare(longitude, other.longitude) == 0;
        }
    }

    private static final City[] CITIES = {
        new City("Bhubaneswar", "Odisha", "", 20.2961, 85.8245, 1275817),
        new City("Delhi", "Delhi", "", 28.6139, 77.2090, 1273294),
        new City("Mumbai", "Maharashtra", "", 19.0760, 72.8777, 1275339),
        new City("Bengaluru", "Karnataka", "", 12.9716, 77.5946, 1277333),
        new City("Kolkata", "West Bengal", "", 22.5726, 88.3639, 1275004)
    };

    final JSONObject current, hourly, daily;
    final int hour;
    final long savedAt, refreshAt;
    final Instant updatedAt;
    final String payload, sunrise, sunset;

    Weather(String payload, long savedAt, long refreshAt, Instant now) throws JSONException {
        JSONObject stored = new JSONObject(payload);
        JSONObject properties = stored.getJSONObject("forecast").getJSONObject("properties");
        JSONArray series = properties.getJSONArray("timeseries");
        if (series.length() == 0) throw new JSONException("Forecast contains no times");
        this.payload = payload;
        this.savedAt = savedAt;
        this.refreshAt = refreshAt;
        updatedAt = Instant.parse(properties.getJSONObject("meta").getString("updated_at"));

        LocalDate today = now.atZone(IST).toLocalDate();
        JSONObject sun = stored.optJSONObject("sun");
        sunrise = sunTime(sun, "sunrise", today);
        sunset = sunTime(sun, "sunset", today);
        JSONArray times = new JSONArray(), temperatures = new JSONArray(), codes = new JSONArray();
        JSONArray daylight = new JSONArray(), rain = new JSONArray();
        JSONArray wind = new JSONArray(), bearing = new JSONArray(), humidity = new JSONArray();
        Map<LocalDate, Day> days = new LinkedHashMap<>();
        int active = 0;
        for (int i = 0; i < series.length(); i++) {
            JSONObject point = series.getJSONObject(i);
            Instant instant = Instant.parse(point.getString("time"));
            ZonedDateTime local = instant.atZone(IST);
            if (!instant.isAfter(now)) active = i;
            JSONObject data = point.getJSONObject("data");
            JSONObject details = data.getJSONObject("instant").getJSONObject("details");
            double temperature = details.optDouble("air_temperature");
            JSONObject oneHour = data.optJSONObject("next_1_hours");
            JSONObject sixHours = data.optJSONObject("next_6_hours");
            String symbol = symbol(oneHour != null ? oneHour : sixHours);
            int code = weatherCode(symbol);
            times.put(local.toLocalDateTime().toString());
            temperatures.put(jsonNumber(temperature));
            codes.put(code);
            daylight.put(symbol.endsWith("_night") ? 0 : 1);
            rain.put(jsonNumber(periodNumber(oneHour, "precipitation_amount")));
            wind.put(jsonNumber(details.optDouble("wind_speed") * 3.6));
            bearing.put(jsonNumber(details.optDouble("wind_from_direction")));
            humidity.put(jsonNumber(details.optDouble("relative_humidity")));

            LocalDate date = local.toLocalDate();
            Day day = days.get(date);
            if (day == null) {
                day = new Day();
                days.put(date, day);
            }
            boolean sameDayRange = local.plusHours(6).toLocalDate().equals(date);
            day.include(local.toLocalDateTime(), temperature, code,
                details.optDouble("ultraviolet_index_clear_sky"), sameDayRange ? sixHours : null);
        }

        hour = active;
        JSONObject activeData = series.getJSONObject(active).getJSONObject("data");
        current = activeData.getJSONObject("instant").getJSONObject("details");
        current.getDouble("air_temperature");
        hourly = new JSONObject().put("time", times).put("temperature", temperatures)
            .put("code", codes).put("daylight", daylight).put("rain", rain)
            .put("wind", wind).put("bearing", bearing).put("humidity", humidity);
        LocalDate forecastDay = Instant.parse(series.getJSONObject(active).getString("time"))
            .atZone(IST).toLocalDate();
        daily = dailyForecast(days, forecastDay.isBefore(today) && !days.containsKey(today) ? forecastDay : today);
    }

    private static JSONObject dailyForecast(Map<LocalDate, Day> days, LocalDate today) throws JSONException {
        JSONArray dates = new JSONArray(), highs = new JSONArray(), lows = new JSONArray();
        JSONArray codes = new JSONArray(), uv = new JSONArray(), partial = new JSONArray();
        for (Map.Entry<LocalDate, Day> entry : days.entrySet()) {
            LocalDate date = entry.getKey();
            Day day = entry.getValue();
            if (date.isBefore(today) || dates.length() == 10) continue;
            dates.put(date.toString());
            highs.put(jsonNumber(day.high));
            lows.put(jsonNumber(day.low));
            codes.put(day.code);
            uv.put(jsonNumber(day.uv));
            partial.put(day.firstHour >= 6);
        }
        return new JSONObject().put("time", dates).put("high", highs).put("low", lows)
            .put("code", codes).put("uv", uv).put("partial", partial);
    }

    private static final class Day {
        double high = Double.NaN, low = Double.NaN, uv = Double.NaN;
        int code = -1, noonDistance = Integer.MAX_VALUE, firstHour = 24;

        void include(LocalDateTime time, double temperature, int weather, double uvIndex, JSONObject range) {
            firstHour = Math.min(firstHour, time.getHour());
            includeTemperature(temperature);
            includeTemperature(periodNumber(range, "air_temperature_max"));
            includeTemperature(periodNumber(range, "air_temperature_min"));
            if (Double.isFinite(uvIndex)) uv = Double.isNaN(uv) ? uvIndex : Math.max(uv, uvIndex);
            int distance = Math.abs(time.getHour() * 60 + time.getMinute() - 12 * 60);
            if (weather >= 0 && distance < noonDistance) {
                noonDistance = distance;
                code = weather;
            }
        }

        private void includeTemperature(double value) {
            if (Double.isFinite(value)) {
                high = Double.isNaN(high) ? value : Math.max(high, value);
                low = Double.isNaN(low) ? value : Math.min(low, value);
            }
        }
    }

    static Weather fetch(City city, Weather previous) throws Exception {
        String coordinates = String.format(Locale.US, "lat=%.4f&lon=%.4f", city.latitude, city.longitude);
        Reply forecast = request("locationforecast/2.0/complete?" + coordinates);
        long now = System.currentTimeMillis();
        long refreshAt = Math.max(now + MIN_CACHE_MS, forecast.expiresAt);
        JSONObject combined = new JSONObject().put("forecast", forecast.data);
        LocalDate date = Instant.ofEpochMilli(now).atZone(IST).toLocalDate();
        JSONObject sun = previous == null ? null : new JSONObject(previous.payload).optJSONObject("sun");
        if (sunTime(sun, "sunrise", date).isEmpty() || sunTime(sun, "sunset", date).isEmpty()) {
            try {
                sun = request("sunrise/3.0/sun?" + coordinates + "&date=" + date + "&offset=%2B05%3A30")
                    .data.getJSONObject("properties");
            } catch (IOException | JSONException error) {
                // Sunrise is optional and can fail independently of the forecast.
                sun = null;
            }
        }
        if (sun != null) combined.put("sun", sun);
        return new Weather(combined.toString(), now, refreshAt, Instant.now());
    }

    private static Reply request(String route) throws IOException, JSONException {
        return get(API + route);
    }

    static JSONObject supplemental(String endpoint) throws IOException, JSONException {
        return get(endpoint).data;
    }

    private static Reply get(String endpoint) throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(endpoint).toURL().openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setRequestProperty("User-Agent", USER_AGENT);
        try {
            int status = connection.getResponseCode();
            if (status != 200 && status != 203) throw new IOException("MET Weather API HTTP " + status);
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                    if (output.size() > 512_000) throw new IOException("Forecast response exceeds limit");
                }
                return new Reply(new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8)),
                    connection.getExpiration());
            }
        } finally {
            connection.disconnect();
        }
    }

    private static final class Reply {
        final JSONObject data;
        final long expiresAt;

        Reply(JSONObject data, long expiresAt) {
            this.data = data;
            this.expiresAt = expiresAt;
        }
    }

    private static String sunTime(JSONObject sun, String event, LocalDate date) {
        JSONObject value = sun == null ? null : sun.optJSONObject(event);
        String time = value == null ? "" : value.optString("time", "");
        if (time.isEmpty()) return "";
        ZonedDateTime local = OffsetDateTime.parse(time).atZoneSameInstant(IST);
        return date.equals(local.toLocalDate()) ? local.toLocalDateTime().toString() : "";
    }

    private static String symbol(JSONObject period) {
        JSONObject summary = period == null ? null : period.optJSONObject("summary");
        return summary == null ? "" : summary.optString("symbol_code");
    }

    private static int weatherCode(String symbol) {
        if (symbol.contains("thunder")) return 95;
        if (symbol.contains("sleet")) return 66;
        if (symbol.contains("snow")) return 71;
        if (symbol.contains("rainshowers")) return 80;
        if (symbol.contains("rain")) return 61;
        if (symbol.equals("fog")) return 45;
        if (symbol.startsWith("partlycloudy")) return 2;
        if (symbol.startsWith("cloudy")) return 3;
        if (symbol.startsWith("fair")) return 1;
        if (symbol.startsWith("clearsky")) return 0;
        return -1;
    }

    private static double periodNumber(JSONObject period, String key) {
        JSONObject details = period == null ? null : period.optJSONObject("details");
        return details == null ? Double.NaN : details.optDouble(key);
    }

    private static Object jsonNumber(double number) {
        return Double.isFinite(number) ? number : JSONObject.NULL;
    }

    /**
     * Forecast temperature at {@code nowMillis}, interpolated between the current and next hourly points.
     * Using the hour-start value alone can be up to an hour stale.
     */
    double temperatureAt(long nowMillis) {
        double start = number(hourly, "temperature", hour);
        if (!Double.isFinite(start)) return current.optDouble("air_temperature");
        int count = hourly.optJSONArray("time").length();
        if (hour + 1 >= count) return start;
        double end = number(hourly, "temperature", hour + 1);
        if (!Double.isFinite(end)) return start;
        long from = LocalDateTime.parse(time(hourly, "time", hour)).atZone(IST).toInstant().toEpochMilli();
        long to = LocalDateTime.parse(time(hourly, "time", hour + 1)).atZone(IST).toInstant().toEpochMilli();
        if (to <= from) return start;
        double fraction = Math.max(0, Math.min(1, (nowMillis - from) / (double) (to - from)));
        return start + (end - start) * fraction;
    }

    static double number(JSONObject section, String field, int index) {
        JSONArray values = section.optJSONArray(field);
        return values == null ? Double.NaN : values.optDouble(index, Double.NaN);
    }

    static String time(JSONObject section, String field, int index) {
        JSONArray values = section.optJSONArray(field);
        return values == null || values.isNull(index) ? "" : values.optString(index, "");
    }

    static int code(JSONObject section, String field, int index) {
        double value = number(section, field, index);
        return Double.isNaN(value) ? -1 : (int) value;
    }

    static String condition(int code) {
        switch (code) {
            case 0: return "Clear sky";
            case 1: return "Mostly clear";
            case 2: return "Partly cloudy";
            case 3: return "Overcast";
            case 45: return "Fog";
            case 61: return "Rain";
            case 66: return "Sleet";
            case 71: return "Snow";
            case 80: return "Rain showers";
            case 95: return "Thunderstorm";
            default: return "Weather unavailable";
        }
    }

    static boolean snow(int code) { return code == 71; }

    boolean expired() { return System.currentTimeMillis() >= refreshAt; }

    static City[] cities() { return CITIES.clone(); }
}
