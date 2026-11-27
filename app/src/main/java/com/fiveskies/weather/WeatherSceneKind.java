package com.fiveskies.weather;

enum WeatherSceneKind {
    CLEAR("Sunny"), FAIR("Mostly clear"), PARTLY_CLOUDY("Partly cloudy"), CLOUDY("Cloudy"),
    FOG("Fog"), DRIZZLE("Drizzle"), RAIN("Rain"), HEAVY_RAIN("Heavy rain"), SHOWERS("Rain showers"),
    SLEET("Sleet"), SNOW("Snow"), BLIZZARD("Blowing snow"), ICE("Freezing precipitation"),
    THUNDER("Thunderstorm"), SNOW_THUNDER("Snow with thunder"), UNKNOWN("Weather unavailable");

    private final String description;

    WeatherSceneKind(String description) {
        this.description = description;
    }

    String description(boolean day) {
        return this == CLEAR && !day ? "Clear night" : description;
    }

    static WeatherSceneKind fromText(String description) {
        String s=description.toLowerCase(java.util.Locale.ROOT);
        if(s.contains("thunder")) return s.contains("snow") ? SNOW_THUNDER : THUNDER;
        if(s.contains("blizzard")) return BLIZZARD;
        if(s.contains("sleet") || s.contains("mixed")) return SLEET;
        if(s.contains("freezing") || s.contains("ice") || s.contains("hail")) return ICE;
        if(s.contains("snow") || s.contains("flurr")) return SNOW;
        if(s.contains("drizzle")) return DRIZZLE;
        if(s.contains("shower")) return SHOWERS;
        if(s.contains("rain")) return s.contains("heavy") ? HEAVY_RAIN : RAIN;
        if(s.contains("fog") || s.contains("haze") || s.contains("mist") || s.contains("smoke")) return FOG;
        if(s.contains("partly") || s.contains("scattered")) return PARTLY_CLOUDY;
        if(s.contains("mostly clear") || s.contains("mostly sunny")) return FAIR;
        if(s.contains("cloud") || s.contains("overcast")) return CLOUDY;
        if(s.contains("clear") || s.contains("sunny")) return CLEAR;
        return UNKNOWN;
    }

    static WeatherSceneKind fromForecast(int code, double hourlyRain) {
        switch (code) {
            case 0: return CLEAR;
            case 1: return FAIR;
            case 2: return PARTLY_CLOUDY;
            case 3: return CLOUDY;
            case 45: return FOG;
            case 61: return hourlyRain >= 4 ? HEAVY_RAIN : hourlyRain > 0 && hourlyRain < .5 ? DRIZZLE : RAIN;
            case 66: return SLEET;
            case 71: return SNOW;
            case 80: return hourlyRain >= 4 ? HEAVY_RAIN : SHOWERS;
            case 95: return THUNDER;
            default: return UNKNOWN;
        }
    }

    static WeatherSceneKind fromObservation(int code) {
        switch (code) {
            case 113: return CLEAR;
            case 116: return PARTLY_CLOUDY;
            case 119: case 122: return CLOUDY;
            case 143: case 248: case 260: return FOG;
            case 263: case 266: return DRIZZLE;
            case 293: case 296: case 299: case 302: return RAIN;
            case 305: case 308: case 359: return HEAVY_RAIN;
            case 176: case 353: case 356: return SHOWERS;
            case 182: case 317: case 320: case 362: case 365: return SLEET;
            case 185: case 281: case 284: case 311: case 314:
            case 350: case 374: case 377: return ICE;
            case 179: case 323: case 326: case 329: case 332: case 335: case 338:
            case 368: case 371: return SNOW;
            case 227: case 230: return BLIZZARD;
            case 200: case 386: case 389: return THUNDER;
            case 392: case 395: return SNOW_THUNDER;
            default: return UNKNOWN;
        }
    }
}
