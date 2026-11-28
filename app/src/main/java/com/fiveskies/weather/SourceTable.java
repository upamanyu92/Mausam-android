package com.fiveskies.weather;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;

/**
 * Lines up every source's own reading for each weather parameter, so differences are visible instead of
 * being hidden behind one chosen value. Pure logic with no Android dependencies.
 */
final class SourceTable {
    static final String[] COLUMNS = {"MET", "wttr", "1W", "OM", "Plume"};
    static final String[] NAMES = {"MET Norway", "wttr.in", "1Weather", "Open-Meteo", "Plume Labs"};
    private static final int MET = 0, WTTR = 1, ONE = 2, OPEN = 3, PLUME = 4;
    private static final String[] COMPASS = {"N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"};

    static final class Row {
        final String label;
        final int decimals;
        final double tolerance;
        final boolean direction;
        final double[] value = new double[COLUMNS.length];
        final boolean[] computed = new boolean[COLUMNS.length];
        final boolean[] odd = new boolean[COLUMNS.length];

        Row(String label, int decimals, double tolerance, boolean direction) {
            this.label = label;
            this.decimals = decimals;
            this.tolerance = tolerance;
            this.direction = direction;
            Arrays.fill(value, Double.NaN);
        }

        int count() {
            int n = 0;
            for (double v : value) if (Double.isFinite(v)) n++;
            return n;
        }

        private double gap(double a, double b) {
            double d = Math.abs(a - b);
            return direction ? Math.min(d, 360 - d) : d;
        }

        /** The middle value; for directions, the one closest to all others. */
        double reference() {
            List<Double> list = new ArrayList<>();
            for (double v : value) if (Double.isFinite(v)) list.add(v);
            if (list.isEmpty()) return Double.NaN;
            if (direction) {
                double best = list.get(0), bestSum = Double.MAX_VALUE;
                for (double c : list) {
                    double sum = 0;
                    for (double v : list) sum += gap(c, v);
                    if (sum < bestSum) { bestSum = sum; best = c; }
                }
                return best;
            }
            java.util.Collections.sort(list);
            int n = list.size();
            return n % 2 == 1 ? list.get(n / 2) : (list.get(n / 2 - 1) + list.get(n / 2)) / 2;
        }

        /** True when every value is within tolerance of the middle value. */
        boolean agrees() {
            double ref = reference();
            for (double v : value) if (Double.isFinite(v) && gap(v, ref) > tolerance) return false;
            return true;
        }

        String cell(int column) {
            double v = value[column];
            if (!Double.isFinite(v)) return "—";
            String text = direction ? COMPASS[(int) Math.round(((v % 360) + 360) % 360 / 22.5) % 16]
                : String.format(Locale.ENGLISH, "%." + decimals + "f", v);
            return (computed[column] ? "≈" : "") + text;
        }
    }

    static final class Table {
        final List<Row> rows = new ArrayList<>();
        final String[] sky = new String[COLUMNS.length];
        final String[] times = new String[COLUMNS.length];
        int comparable, agreeing;

        boolean empty() { return rows.isEmpty(); }

        Row row(String label) {
            for (Row row : rows) if (row.label.equals(label)) return row;
            return null;
        }

        String summary() {
            if (comparable == 0) return "Only one source has reported so far.";
            return "Sources agree on " + agreeing + " of " + comparable + " readings. Amber marks the odd one out.";
        }
    }

    private static void put(Row row, int column, double v) { row.value[column] = v; }

    private static boolean fresh(Instant time, long now, long maxAgeMillis) {
        return time != null && now - time.toEpochMilli() < maxAgeMillis && now - time.toEpochMilli() > -15 * 60_000L;
    }

