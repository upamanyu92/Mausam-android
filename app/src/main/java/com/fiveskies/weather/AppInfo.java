package com.fiveskies.weather;

/** App identity shared by network requests and exported files. Keep VERSION in sync with versionName in app/build.gradle. */
final class AppInfo {
    static final String NAME = "Mausam";
    static final String VERSION = "2.7";
    /** Sent to every weather, alert and provider endpoint (required by the MET Norway terms of service). */
    static final String USER_AGENT = NAME + "/" + VERSION + " Android (com.fiveskies.weather.glass)";

    private AppInfo() { }
}
