package com.fiveskies.weather;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.xml.parsers.DocumentBuilderFactory;

final class DisasterAlerts {
    static final String PORTAL = "https://sachet.ndma.gov.in/";
    static final String CYCLONES = "https://rsmcnewdelhi.imd.gov.in/";
    private static final String CAP = PORTAL + "cap_public_website/";
    private static final int MAX_DOCUMENTS = 24;

    final List<Alert> alerts;
    final Instant checkedAt;
    final boolean partial;

    DisasterAlerts(List<Alert> alerts, Instant checkedAt, boolean partial) {
        this.alerts = alerts;
        this.checkedAt = checkedAt;
        this.partial = partial;
    }

    static final class Alert {
        final String id, event, headline, severity, sender, area;
        final Instant onset, expires;
        final List<double[]> polygons;
        final List<double[]> circles;

        Alert(String id, String event, String headline, String severity, String sender, String area,
                Instant onset, Instant expires, List<double[]> polygons, List<double[]> circles) {
            this.id = id;
            this.event = event;
            this.headline = headline;
            this.severity = severity;
            this.sender = sender;
            this.area = area;
            this.onset = onset;
            this.expires = expires;
            this.polygons = polygons;
            this.circles = circles;
        }

        boolean matches(Weather.City city) {
            for (double[] ring : polygons) {
                if (contains(ring, city.latitude, city.longitude)) return true;
            }
            for (double[] circle : circles) {
                double lat = Math.toRadians(city.latitude - circle[0]);
                double lon = Math.toRadians(city.longitude - circle[1]);
                double a = Math.pow(Math.sin(lat / 2), 2) + Math.cos(Math.toRadians(city.latitude))
                    * Math.cos(Math.toRadians(circle[0])) * Math.pow(Math.sin(lon / 2), 2);
                if (6371 * 2 * Math.asin(Math.sqrt(Math.min(1, a))) <= circle[2]) return true;
            }
            return false;
        }

        boolean cyclone() {
            return event.toLowerCase(java.util.Locale.ROOT).contains("cyclon");
        }
    }

    private static final class Message {
        final List<Alert> alerts = new ArrayList<>();
        final Set<String> replaced = new HashSet<>();
        boolean missingArea;
    }

    static DisasterAlerts fetch() throws Exception {
        Instant now = Instant.now();
        Element rss = download(CAP + "rss/rss_india.xml");
        Element channel = first(rss, "channel");
        if (!name(rss).equals("rss") || channel == null) throw new IOException("Invalid SACHET feed");
        List<String> links = new ArrayList<>();
        boolean partial = false;
        for (Element item : children(channel, "item")) {
            String url = field(item, "link");
            if (!validLink(url, "FetchXMLFile")) continue;
            String title = field(item, "title").toLowerCase(java.util.Locale.ROOT);
            Duration lookback = Duration.ofDays(title.contains("cyclon") ? 7 : 2);
            Instant published = ZonedDateTime.parse(field(item, "pubDate"), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            if (published.isBefore(now.minus(lookback)) || links.contains(url)) continue;
            if (links.size() < MAX_DOCUMENTS) links.add(url);
            else partial = true;
        }
        ExecutorService workers = Executors.newFixedThreadPool(4);
        List<Alert> active = new ArrayList<>();
        Set<String> replaced = new HashSet<>();
        try {
            List<Future<Message>> requests = new ArrayList<>();
            for (String link : links) requests.add(workers.submit(() -> readMessage(download(link), now, true)));
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
            for (Future<Message> request : requests) {
                try {
                    Message message = request.get(Math.max(1, deadline - System.nanoTime()),
                        java.util.concurrent.TimeUnit.NANOSECONDS);
                    partial |= message.missingArea;
                    replaced.addAll(message.replaced);
                    active.addAll(message.alerts);
                } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException error) {
                    partial = true;
                }
            }
        } finally {
            workers.shutdownNow();
        }
        active.removeIf(alert -> replaced.contains(alert.id));
        Set<String> seen = new HashSet<>();
        active.removeIf(alert -> !seen.add(alert.id + "\n" + alert.event));
        return new DisasterAlerts(Collections.unmodifiableList(active), Instant.now(), partial);
    }

