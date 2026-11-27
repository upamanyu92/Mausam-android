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

final class WeatherBrief {
    static final String MODEL = "nvidia/nemotron-3.5-lightning-30b-a3b";
    static final String KEY_ASSET = "nvidia_api_key.txt";
    private static final String ENDPOINT = "https://integrate.api.nvidia.com/v1/chat/completions";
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

    static String generate(Context context, Snapshot snapshot,String language) throws Exception {
        String key;
        try (InputStream stream = context.getAssets().open(KEY_ASSET)) {
            key = readText(stream, 1024).trim();
        }
        if (key.isEmpty()) throw new IOException("Missing weather brief credential");

        byte[] body = new JSONObject()
            .put("model", MODEL).put("temperature", .2).put("max_tokens", 140).put("stream", false)
            .put("chat_template_kwargs", new JSONObject().put("enable_thinking", false))
            .put("messages", new JSONArray()
                .put(new JSONObject().put("role", "system").put("content", INSTRUCTIONS.replace("English",language.equals("hi")?"Hindi in Devanagari":language.equals("or")?"Odia in Odia script":"English")))
                .put(new JSONObject().put("role", "user").put("content", snapshot.facts().toString())))
            .toString().getBytes(StandardCharsets.UTF_8);

        HttpURLConnection connection = (HttpURLConnection) new URL(ENDPOINT).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(14000);
        connection.setRequestMethod("POST");
        connection.setRequestProperty("Authorization", "Bearer " + key);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setDoOutput(true);
        connection.setFixedLengthStreamingMode(body.length);
        try {
            try (OutputStream output = connection.getOutputStream()) { output.write(body); }
            int status = connection.getResponseCode();
            if (status != 200) throw new IOException("Weather brief HTTP " + status);
            try (InputStream response = connection.getInputStream()) {
                return parse(readText(response, 64_000));
            }
        } finally {
            connection.disconnect();
        }
    }

    static String parse(String response) throws Exception {
        JSONObject choice = new JSONObject(response).getJSONArray("choices").getJSONObject(0);
        JSONObject message = choice.getJSONObject("message");
        String text = message.isNull("content") ? "" : message.optString("content", "").replaceAll("\\s+", " ").trim();
        if (text.isEmpty() || text.length() > 390 || !text.matches(".*[.!?।]$") || text.contains("<think>")
                || !"stop".equals(choice.optString("finish_reason", ""))) {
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
