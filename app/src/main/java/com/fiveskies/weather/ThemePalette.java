package com.fiveskies.weather;

/**
 * Single source of truth for the app's colours.
 *
 * Two palettes are defined: "Deep Teal" (dark) and "Sea Glass" (light). Every
 * surface, text colour and accent the UI draws in code comes from here, so the
 * two modes stay consistent with each other and with res/values/colors.xml.
 *
 * Text tokens are chosen for WCAG AA contrast (4.5:1 or better) against both the
 * window background and the FROST glass surface of the same mode.
 */
final class ThemePalette {
    // Text and accents
    final int text, muted, accent, cyan, amber, divider;
    /** Foreground used on top of ACTIVE (filled) buttons. */
    final int onActive;
    final int ripple;

    // Window chrome
    final int systemBar;
    final int[] backdrop;
    final int webBackground;

    // Glass surface fills: {top, middle, bottom}
    final int[] frost, hero, active, dialog;
    /** Reflective rim gradient drawn around every glass surface. */
    final int[] edge;

    // Daily temperature range bar
    final int[] rangeGradient;
    final int rangeTrack, rangeMarker;

    final boolean light;

    private ThemePalette(boolean light) {
        this.light = light;
        if (light) {
            // Sea Glass
            text = 0xFF12302F;
            muted = 0xFF3D5958;
            accent = 0xFF22605A;
            cyan = 0xFF0E5D67;
            amber = 0xFF7A4110;
            divider = 0x33416B66;
            onActive = 0xFFFFFFFF;
            ripple = 0x2612302F;

            systemBar = 0xFFDCEBE6;
            backdrop = new int[]{0xFFDCEBE6, 0xFFE9F3EF, 0xFFD2E5E2};
            webBackground = 0xFFF2F8F6;

            frost = new int[]{0xE0FFFFFF, 0xD2F6FBF9, 0xDCEDF5F2};
            hero = new int[]{0xC4F7FBFA, 0xB4EDF5F2, 0xC6E1EEEA};
            active = new int[]{0xFF2E6D65, 0xFF27635C, 0xFF225957};
            dialog = new int[]{0xFAF7FBFA, 0xFCF0F7F4, 0xFBE9F3F0};
            edge = new int[]{0xE6FFFFFF, 0x40FFFFFF, 0x5C8DB8B1};

            rangeGradient = new int[]{0xFF2F8F86, 0xFF5E8E7E, 0xFFC7703C};
            rangeTrack = 0x33416B66;
            rangeMarker = 0xFF12302F;
        } else {
            // Deep Teal
            text = 0xFFEFF7F3;
            muted = 0xFFBCD0CB;
            accent = 0xFFA6DACA;
            cyan = 0xFF9BDFE0;
            amber = 0xFFEFC892;
            divider = 0x40A8C9C2;
            onActive = 0xFF0E2B29;
            ripple = 0x33FFFFFF;

            systemBar = 0xFF11272C;
            backdrop = new int[]{0xFF11272C, 0xFF1C3536, 0xFF162C37};
            webBackground = 0xFF11272C;

            frost = new int[]{0x92567570, 0x90253E41, 0x96405C60};
            hero = new int[]{0xD43D5D59, 0xCA263E43, 0xCE34555B};
            active = new int[]{0xFFC3E2D1, 0xFFAED4CC, 0xFFACD2D3};
            dialog = new int[]{0xF52B4445, 0xFC203538, 0xFA294347};
            edge = new int[]{0x99E4F5EF, 0x24CDE8E1, 0x5C86D3C8};

            rangeGradient = new int[]{0xFF8CE9D9, 0xFFB9DCC6, 0xFFFAC4AB};
            rangeTrack = 0x40A8C9C2;
            rangeMarker = 0xFFFFFFFF;
        }
    }

    private static final ThemePalette LIGHT = new ThemePalette(true);
    private static final ThemePalette DARK = new ThemePalette(false);

    static ThemePalette of(boolean light) { return light ? LIGHT : DARK; }

    int[] fill(GlassSurface.Tone tone) {
        switch (tone) {
            case HERO: return hero;
            case ACTIVE: return active;
            case DIALOG: return dialog;
            default: return frost;
        }
    }
}