    private static Message readMessage(Element root, Instant now, boolean fetchGeometry) throws Exception {
        Message message = new Message();
        if (!name(root).equals("alert")) throw new IOException("Invalid CAP alert");
        if (!field(root, "status").equalsIgnoreCase("Actual")
                || !field(root, "scope").equalsIgnoreCase("Public")) return message;
        String type = field(root, "msgType");
        if (type.equalsIgnoreCase("Update") || type.equalsIgnoreCase("Cancel")) {
            for (String reference : field(root, "references").split("\\s+")) {
                String[] parts = reference.split(",");
                if (parts.length >= 2) message.replaced.add(parts[1]);
            }
        }
        if (!type.equalsIgnoreCase("Alert") && !type.equalsIgnoreCase("Update")) return message;
        List<Element> infos = children(root, "info");
        boolean english = false;
        for (Element info : infos) english |= field(info, "language").startsWith("en");
        for (Element info : infos) {
            if (english && !field(info, "language").startsWith("en")) continue;
            String expiration = field(info, "expires");
            if (expiration.isEmpty()) continue;
            Instant expires = OffsetDateTime.parse(expiration).toInstant();
            if (!expires.isAfter(now)) continue;
            String begins = field(info, "onset");
            if (begins.isEmpty()) begins = field(info, "effective");
            if (begins.isEmpty()) begins = field(root, "sent");
            Instant onset = OffsetDateTime.parse(begins).toInstant();
            List<double[]> polygons = new ArrayList<>();
            List<double[]> circles = new ArrayList<>();
            List<String> areas = new ArrayList<>();
            for (Element region : children(info, "area")) {
                String area = field(region, "areaDesc");
                if (!area.isEmpty()) areas.add(area);
                polygons.addAll(polygons(region));
                for (Element circle : children(region, "circle")) {
                    double[] coordinates = coordinates(circle.getTextContent());
                    if (coordinates.length == 3 && coordinates[2] >= 0) circles.add(coordinates);
                }
            }
            if (fetchGeometry && polygons.isEmpty() && circles.isEmpty()) {
                for (Element parameter : children(info, "parameter")) {
                    String endpoint = field(parameter, "value");
                    if ("Polygon URL".equalsIgnoreCase(field(parameter, "valueName"))
                            && validLink(endpoint, "FetchPolygonXMLFile")) {
                        try {
                            Element geometry = download(endpoint);
                            if (field(root, "identifier").equals(field(geometry, "identifier"))) {
                                polygons.addAll(polygons(geometry));
                            }
                        } catch (Exception ignored) {
                            message.missingArea = true;
                        }
                        break;
                    }
                }
            }
            if (polygons.isEmpty() && circles.isEmpty()) message.missingArea = true;
            String event = field(info, "event");
            if (event.isEmpty()) continue;
            String headline = field(info, "headline");
            message.alerts.add(new Alert(field(root, "identifier"), event, headline.isEmpty() ? event : headline,
                field(info, "severity"), field(root, "sender"), String.join(" · ", areas),
                onset, expires, polygons, circles));
        }
        return message;
    }

    private static List<double[]> polygons(Element element) {
        List<double[]> polygons = new ArrayList<>();
        for (Element polygon : children(element, "polygon")) {
            double[] ring = coordinates(polygon.getTextContent());
            if (ring.length >= 6 && ring.length % 2 == 0) polygons.add(ring);
        }
        return polygons;
    }

    private static double[] coordinates(String text) {
        String[] parts = text.trim().split("[,\\s]+");
        double[] points = new double[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) {
                points[i] = Double.parseDouble(parts[i]);
                if (!Double.isFinite(points[i])) return new double[0];
            }
        } catch (NumberFormatException error) {
            return new double[0];
        }
        return points;
    }

    static boolean contains(double[] ring, double latitude, double longitude) {
        boolean inside = false;
        for (int i = 0, j = ring.length - 2; i < ring.length; j = i, i += 2) {
            double a = ring[i], b = ring[j];
            double x = ring[i + 1], y = ring[j + 1];
            double cross = (longitude - x) * (b - a) - (latitude - a) * (y - x);
            if (Math.abs(cross) < 1e-10 && latitude >= Math.min(a, b) && latitude <= Math.max(a, b)
                    && longitude >= Math.min(x, y) && longitude <= Math.max(x, y)) return true;
            if ((a > latitude) != (b > latitude) && longitude < (y - x) * (latitude - a) / (b - a) + x) {
                inside = !inside;
            }
        }
        return inside;
    }

    private static boolean validLink(String url, String route) {
        return url.startsWith(CAP + route + "?identifier=")
            && url.substring((CAP + route + "?identifier=").length()).matches("[0-9]{8,24}");
    }

    static Element parseXml(String xml) throws Exception {
        if (xml.contains("<!DOCTYPE") || xml.contains("<!ENTITY")) throw new IOException("Unsupported XML declaration");
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        Document doc = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        return doc.getDocumentElement();
    }

    private static Element download(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
        connection.setConnectTimeout(9000);
        connection.setReadTimeout(9000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent", "Mausam/1.7 Android");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("SACHET HTTP " + connection.getResponseCode());
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                    if (output.size() > 5_000_000) throw new IOException("Alert document too large");
                }
                return parseXml(new String(output.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String name(Element element) {
        return element.getLocalName() == null ? element.getTagName() : element.getLocalName();
    }

    private static Element first(Element parent, String key) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element && name((Element) node).equals(key)) return (Element) node;
        }
        return null;
    }

    private static List<Element> children(Element parent, String key) {
        List<Element> elements = new ArrayList<>();
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element && name((Element) node).equals(key)) elements.add((Element) node);
        }
        return elements;
    }

    private static String field(Element parent, String key) {
        Element element = first(parent, key);
        return element == null ? "" : element.getTextContent().trim();
    }
}
