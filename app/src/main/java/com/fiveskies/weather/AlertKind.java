package com.fiveskies.weather;

/** Every notification a user can subscribe to, with the options each one offers. */
enum AlertKind {
    OFFICIAL("official", Category.SAFETY, "Official alerts",
        "NDMA and IMD warnings for your cities: cyclone, flood, heatwave, lightning."),
    SEVERE("severe", Category.SAFETY, "Thunderstorm soon",
        "A thunderstorm is forecast within the next 3 hours."),
    WIND("wind", Category.SAFETY, "Strong wind",
        "Strong wind in the next 6 hours: balconies, laundry, driving.",
        new Param("Wind speed", new String[]{"Breezy · 25 km/h", "Strong · 35 km/h", "Very strong · 50 km/h"},
            new double[]{25, 35, 50}, 1)),
    FOG("fog", Category.SAFETY, "Fog and low visibility",
        "Fog is forecast in the next 6 hours."),

    RAIN_START("rain_start", Category.RAIN, "Rain starting soon",
        "Heads-up before rain arrives in the next 3 hours, so you can take an umbrella.",
        new Param("Rain amount", new String[]{"Light · 0.2 mm/h", "Rain · 0.5 mm/h", "Steady · 1.5 mm/h"},
            new double[]{0.2, 0.5, 1.5}, 1)),
    RAIN_STOP("rain_stop", Category.RAIN, "Rain easing",
        "When current rain is expected to ease, so you know when to head out."),
    COMMUTE("commute", Category.RAIN, "Commute weather",
        "Weekdays: rain or strong wind during your commute hours.",
        new Param("Morning commute", hours(6, 10), hourValues(6, 10), 2),
        new Param("Evening commute", hours(16, 20), hourValues(16, 20), 2)),

    MORNING("morning", Category.DAILY, "Morning brief",
        "Today's high and low, rain, and what to wear.",
        new Param("Send at", hours(5, 11), hourValues(5, 11), 2)),
    EVENING("evening", Category.DAILY, "Tomorrow heads-up",
        "Only when tomorrow is notably different: rain, a big temperature swing, heat or cold.",
        new Param("Send at", hours(18, 22), hourValues(18, 22), 2)),
    WEEKEND("weekend", Category.DAILY, "Weekend outlook",
        "On Friday, a look at Saturday and Sunday.",
        new Param("Send at", hours(15, 21), hourValues(15, 21), 3)),

    AQI("aqi", Category.HEALTH, "Air quality",
        "Plume AQI above your threshold, for asthma, children and outdoor exercise.",
        new Param("Alert when AQI is", new String[]{"Moderate · 100+", "Unhealthy · 150+",
            "Very unhealthy · 200+", "Hazardous · 300+"}, new double[]{100, 150, 200, 300}, 1)),
    UV("uv", Category.HEALTH, "High UV",
        "Morning reminder when the clear-sky UV index is high.",
        new Param("UV index", new String[]{"High · 6+", "Very high · 8+", "Extreme · 11+"},
            new double[]{6, 8, 11}, 1)),
    HEAT("heat", Category.HEALTH, "Heat",
        "Morning warning when today's high is dangerous.",
        new Param("High of", new String[]{"35 °C", "38 °C", "40 °C", "42 °C", "45 °C"},
            new double[]{35, 38, 40, 42, 45}, 2)),
    COLD("cold", Category.HEALTH, "Cold and frost",
        "Evening warning for a cold night, including frost for plants and pipes.",
        new Param("Low of", new String[]{"10 °C or below", "5 °C or below", "2 °C or below"},
            new double[]{10, 5, 2}, 1)),
    HUMIDITY("humidity", Category.HEALTH, "Muggy night",
        "Very humid night ahead: poor sleep, damp air, mold.",
        new Param("Humidity", new String[]{"80% or more", "85% or more", "90% or more"},
            new double[]{80, 85, 90}, 1)),

    GOLDEN("golden", Category.EXTRA, "Golden hour",
        "A reminder shortly before sunset when the sky is clear enough for good light.",
        new Param("Remind me", new String[]{"20 min before", "30 min before", "45 min before", "60 min before"},
            new double[]{20, 30, 45, 60}, 1));

    enum Category {
        SAFETY("Safety and severe weather", "weather_safety", "Safety and severe weather", 4),
        RAIN("Rain and travel", "weather_rain", "Rain and travel", 3),
        DAILY("Daily briefs", "weather_daily", "Daily briefs", 3),
        HEALTH("Health and air", "weather_health", "Health and air", 3),
        EXTRA("Little extras", "weather_extra", "Little extras", 2);

        final String title, channel, channelName;
        /** Android NotificationManager importance. */
        final int importance;

        Category(String title, String channel, String channelName, int importance) {
            this.title = title;
            this.channel = channel;
            this.channelName = channelName;
            this.importance = importance;
        }
    }

    /** A choice a subscription offers, such as a time of day or a threshold. */
    static final class Param {
        final String label;
        final String[] options;
        final double[] values;
        final int defaultIndex;

        Param(String label, String[] options, double[] values, int defaultIndex) {
            this.label = label;
            this.options = options;
            this.values = values;
            this.defaultIndex = defaultIndex;
        }
    }

    final String id, title, hint;
    final Category category;
    final Param[] params;

    AlertKind(String id, Category category, String title, String hint, Param... params) {
        this.id = id;
        this.category = category;
        this.title = title;
        this.hint = hint;
        this.params = params;
    }

    /** Official warnings and imminent severe weather ignore quiet hours and the daily limit. */
    boolean urgent() { return this == OFFICIAL || this == SEVERE; }

    private static String[] hours(int from, int to) {
        String[] labels = new String[to - from + 1];
        for (int h = from; h <= to; h++) labels[h - from] = (h % 12 == 0 ? 12 : h % 12) + ":00 " + (h < 12 ? "AM" : "PM");
        return labels;
    }

    private static double[] hourValues(int from, int to) {
        double[] values = new double[to - from + 1];
        for (int h = from; h <= to; h++) values[h - from] = h;
        return values;
    }
}
