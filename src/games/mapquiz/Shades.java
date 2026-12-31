// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package games.mapquiz;

import java.util.List;
import java.util.Random;

/**
 * Slightly lighter and darker versions of a colour, so that a player's countries are all
 * clearly theirs but never look like one blob: each country gets one of 5 shades, and
 * neighbours with the same owner always get different ones.
 * <p>
 * The shades change lightness only (in OKLab, which matches how the eye sees colour), so
 * they never drift towards another player's colour. How far they spread depends on how close
 * the nearest other colour on the map is: lots of room when colours are far apart, less when
 * two are close (e.g. Salmon and Red), so a lighter Red never looks like Salmon.
 */
final class Shades {
    static final int LEVELS = 2;          // shades go from -2 (darker) to +2 (lighter)
    static final double MAX_SPREAD = 0.11; // the most a shade can differ in lightness (at ±2)
    static final double MIN_SPREAD = 0.03;

    private Shades() {
        // only static methods
    }

    /**
     * How far a colour's shades can spread, given the other colours on the map.
     * @param hex the colour.
     * @param others the other owners' colours.
     * @return the lightness change at the lightest and darkest shade.
     */
    static double spread(String hex, List<String> others) {
        double nearest = Double.MAX_VALUE;
        double[] a = oklab(hex);
        for (String o : others) {
            if (o.equalsIgnoreCase(hex)) {
                continue;
            }
            double[] b = oklab(o);
            double d = Math.sqrt(sq(a[0] - b[0]) + sq(a[1] - b[1]) + sq(a[2] - b[2]));
            nearest = Math.min(nearest, d);
        }
        return Math.max(MIN_SPREAD, Math.min(MAX_SPREAD, nearest * 0.4));
    }

    /**
     * Picks a country's shade: the one most different from its neighbours with the same owner.
     * @param neighbourShades the shades of the country's neighbours that have the same owner.
     * @param random breaks ties.
     * @return -2 to 2.
     */
    static int pick(List<Integer> neighbourShades, Random random) {
        int best = 0;
        int bestGap = -1;
        int start = random.nextInt(2 * LEVELS + 1);
        for (int k = 0; k <= 2 * LEVELS; k++) {
            int level = (start + k) % (2 * LEVELS + 1) - LEVELS;
            int gap = 99;
            for (int n : neighbourShades) {
                gap = Math.min(gap, Math.abs(level - n));
            }
            if (gap > bestGap) {
                bestGap = gap;
                best = level;
            }
        }
        return best;
    }

    /**
     * A shade of a colour.
     * @param hex the colour, e.g. "#3672e9".
     * @param level -2 (darker) to 2 (lighter).
     * @param spread from spread().
     * @return the shade as a colour code.
     */
    static String shade(String hex, int level, double spread) {
        double[] lab = oklab(hex);
        lab[0] = Math.max(0.25, Math.min(0.97, lab[0] + spread * level / LEVELS));
        return toHex(lab);
    }

    /// COLOUR MATHS ===================================================================
    static double[] oklab(String hex) {
        double r = lin(hex, 1), g = lin(hex, 3), b = lin(hex, 5);
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        return new double[] {
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        };
    }

    static String toHex(double[] lab) {
        double l = lab[0] + 0.3963377774 * lab[1] + 0.2158037573 * lab[2];
        double m = lab[0] - 0.1055613458 * lab[1] - 0.0638541728 * lab[2];
        double s = lab[0] - 0.0894841775 * lab[1] - 1.2914855480 * lab[2];
        l = l * l * l;
        m = m * m * m;
        s = s * s * s;
        double r = 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s;
        double g = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s;
        double b = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s;
        return String.format("#%02x%02x%02x", gamma(r), gamma(g), gamma(b));
    }

    private static int gamma(double c) {
        c = Math.max(0, Math.min(1, c));
        double v = c <= 0.0031308 ? 12.92 * c : 1.055 * Math.pow(c, 1 / 2.4) - 0.055;
        return (int) Math.round(v * 255);
    }

    private static double lin(String hex, int at) {
        double c = Integer.parseInt(hex.substring(at, at + 2), 16) / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double sq(double x) {
        return x * x;
    }
}
