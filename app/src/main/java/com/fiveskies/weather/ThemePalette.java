package com.fiveskies.weather;

/**
 * Single source of truth for the app's colours.
 *
 * The look is a bold "pop" style: flat surfaces, hairline borders, hard-edged
 * extruded buttons and one electric volt-lime accent.
 *   - Noir  (dark):  near-black canvas, graphite cards, volt accent.
 *   - Paper (light): warm off-white canvas, white cards, black ink, volt on black.
 *
 * Text tokens are chosen for WCAG AA contrast (4.5:1 or better) against the window
 * background and the card surface of the same mode. Mirrored in res/values/colors.xml.
 */
final class ThemePalette {
    // Text and accents
    final int text, muted, accent, cyan, amber, divider;
    /** Foreground used on top of ACTIVE (filled) buttons. */
    final int onActive;
    final int ripple;

    // Window chrome
    final int systemBar, backdrop, webBackground;

    // Flat card surface
    final int card, cardBorder;
    // Hero (main city) card
    final int hero, heroBorder, heroEdge;
    // Secondary extruded button
    final int plunk, plunkBorder, plunkEdge;
    // Primary (filled) extruded button
    final int active, activeBorder, activeEdge;
    // Dialog window
    final int dialog, dialogBorder;

    // Daily temperature range bar
    final int[] rangeGradient;
    final int rangeTrack, rangeMarker;

    /** Sky strip colour multiplier: deepens the panorama in dark mode. */
    final float skyDim;

    final boolean light;

    private ThemePalette(boolean light) {
        this.light = light;
        if (light) {
            // Paper
            text = 0xFF111111;
            muted = 0xFF5A5852;
            accent = 0xFF3F5200;
            cyan = 0xFF00606B;
            amber = 0xFF8A4A00;
            divider = 0x26000000;
            onActive = 0xFFD7FF3F;
            ripple = 0x1F000000;

            systemBar = backdrop = 0xFFF3F0E8;
            webBackground = 0xFFF3F0E8;

            card = 0xFFFFFFFF;
            cardBorder = 0xFFD5D1C4;
            hero = 0xFFFFFFFF;
            heroBorder = 0xFF111111;
            heroEdge = 0xFF111111;
            plunk = 0xFFFFFFFF;
            plunkBorder = 0xFF111111;
            plunkEdge = 0xFF111111;
            active = 0xFF111111;
            activeBorder = 0xFF111111;
            activeEdge = 0xFF7C9300;
            dialog = 0xFFFFFFFF;
            dialogBorder = 0xFF111111;

            rangeGradient = new int[]{0xFF00838F, 0xFF7C9300, 0xFFD9480F};
            rangeTrack = 0x26000000;
            rangeMarker = 0xFF111111;
            skyDim = 1f;
        } else {
            // Noir
            text = 0xFFF4F4F0;
            muted = 0xFFA2A2A8;
            accent = 0xFFD7FF3F;
            cyan = 0xFF6BE4E8;
            amber = 0xFFFFB84D;
            divider = 0x33FFFFFF;
            onActive = 0xFF0A0A0B;
            ripple = 0x33FFFFFF;

            systemBar = backdrop = 0xFF0A0A0B;
            webBackground = 0xFF0A0A0B;

            card = 0xFF151517;
            cardBorder = 0xFF2A2A2E;
            hero = 0xFF1A1A1D;
            heroBorder = 0xFF3A3A40;
            heroEdge = 0xFF2B2B30;
            plunk = 0xFF1C1C1F;
            plunkBorder = 0xFF6E6E78;
            plunkEdge = 0xFF2E2E34;
            active = 0xFFD7FF3F;
            activeBorder = 0xFFD7FF3F;
            activeEdge = 0xFF8EA824;
            dialog = 0xFF141416;
            dialogBorder = 0xFF3A3A40;

            rangeGradient = new int[]{0xFF6BE4E8, 0xFFD7FF3F, 0xFFFF8A4D};
            rangeTrack = 0x33FFFFFF;
            rangeMarker = 0xFFFFFFFF;
            skyDim = .5f;
        }
    }

    private static final ThemePalette LIGHT = new ThemePalette(true);
    private static final ThemePalette DARK = new ThemePalette(false);

    static ThemePalette of(boolean light) { return light ? LIGHT : DARK; }
}
