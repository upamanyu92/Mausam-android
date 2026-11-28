package com.fiveskies.weather;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.ZoneOffset;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

final class AdditionalWeather {
    final double temperature, visibility, windGust, rainChance, uv, precipitation, windSpeed, windBearing;
    final double humidity, pressure, cloud, feelsLike;
    final String description;
    final int conditionCode;
    final ZonedDateTime forecastTime, observedAt;

    private AdditionalWeather(double temperature, String description, int conditionCode, double visibility, double windGust,
                              double rainChance, double uv, ZonedDateTime forecastTime, double precipitation,
                              double windSpeed, double windBearing, ZonedDateTime observedAt,
                              double humidity, double pressure, double cloud, double feelsLike) {
        this.humidity = humidity;
        this.pressure = pressure;
        this.cloud = cloud;
        this.feelsLike = feelsLike;
        this.precipitation = precipitation;
        this.windSpeed = windSpeed;
        this.windBearing = windBearing;
        this.observedAt = observedAt;
        this.temperature = temperature;
        this.description = description;
        this.conditionCode = conditionCode;
        this.visibility = visibility;
        this.windGust = windGust;
        this.rainChance = rainChance;
        this.uv = uv;
        this.forecastTime = forecastTime;
    }

    static AdditionalWeather fetch(Weather.City city) throws IOException, JSONException {
        String endpoint = String.format(Locale.US, "https://wttr.in/%.4f,%.4f?format=j1",
            city.latitude, city.longitude);
        return parse(Weather.supplemental(endpoint), ZonedDateTime.now(Weather.IST));
    }

    private static ZonedDateTime observation(String reading, ZonedDateTime now) {
        try {
            LocalTime time = LocalTime.parse(reading, DateTimeFormatter.ofPattern("h:mm a", Locale.US));
            ZonedDateTime utc = now.withZoneSameInstant(ZoneOffset.UTC);
            ZonedDateTime observed = utc.toLocalDate().atTime(time).atZone(ZoneOffset.UTC);
            if (observed.isAfter(utc)) observed = observed.minusDays(1);
            return observed.withZoneSameInstant(Weather.IST);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    boolean recentObservation(ZonedDateTime now) {
        return observedAt != null && Duration.between(observedAt, now).compareTo(Duration.ofHours(4)) < 0;
    }

    static AdditionalWeather parse(JSONObject response, ZonedDateTime now) throws IOException, JSONException {
        JSONObject current = response.getJSONArray("current_condition").getJSONObject(0);
        JSONArray days = response.getJSONArray("weather");
        for (int i = 0; i < days.length(); i++) {
            JSONObject day = days.getJSONObject(i);
            LocalDate date = LocalDate.parse(day.getString("date"));
            if (!date.equals(now.toLocalDate())) continue;
            JSONArray hours = day.getJSONArray("hourly");
            JSONObject slot = null;
            int slotMinutes = -1;
            for (int j = 0; j < hours.length(); j++) {
                JSONObject entry = hours.getJSONObject(j);
                int time = entry.getInt("time");
                int minutes = time / 100 * 60 + time % 100;
                if (minutes <= now.toLocalTime().toSecondOfDay() / 60 && minutes > slotMinutes) {
                    slot = entry;
                    slotMinutes = minutes;
                }
            }
            if (slot == null || now.toLocalTime().toSecondOfDay() / 60 - slotMinutes >= 180) break;
            JSONArray descriptions = current.optJSONArray("weatherDesc");
            JSONObject condition = descriptions == null ? null : descriptions.optJSONObject(0);
            String description = condition == null ? "" : condition.optString("value").trim();
            return new AdditionalWeather(current.optDouble("temp_C"), description, current.optInt("weatherCode", -1),
                current.optDouble("visibility"), slot.optDouble("WindGustKmph"),
                slot.optDouble("chanceofrain"), current.optDouble("uvIndex"),
                date.atTime(LocalTime.ofSecondOfDay(slotMinutes * 60L)).atZone(Weather.IST),
                current.optDouble("precipMM"), current.optDouble("windspeedKmph"),
                current.optDouble("winddirDegree"), observation(current.optString("observation_time"), now),
                current.optDouble("humidity"), current.optDouble("pressure"), current.optDouble("cloudcover"),
                current.optDouble("FeelsLikeC"));
        }
        throw new IOException("No recent supplemental forecast");
    }
}
