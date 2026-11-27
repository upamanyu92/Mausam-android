package com.fiveskies.weather;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

final class LocalNews {
    private static final String BASE = "https://news.google.com";
    private static final Duration AGE_LIMIT = Duration.ofDays(7);
    private static final int SAMPLE_SIZE = 80;

    static final class Bulletin {
        final String headline, publisher, url;
        final Instant published;

        Bulletin(String headline, String publisher, String url, Instant published) {
            this.headline = headline;
            this.publisher = publisher;
            this.url = url;
            this.published = published;
        }
    }

    static List<Bulletin> fetch(Weather.City city) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) URI.create(BASE + "/rss/search?" + query(city)).toURL().openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent", "Mausam/2.2 Android");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("News feed unavailable");
            try (InputStream stream = connection.getInputStream(); ByteArrayOutputStream data = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                for (int count; (count = stream.read(buffer)) != -1;) {
                    if (data.size() + count > 1_000_000) throw new IOException("News feed too large");
                    data.write(buffer, 0, count);
                }
                return parse(new String(data.toByteArray(), StandardCharsets.UTF_8), city, Instant.now());
            }
        } finally {
            connection.disconnect();
        }
    }

    static String searchPage(Weather.City city) {
        return BASE + "/search?" + query(city);
    }

    private static String query(Weather.City city) {
        String cityTerm = "\"" + city.name.replace("\"", "").trim() + "\"";
        String region = city.region.trim();
        if (!region.equalsIgnoreCase(city.name)) cityTerm += " " + region;
        return "q=" + encode(cityTerm + " when:7d")
            + "&hl=en-IN&gl=IN&ceid=IN%3Aen";
    }

    private static String encode(String query) {
        try {
            return URLEncoder.encode(query, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static List<Bulletin> parse(String xml, Weather.City city, Instant now) throws Exception {
        Element root = DisasterAlerts.parseXml(xml);
        if (!"rss".equals(root.getLocalName())) throw new IOException("Unexpected news feed");
        Pattern cityName = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(city.name.trim())
            + "(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        List<Bulletin> items = new ArrayList<>();
        NodeList candidates = root.getElementsByTagName("item");
        for (int i = 0; i < candidates.getLength(); i++) {
            Element item = (Element) candidates.item(i);
            String title = text(item, "title"), publisher = text(item, "source"), link = text(item, "link");
            if (!publisher.isEmpty() && title.endsWith(" - " + publisher)) {
                title = title.substring(0, title.length() - publisher.length() - 3).trim();
            }
            if (!cityName.matcher(title).find() || !isArticle(link)) continue;
            try {
                Instant published = ZonedDateTime.parse(text(item, "pubDate"), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                if (published.isBefore(now.minus(AGE_LIMIT)) || published.isAfter(now.plus(Duration.ofMinutes(10)))) continue;
                items.add(new Bulletin(title, publisher.isEmpty() ? "Google News" : publisher, link, published));
            } catch (DateTimeParseException ignored) {
                // A missing or invalid date cannot identify a recent bulletin.
            }
        }
        items.sort(Comparator.comparing((Bulletin item) -> item.published).reversed());
        List<Bulletin> bulletins = new ArrayList<>();
        Set<String> headlines = new HashSet<>();
        Set<String> links = new HashSet<>();
        for (Bulletin item : items) {
            String title = item.headline.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
            if (!headlines.add(title) || !links.add(item.url)) continue;
            bulletins.add(item);
            if (bulletins.size() == SAMPLE_SIZE) break;
        }
        return bulletins;
    }

    private static final Pattern IMPACT=Pattern.compile("\\b(waterlog\\w*|flood\\w*|cyclon\\w*|landslide\\w*|downpour\\w*|heatwave\\w*|heat wave|thunderstorm\\w*|heavy rain|rain[- ]hit|rainfall|fog|storm surge|lightning|drought|cold wave)\\b",Pattern.CASE_INSENSITIVE);
    static boolean impact(String headline){return IMPACT.matcher(headline).find();}
    private static boolean isArticle(String link) {
        try {
            URI uri = URI.create(link);
            String path = uri.getPath();
            return "https".equalsIgnoreCase(uri.getScheme()) && "news.google.com".equalsIgnoreCase(uri.getHost())
                && uri.getUserInfo() == null && uri.getPort() == -1
                && path != null && (path.startsWith("/rss/articles/") || path.startsWith("/articles/"));
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    private static String text(Element parent, String tag) {
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (tag.equals(child.getNodeName())) return child.getTextContent().trim();
        }
        return "";
    }

    private LocalNews() {}
}