    static Table build(Weather w, AdditionalWeather a, ProviderReadings.Reading one, OpenMeteo om,
                       ProviderReadings.Reading plume, long now) {
        Table table = new Table();
        boolean hasMet = w != null && now - w.savedAt <= 12 * ForecastPlanner.HOUR;
        boolean hasWttr = a != null && a.recentObservation(ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), Weather.IST));
        boolean hasOne = one != null && one.recent();
        boolean hasOpen = om != null && fresh(om.time, now, 3 * ForecastPlanner.HOUR);
        boolean hasPlume = plume != null && plume.recent();

        Row temperature = new Row("Temperature °C", 1, 1.5, false);
        Row feels = new Row("Feels like °C", 1, 2.5, false);
        Row humidity = new Row("Humidity %", 0, 8, false);
        Row dew = new Row("Dew point °C", 1, 2, false);
        Row wind = new Row("Wind km/h", 0, 5, false);
        Row gust = new Row("Gusts km/h", 0, 8, false);
        Row bearing = new Row("Wind from", 0, 45, true);
        Row pressure = new Row("Pressure hPa", 0, 3, false);
        Row cloud = new Row("Cloud cover %", 0, 25, false);
        Row rain = new Row("Rain now mm/h", 1, 0.3, false);
        Row chance = new Row("Rain chance %", 0, 25, false);
        Row uv = new Row("UV index", 0, 2, false);
        Row visibility = new Row("Visibility km", 0, 3, false);
        Row pm = new Row("PM2.5 µg/m³", 1, 8, false);
        Row usAqi = new Row("US AQI", 0, 20, false);
        Row indiaAqi = new Row("India AQI (PM2.5)", 0, 20, false);
        Row plumeAqi = new Row("Plume AQI", 0, 20, false);

        if (hasMet) {
            JSONObject c = w.current;
            put(temperature, MET, w.temperatureAt(now));
            put(feels, MET, c.optDouble("apparent_air_temperature"));
            put(humidity, MET, c.optDouble("relative_humidity"));
            put(dew, MET, c.optDouble("dew_point_temperature"));
            put(wind, MET, c.optDouble("wind_speed") * 3.6);
            put(gust, MET, c.optDouble("wind_speed_of_gust") * 3.6);
            put(bearing, MET, c.optDouble("wind_from_direction"));
            put(pressure, MET, c.optDouble("air_pressure_at_sea_level"));
            put(cloud, MET, c.optDouble("cloud_area_fraction"));
            put(rain, MET, Weather.number(w.hourly, "rain", w.hour));
            put(uv, MET, c.optDouble("ultraviolet_index_clear_sky"));
            table.sky[MET] = Weather.condition(Weather.code(w.hourly, "code", w.hour));
            table.times[MET] = Weather.time(w.hourly, "time", w.hour);
        }
        if (hasWttr) {
            put(temperature, WTTR, a.temperature);
            put(feels, WTTR, a.feelsLike);
            put(humidity, WTTR, a.humidity);
            put(wind, WTTR, a.windSpeed);
            put(gust, WTTR, a.windGust);
            put(bearing, WTTR, a.windBearing);
            put(pressure, WTTR, a.pressure);
            put(cloud, WTTR, a.cloud);
            put(rain, WTTR, a.precipitation);
            put(chance, WTTR, a.rainChance);
            put(uv, WTTR, a.uv);
            put(visibility, WTTR, a.visibility);
            table.sky[WTTR] = a.description;
            table.times[WTTR] = (a.observedAt != null ? a.observedAt : a.forecastTime).toLocalTime().withNano(0).toString();
        }
        if (hasOne) {
            put(temperature, ONE, one.temperature);
            put(feels, ONE, one.feels);
            put(humidity, ONE, one.humidity);
            put(dew, ONE, one.dew);
            put(wind, ONE, one.speed);
            put(gust, ONE, one.gust);
            put(pressure, ONE, one.pressure);
            put(rain, ONE, one.rate);
            put(chance, ONE, one.precipChance);
            put(uv, ONE, one.uv);
            put(visibility, ONE, one.visibility);
            table.sky[ONE] = one.condition;
            table.times[ONE] = one.time.atZone(Weather.IST).toLocalTime().withNano(0).toString();
            int point = Arrays.asList(COMPASS).indexOf(one.wind);
            if (point >= 0) put(bearing, ONE, point * 22.5);
        }
        if (hasOpen) {
            put(temperature, OPEN, om.temperature);
            put(feels, OPEN, om.feels);
            put(humidity, OPEN, om.humidity);
            put(dew, OPEN, om.dew);
            put(wind, OPEN, om.windSpeed);
            put(gust, OPEN, om.windGust);
            put(bearing, OPEN, om.windBearing);
            put(pressure, OPEN, om.pressure);
            put(cloud, OPEN, om.cloud);
            put(rain, OPEN, om.precipitation);
            put(chance, OPEN, om.rainChance);
            put(uv, OPEN, om.uv);
            put(visibility, OPEN, om.visibilityKm);
            put(pm, OPEN, om.pm25);
            put(usAqi, OPEN, om.usAqi);
            if (Double.isFinite(om.pm25)) { put(indiaAqi, OPEN, AqiScales.india(om.pm25)); indiaAqi.computed[OPEN] = true; }
            table.sky[OPEN] = OpenMeteo.describe(om.weatherCode);
            table.times[OPEN] = om.time.atZone(Weather.IST).toLocalTime().withNano(0).toString();
        }
        if (hasPlume) {
            put(pm, PLUME, plume.pm);
            if (Double.isFinite(plume.pm)) {
                put(usAqi, PLUME, AqiScales.us(plume.pm));
                usAqi.computed[PLUME] = true;
                put(indiaAqi, PLUME, AqiScales.india(plume.pm));
                indiaAqi.computed[PLUME] = true;
            }
            String prefix = "Plume AQI ";
            if (plume.title.startsWith(prefix)) {
                try { put(plumeAqi, PLUME, Double.parseDouble(plume.title.substring(prefix.length()).trim())); } catch (NumberFormatException ignored) { }
            }
            table.times[PLUME] = plume.time.atZone(Weather.IST).toLocalTime().withNano(0).toString();
        }

        Row[] order = {temperature, feels, humidity, dew, wind, gust, bearing, pressure, cloud, rain, chance, uv, visibility,
            pm, usAqi, indiaAqi, plumeAqi};
        for (Row row : order) {
            int n = row.count();
            if (n == 0) continue;
            if (n >= 2) {
                table.comparable++;
                if (row.agrees()) table.agreeing++;
                if (n >= 3) {
                    double ref = row.reference();
                    for (int i = 0; i < row.value.length; i++) {
                        if (Double.isFinite(row.value[i]) && row.gap(row.value[i], ref) > row.tolerance) row.odd[i] = true;
                    }
                }
            }
            table.rows.add(row);
        }
        return table;
    }
}
