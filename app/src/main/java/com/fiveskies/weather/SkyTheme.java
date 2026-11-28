package com.fiveskies.weather;

/**
 * Colours for the sky-driven look: a rich full-screen gradient that follows the weather and
 * time of day, with frosted glass cards and pills derived from it.
 *
 * Text colours are the same in every sky so they can be baked into views; the sky gradients are
 * kept deep enough that white text stays at WCAG AA contrast (4.5:1) over the gradient, the glass
 * cards and the pills in every preset. Mirrored loosely in res/values/colors.xml.
 */
final class SkyTheme {
    // Text and accents: identical for every sky.
    static final int TEXT = 0xFFFFFFFF;
    static final int MUTED = 0xFFF0F5FD;
    static final int ACCENT = 0xFFD9F4FF;
    static final int CYAN = 0xFFCDF3FF;
    static final int AMBER = 0xFFFFE8B8;
    /** Foreground on the white selected pill. */
    static final int ON_ACTIVE = 0xFF11305F;
    static final int DIVIDER = 0x33FFFFFF;
    static final int RIPPLE = 0x33FFFFFF;
    /** Window background shown before the first frame. */
    static final int WINDOW = 0xFF1B47A0;

    enum Mood { CLEAR, PARTLY, CLOUDY, FOG, RAIN, STORM, SNOW }

    final Mood mood;
    final boolean night;
    /** Backdrop gradient, top to bottom. */
    final int top, mid, bottom;
    /** Frosted card fill: white glass. */
    final int cardTop, cardBottom;
    /** Translucent dark fill for pill buttons. */
    final int pill;
    /** Selected pill and primary button. */
    final int active;
    /** Dialog panel. */
    final int dialog;

    private SkyTheme(Mood mood, boolean night, int top, int mid, int bottom) {
        this.mood = mood;
        this.night = night;
        this.top = top;
        this.mid = mid;
        this.bottom = bottom;
        this.cardTop = 0x12FFFFFF;      // ~7% white
        this.cardBottom = 0x08FFFFFF;   // ~3% white
        this.pill = 0x38000000;         // ~22% black
        this.active = 0xF5FFFFFF;
        this.dialog = 0xFA000000 | (darken(bottom, .42f) & 0xFFFFFF);
    }

    private static int darken(int color, float factor) {
        int r = Math.round(((color >> 16) & 255) * factor);
        int g = Math.round(((color >> 8) & 255) * factor);
        int b = Math.round((color & 255) * factor);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static SkyTheme day(Mood m, int top, int mid, int bottom) { return new SkyTheme(m, false, top, mid, bottom); }
    private static SkyTheme night(Mood m, int top, int mid, int bottom) { return new SkyTheme(m, true, top, mid, bottom); }
    private static SkyTheme nightOf(SkyTheme d) {
        return night(d.mood, darken(d.top, .42f), darken(d.mid, .46f), darken(d.bottom, .52f));
    }

    private static final SkyTheme[] DAY = {
        day(Mood.CLEAR,  0xFF17409A, 0xFF2556A8, 0xFF2D5A98),
        day(Mood.PARTLY, 0xFF1F4690, 0xFF2D5A95, 0xFF35608E),
        day(Mood.CLOUDY, 0xFF38465E, 0xFF425270, 0xFF4A5C78),
        day(Mood.FOG,    0xFF3F4F59, 0xFF465763, 0xFF4A5C69),
        day(Mood.RAIN,   0xFF223450, 0xFF2D4564, 0xFF37546F),
        day(Mood.STORM,  0xFF1A1F3D, 0xFF2A2F57, 0xFF3A3F6E),
        day(Mood.SNOW,   0xFF314C75, 0xFF3A567F, 0xFF405E85),
    };
    private static final SkyTheme[] NIGHT = new SkyTheme[DAY.length];
    static {
        for (int i = 0; i < DAY.length; i++) NIGHT[i] = nightOf(DAY[i]);
        NIGHT[Mood.CLEAR.ordinal()] = night(Mood.CLEAR, 0xFF060A1E, 0xFF0F1B45, 0xFF1B2C60);
    }

    static Mood moodOf(WeatherSceneKind kind) {
        switch (kind) {
            case PARTLY_CLOUDY: return Mood.PARTLY;
            case CLOUDY: return Mood.CLOUDY;
            case FOG: return Mood.FOG;
            case DRIZZLE: case RAIN: case HEAVY_RAIN: case SHOWERS: return Mood.RAIN;
            case THUNDER: case SNOW_THUNDER: return Mood.STORM;
            case SNOW: case BLIZZARD: case SLEET: case ICE: return Mood.SNOW;
            default: return Mood.CLEAR;
        }
    }

    static SkyTheme of(WeatherSceneKind kind, boolean night) {
        int i = moodOf(kind).ordinal();
        return night ? NIGHT[i] : DAY[i];
    }

    static SkyTheme[] all() {
        SkyTheme[] list = new SkyTheme[DAY.length * 2];
        System.arraycopy(DAY, 0, list, 0, DAY.length);
        System.arraycopy(NIGHT, 0, list, DAY.length, NIGHT.length);
        return list;
    }
}
