package com.fiveskies.weather;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The AI weather brief, generated through the NIM Gateway (https://github.com/upamanyu92/NIM_GATEWAY), which holds
 * the NVIDIA key server-side. The app ships with no key. The user pastes a gateway client key in the app and it is
 * kept in the app's private preferences on that device only.
 */
final class WeatherBrief {
    /** Gateway alias for nvidia/nemotron-3.5-lightning-30b-a3b. */
    static final String MODEL = "fast";
    /** Preference holding the user's gateway client key (in the app's private "weather" preferences). */
    static final String KEY_PREF = "gateway_key";
    static final String GATEWAY = "https://nim-gateway.onrender.com";
    /** Overridable so tests can point at a local gateway. */
    static String baseUrl = GATEWAY;
    /** The free Render instance sleeps when idle; after a successful wake-up it is considered awake for a while. */
    private static final long AWAKE_MS = 8 * 60_000L;
    private static volatile long awakeUntil;
    private static final String INSTRUCTIONS =
        "Write a concise weather bulletin in plain English, at most two sentences and 45 words. "
        + "Use only the supplied observations and forecasts. Preserve numbers, units and forecast "
        + "periods accurately. Distinguish forecasts from measurements. Skip unavailable values. "
        + "Do not infer warnings, risks, location, or future conditions from these readings. "
        + "Return only the bulletin, without headings or Markdown.";

    static final class Snapshot {
        final String condition, temperature, readingType, rain, rainTime, wind;

        Snapshot(String condition, String temperature, String readingType, String rain, String rainTime, String wind) {
            this.condition = condition;
            this.temperature = temperature;
            this.readingType = readingType;
            this.rain = rain;
            this.rainTime = rainTime;
            this.wind = wind;
        }

        String fingerprint() {
            return String.join("|", condition, temperature, readingType, rain, rainTime, wind);
        }

        String fallback() {
            StringBuilder result = new StringBuilder();
            if (!condition.isEmpty()) result.append(condition).append(". ");
            if (!temperature.isEmpty()) result.append(readingType).append(" temperature: ").append(temperature).append(". ");
            if (!rain.isEmpty()) result.append("Rain forecast: ").append(rain).append(" (").append(rainTime).append("). ");
            if (!wind.isEmpty()) result.append("Wind: ").append(wind).append(".");
            return result.toString().trim();
        }

        String localized(String language) {
            if(language.equals("en"))return fallback();
            boolean hi=language.equals("hi"),observed=readingType.equals("Observed");
            StringBuilder b=new StringBuilder();
            if(!temperature.isEmpty())b.append(hi?(observed?"दर्ज तापमान ":"अनुमानित तापमान "):(observed?"ରେକର୍ଡ ହୋଇଥିବା ତାପମାତ୍ରା ":"ଆନୁମାନିକ ତାପମାତ୍ରା ")).append(temperature).append("। ");
            if(!rain.isEmpty())b.append(hi?"वर्षा का पूर्वानुमान ":"ବର୍ଷା ପୂର୍ବାନୁମାନ ").append(rain).append("। ");
            if(!wind.isEmpty())b.append(hi?"हवा की गति ":"ପବନର ବେଗ ").append(wind.split(" \\(")[0]).append("।");
            return b.toString().trim();
        }
        JSONObject facts() throws Exception {
            return new JSONObject().put("conditions", condition).put("temperature", temperature)
                .put("reading_type", readingType.toLowerCase(Locale.ROOT))
                .put("precipitation_forecast", rain).put("precipitation_period", rainTime)
                .put("wind", wind);
        }
    }

    /** A failure reported by the gateway. {@code code} is its stable error code, e.g. rate_limited. */
    static final class GatewayException extends IOException {
        final int status;
        final String code;
        final long retryAfterSeconds;

        GatewayException(int status, String code, String message, long retryAfterSeconds) {
            super("Gateway " + status + " " + code + ": " + message);
            this.status = status;
            this.code = code;
            this.retryAfterSeconds = retryAfterSeconds;
        }
    }

    private static String storedKey(Context context) {
        return context.getSharedPreferences("weather", Context.MODE_PRIVATE).getString(KEY_PREF, "").trim();
    }

    /** True when the user has entered a gateway key. Without one the app keeps the readings-based brief. */
    static boolean configured(Context context) { return !storedKey(context).isEmpty(); }

    private static String readKey(Context context) throws IOException {
        String key = storedKey(context);
        if (key.isEmpty()) throw new IOException("Missing weather brief credential");
        return key;
    }

    /** Checks a key against the gateway without generating anything: 200 means accepted, 401 means rejected. */
    static boolean verify(String key) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(baseUrl + "/v1/models").openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(75_000);
            connection.setRequestProperty("X-API-Key", key);
            connection.setRequestProperty("User-Agent", AppInfo.USER_AGENT);
            int status = connection.getResponseCode();
            if (status == 200) return true;
            if (status == 401) return false;
            throw failure(status, connection);
        } finally {
            connection.disconnect();
        }
    }

    /** Wakes the gateway with its public health check so the first brief does not wait for a cold start. */
    static void warmUp() {
        if (System.currentTimeMillis() < awakeUntil) return;
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(baseUrl + "/v1/health").openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(75_000); // a sleeping free instance can take about a minute
            connection.setRequestProperty("User-Agent", AppInfo.USER_AGENT);
            if (connection.getResponseCode() == 200) awakeUntil = System.currentTimeMillis() + AWAKE_MS;
        } catch (IOException unavailable) {
            // The brief simply falls back to the readings-based text.
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static String generate(Context context, Snapshot snapshot, String language) throws Exception {
        return generate(readKey(context), snapshot, language);
    }

    static String generate(String key, Snapshot snapshot, String language) throws Exception {
        warmUp();
        String instructions = INSTRUCTIONS.replace("English", language.equals("hi") ? "Hindi in Devanagari"
            : language.equals("or") ? "Odia in Odia script" : "English");
        byte[] body = new JSONObject()
            .put("model", MODEL).put("thinking", false).put("temperature", .2).put("max_tokens", 140)
            .put("messages", new JSONArray()
                .put(new JSONObject().put("role", "system").put("text", instructions))
                .put(new JSONObject().put("role", "user").put("text", snapshot.facts().toString())))
            .toString().getBytes(StandardCharsets.UTF_8);

        HttpURLConnection connection = (HttpURLConnection) new URL(baseUrl + "/v1/chat").openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(45_000);
        connection.setRequestMethod("POST");
        connection.setRequestProperty("X-API-Key", key);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("User-Agent", AppInfo.USER_AGENT);
        connection.setDoOutput(true);
        try {
            try (OutputStream output = connection.getOutputStream()) { output.write(body); }
            int status = connection.getResponseCode();
            if (status != 200) throw failure(status, connection);
            awakeUntil = System.currentTimeMillis() + AWAKE_MS;
            try (InputStream response = connection.getInputStream()) {
                return parse(readText(response, 64_000));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static GatewayException failure(int status, HttpURLConnection connection) {
        String code = "http_" + status, message = "";
        try (InputStream stream = connection.getErrorStream()) {
            if (stream != null) {
                JSONObject error = new JSONObject(readText(stream, 8_000)).optJSONObject("error");
                if (error != null) {
                    code = error.optString("code", code);
                    message = error.optString("message", "");
                }
            }
        } catch (Exception unreadable) {
            // Keep the generic code.
        }
        long retry = 0;
        try { retry = Long.parseLong(connection.getHeaderField("Retry-After")); } catch (NumberFormatException ignored) { }
        return new GatewayException(status, code, message, retry);
    }

    /** How long to wait before asking again, from how the last attempt failed. */
    static long retryDelayMillis(Exception error) {
        if (error instanceof GatewayException) {
            GatewayException gateway = (GatewayException) error;
            if (gateway.status == 429) return Math.max(30, Math.min(300, gateway.retryAfterSeconds)) * 1000L;
            // A bad key or a misconfigured gateway will not fix itself soon.
            if (gateway.status == 401 || gateway.status == 400 || gateway.status == 403 || gateway.status == 503
                    || "upstream_auth_failed".equals(gateway.code)) return 30 * 60_000L;
        }
        return 60_000L;
    }

    /** Reads the gateway's {"model","content","reasoning","usage"} response. */
    static String parse(String response) throws Exception {
        JSONObject json = new JSONObject(response);
        String text = json.isNull("content") ? "" : json.optString("content", "").replaceAll("\\s+", " ").trim();
        if (text.isEmpty() || text.length() > 390 || !text.matches(".*[.!?।]$") || text.contains("<think>")) {
            throw new IOException("Incomplete weather brief");
        }
        return text;
    }

    private static String readText(InputStream stream, int limit) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        for (int length; (length = stream.read(chunk)) != -1;) {
            if (buffer.size() + length > limit) throw new IOException("Weather brief response too large");
            buffer.write(chunk, 0, length);
        }
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }

    private WeatherBrief() {}
}
