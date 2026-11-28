package com.fiveskies.weather;

/**
 * Converts a PM2.5 concentration to the AQI scales different apps use, so readings can be compared.
 * Only PM2.5 is considered, so these are approximations of the full index, which also weighs other pollutants.
 */
final class AqiScales {
    private AqiScales() { }

    // US EPA PM2.5 breakpoints (2024): concentration µg/m³ -> index.
    private static final double[][] US = {
        {0, 9.0, 0, 50}, {9.1, 35.4, 51, 100}, {35.5, 55.4, 101, 150},
        {55.5, 125.4, 151, 200}, {125.5, 225.4, 201, 300}, {225.5, 325.4, 301, 500}};
    // India CPCB PM2.5 sub-index breakpoints.
    private static final double[][] INDIA = {
        {0, 30, 0, 50}, {31, 60, 51, 100}, {61, 90, 101, 200},
        {91, 120, 201, 300}, {121, 250, 301, 400}, {251, 500, 401, 500}};

    static double us(double pm25) { return index(US, pm25); }

    static double india(double pm25) { return index(INDIA, pm25); }

    private static double index(double[][] table, double pm25) {
        if (!(pm25 >= 0) || Double.isInfinite(pm25)) return Double.NaN;
        for (double[] band : table) {
            if (pm25 <= band[1] || band == table[table.length - 1]) {
                double c = Math.max(band[0], Math.min(band[1], pm25));
                return band[2] + (band[3] - band[2]) * (c - band[0]) / (band[1] - band[0]);
            }
        }
        return Double.NaN;
    }

}
