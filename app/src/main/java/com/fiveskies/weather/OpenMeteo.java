package com.fiveskies.weather;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Open-Meteo: an independent, keyless model source (weather, plus CAMS air quality).
 * Data by Open-Meteo.com, licensed CC BY 4.0.
 */
final class OpenMeteo {
    static final String ATTRIBUTION = "https://open-meteo.com/";
    final double temperature, feels, humidity, dew, windSpeed, windGust, windBearing, pressure, cloud;
    final double precipitation, uv, visibilityKm, rainChance, pm25, pm10, usAqi, euAqi;
    final int weatherCode;
    final Instant time, airTime;
    private final JSONObject forecastJson, airJson;

    private OpenMeteo(JSONObject forecast, JSONObject air) throws JSONException {
        forecastJson = forecast;
        airJson = air;
        JSONObject c = forecast.getJSONObject("current");
        time = LocalDateTime.parse(c.getString("time")).atZone(Weather.IST).toInstant();
        temperature = c.optDouble("temperature_2m");
        feels = c.optDouble("apparent_temperature");
        humidity = c.optDouble("relative_humidity_2m");
        dew = c.optDouble("dew_point_2m");
        windSpeed = c.optDouble("wind_speed_10m");
        windGust = c.optDouble("wind_gusts_10m");
        windBearing = c.optDouble("wind_direction_10m");
        pressure = c.optDouble("pressure_msl");
        cloud = c.optDouble("cloud_cover");
        precipitation = c.optDouble("precipitation");
        uv = c.optDouble("uv_index");
        double meters = c.optDouble("visibility");
        visibilityKm = Double.isFinite(meters) ? meters / 1000 : Double.NaN;
        weatherCode = c.optInt("weather_code", -1);
        rainChance = hourlyChance(forecast, c.getString("time"));
        JSONObject a = air == null ? null : air.optJSONObject("current");
        if (a == null) {
            pm25 = pm10 = usAqi = euAqi = Double.NaN;
            airTime = null;
        } else {
            pm25 = a.optDouble("pm2_5");
            pm10 = a.optDouble("pm10");
            usAqi = a.optDouble("us_aqi");
            euAqi = a.optDouble("european_aqi");
            Instant parsed = null;
            try { parsed = LocalDateTime.parse(a.getString("time")).atZone(Weather.IST).toInstant(); } catch (Exception ignored) { }
            airTime = parsed;
        }
    }

    private static double hourlyChance(JSONObject forecast, String now) {
        JSONObject hourly = forecast.optJSONObject("hourly");
        if (hourly == null) return Double.NaN;
        JSONArray times = hourly.optJSONArray("time"), chance = hourly.optJSONArray("precipitation_probability");
        if (times == null || chance == null) return Double.NaN;
        int best = -1;
        for (int i = 0; i < times.length(); i++) if (times.optString(i).compareTo(now) <= 0) best = i;
        return best < 0 ? Double.NaN : chance.optDouble(best, Double.NaN);
    }

    static OpenMeteo parse(JSONObject forecast, JSONObject air) throws JSONException { return new OpenMeteo(forecast, air); }

    static OpenMeteo fetch(Weather.City city) throws IOException, JSONException {
        String point = String.format(Locale.US, "latitude=%.4f&longitude=%.4f", city.latitude, city.longitude);
        JSONObject forecast = Weather.supplemental("https://api.open-meteo.com/v1/forecast?" + point
            + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,cloud_cover,"
            + "pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m,dew_point_2m,uv_index,visibility"
            + "&hourly=precipitation_probability&forecast_days=1&timezone=Asia%2FKolkata");
        JSONObject air = null;
        try {
            air = Weather.supplemental("https://air-quality-api.open-meteo.com/v1/air-quality?" + point
                + "&current=pm2_5,pm10,us_aqi,european_aqi&timezone=Asia%2FKolkata");
        } catch (IOException | JSONException ignored) {
            // Air quality can fail independently of the forecast.
        }
        return parse(forecast, air);
    }

    JSONObject toJson(long fetchedAt) throws JSONException {
        JSONObject json = new JSONObject().put("f", forecastJson).put("t", fetchedAt);
        if (airJson != null) json.put("a", airJson);
        return json;
    }

    static OpenMeteo fromJson(JSONObject json) throws JSONException { return parse(json.getJSONObject("f"), json.optJSONObject("a")); }

    static String describe(int code) {
        if (code == 0) return "Clear sky";
        if (code == 1) return "Mostly clear";
        if (code == 2) return "Partly cloudy";
        if (code == 3) return "Overcast";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Rain showers";
        if (code == 85 || code == 86) return "Snow showers";
        if (code >= 95) return "Thunderstorm";
        return "";
    }
}
