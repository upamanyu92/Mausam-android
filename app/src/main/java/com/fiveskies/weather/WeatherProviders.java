package com.fiveskies.weather;

import android.net.Uri;

import java.util.Locale;

final class WeatherProviders {
    enum Group {
        FORECAST("General Forecasts"),
        MAPS("Radar & Maps"),
        SPECIALTY("Detailed & Niche Data");

        final String title;

        Group(String title) { this.title = title; }
    }

    enum Link {
        WEATHER_CHANNEL(Group.FORECAST, "The Weather Channel", "Local forecast", "https://weather.com/weather/today/l/"),
        ACCUWEATHER(Group.FORECAST, "AccuWeather", "City search", "https://www.accuweather.com/en/search-locations?query="),
        ONE_WEATHER(Group.FORECAST, "1Weather", "Forecast app", "https://1weatherapp.com/"),
        WEAWOW(Group.FORECAST, "Weawow", "Forecast website", "https://weawow.com/"),
        YAHOO(Group.FORECAST, "Yahoo Weather", "Forecast app", "https://play.google.com/store/apps/details?id=com.yahoo.mobile.client.android.weather"),

        MYRADAR(Group.MAPS, "MyRadar", "Radar app", "https://play.google.com/store/apps/details?id=com.acmeaom.android.myradar"),
        WINDY_COM(Group.MAPS, "Windy.com", "Local wind map", "https://www.windy.com/?"),
        WINDY_APP(Group.MAPS, "Windy.app", "Wind and precipitation map", "https://windy.app/map"),
        RAINVIEWER(Group.MAPS, "RainViewer", "Rain radar", "https://www.rainviewer.com/map.html"),
        ZOOM_EARTH(Group.MAPS, "Zoom Earth", "Local radar and satellite maps", "https://zoom.earth/maps/radar/#view="),

        WEATHER_UNDERGROUND(Group.SPECIALTY, "Weather Underground", "Local personal weather station map", "https://www.wunderground.com/wundermap"),
        CARROT(Group.SPECIALTY, "CARROT Weather", "Weather app and custom widgets", "https://www.meetcarrot.com/weather/"),
        PLUME(Group.SPECIALTY, "Plume Labs", "Air quality app", "https://play.google.com/store/apps/details?id=com.plumelabs.air"),
        IQAIR(Group.SPECIALTY, "IQAir AirVisual", "Air quality map", "https://www.iqair.com/in-en/air-quality-map");

        final Group group;
        final String name, detail;
        private final String address;

        Link(Group group, String name, String detail, String address) {
            this.group = group;
            this.name = name;
            this.detail = detail;
            this.address = address;
        }

        String forCity(Weather.City city) {
            String latitude = String.format(Locale.US, "%.4f", city.latitude);
            String longitude = String.format(Locale.US, "%.4f", city.longitude);
            String coordinates = latitude + "," + longitude;
            switch (this) {
                case WEATHER_CHANNEL: return address + coordinates;
                case ONE_WEATHER: return address + "?lat=" + latitude + "&lon=" + longitude;
                case WEAWOW: return city.placeId > 0 ? address + "c" + city.placeId : address;
                case PLUME: return city.placeId > 0 ? plumeReport(city) : "https://air.plumelabs.com/air-quality/India";
                case YAHOO:
                    String state = yahooState(city.region);
                    return "https://weather.yahoo.com/in/" + (state.isEmpty() ? "" : state + "/"
                        + Uri.encode(city.name.toLowerCase(Locale.ROOT).replace(" ", "-")) + "/");
                case IQAIR: return address + "/india/" + slug(city.region) + "/" + slug(city.name);
                case ACCUWEATHER:
                    String place = slug(city.name);
                    String key;
                    switch (city.placeId) {
                        case 1275817: key="189781"; break;
                        case 1273294: place="new-delhi";key="187745";break;
                        case 1275339: key="204842";break;
                        case 1277333: key="204108";break;
                        case 1275004: key="206690";break;
                        default: return address + Uri.encode(city.name + ", " + city.region + ", India");
                    }
                    return "https://www.accuweather.com/en/in/"+place+"/"+key+"/weather-forecast/"+key;
                case WINDY_COM: return address + "wind," + coordinates + ",8";
                case ZOOM_EARTH: return address + coordinates + ",8z";
                case WEATHER_UNDERGROUND: return address + "?lat=" + latitude + "&lon=" + longitude + "&zoom=9";
                default: return address;
            }
        }
    }

    private static String slug(String text) {
        return Uri.encode(text.trim().toLowerCase(Locale.ROOT).replace(" ","-"));
    }

    static String plumeReport(Weather.City city) {
        String digits = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
        StringBuilder id = new StringBuilder();
        for (int n = city.placeId; n > 0; n /= 62) id.append(digits.charAt(n % 62));
        return "https://air.plumelabs.com/air-quality-in-" + Uri.encode(city.name) + "-" + id.reverse();
    }

    private static String yahooState(String region) {
        String[][] states = {{"Andhra Pradesh","ap"},{"Arunachal Pradesh","ar"},{"Assam","as"},{"Bihar","br"},
            {"Chhattisgarh","ct"},{"Delhi","dl"},{"Goa","ga"},{"Gujarat","gj"},{"Haryana","hr"},
            {"Himachal Pradesh","hp"},{"Jharkhand","jh"},{"Karnataka","ka"},{"Kerala","kl"},
            {"Madhya Pradesh","mp"},{"Maharashtra","mh"},{"Manipur","mn"},{"Meghalaya","ml"},
            {"Mizoram","mz"},{"Nagaland","nl"},{"Odisha","or"},{"Punjab","pb"},{"Rajasthan","rj"},
            {"Sikkim","sk"},{"Tamil Nadu","tn"},{"Telangana","tg"},{"Tripura","tr"},{"Uttar Pradesh","up"},
            {"Uttarakhand","ut"},{"West Bengal","wb"},{"Chandigarh","ch"},{"Puducherry","py"},
            {"Jammu and Kashmir","jk"},{"Andaman and Nicobar Islands","an"},{"Lakshadweep","ld"}};
        for (String[] state : states) if (state[0].equalsIgnoreCase(region)) return state[1];
        return "";
    }

    private WeatherProviders() {}
}
