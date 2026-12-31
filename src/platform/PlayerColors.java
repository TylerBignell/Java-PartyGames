// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

/**
 * The colours players can have for their icon (a coloured circle with their initials).
 * <p>
 * There are 30: the six main colours (red, orange, yellow, green, blue and purple, the
 * colours of the whole project) and 24 extras, picked to look good on the dark background
 * and to be as different from each other and from the main six as possible. There's no
 * white, black or grey: those mean "background", "outline" and "off".
 * <p>
 * The colour picker always offers 6 colours: every free main colour first, then extras.
 * Each extra on offer is the one that looks most different from every colour in use and on
 * offer, so whoever joins next always gets colours that stand apart from everyone else's.
 * When someone takes a colour, one more extra appears at the end; when a main colour is
 * freed (its player left or changed colour), it comes back in its usual place and the
 * newest extra drops off. If more than 30 people join, colours can repeat.
 * <p>
 * Colours are only kept while the program runs, so everyone picks fresh each game night.
 */
public final class PlayerColors {
    /// CLASS ATTRIBUTES ===================================================================
    public static final int MAIN = 6;     // the main colours: always offered first
    public static final int OFFERED = 6;  // how many colours the picker shows

    // {name, colour}: the main six, then the extras. The extras were picked to look as
    // different as possible from the main six and from each other (at least 0.1 apart as the
    // eye sees colour), while staying bright, clear colours (no neon, no muddy browns).
    private static final String[][] COLORS = {
        {"Red", "#e94b4d"}, {"Orange", "#fd8a1c"}, {"Yellow", "#fcd21c"},
        {"Green", "#1bc87c"}, {"Blue", "#3672e9"}, {"Purple", "#b97bfd"},
        {"Blush", "#ff9cb3"}, {"Rose", "#d68585"}, {"Brick", "#ad6351"},
        {"Peach", "#feb98b"}, {"Old gold", "#b3a90f"}, {"Olive", "#73833a"},
        {"Lime", "#89d000"}, {"Grass", "#30a100"}, {"Mint", "#a8db9d"},
        {"Spring green", "#7ef962"}, {"Turquoise", "#0bdac9"}, {"Teal", "#43b2ac"},
        {"Aqua", "#6cf6fd"}, {"Ocean", "#1b8fa5"}, {"Sky", "#22b8fb"},
        {"Periwinkle", "#768edc"}, {"Lavender", "#b6adf3"}, {"Violet", "#914de6"},
        {"Mauve", "#8c69a7"}, {"Orchid", "#f791fd"}, {"Cotton candy", "#fec0f7"},
        {"Heather", "#c66eb4"}, {"Fuchsia", "#c72da2"}, {"Hot pink", "#ff71bb"},
    };
    // each colour as the eye sees it (OKLab), for measuring how different two colours look
    private static final double[][] LAB = new double[COLORS.length][];
    static {
        for (int i = 0; i < COLORS.length; i++) {
            LAB[i] = oklab(COLORS[i][1]);
        }
    }
    public static final String DARK_INK = "#14161c";  // initials on light colours
    public static final String LIGHT_INK = "#ffffff"; // initials on darker colours

    private PlayerColors() {
        // only static methods
    }

    /// METHODS ===================================================================
    /** @return how many colours there are (30). */
    public static int count() {
        return COLORS.length;
    }

    /**
     * @param index a colour's number (0 = red).
     * @return its name, e.g. "Red".
     */
    public static String name(int index) {
        return COLORS[index][0];
    }

    /**
     * @param index a colour's number (0 = red).
     * @return its colour code, e.g. "#e94b4d".
     */
    public static String hex(int index) {
        return COLORS[index][1];
    }

    /**
     * The colour for the initials on top of a colour: white where it's easy to read
     * (at least 3:1 contrast, the guideline for bold text), otherwise dark.
     * @param index a colour's number.
     * @return DARK_INK or LIGHT_INK.
     */
    public static String ink(int index) {
        return inkFor(hex(index));
    }

    /**
     * The colour for text on top of any colour: white on darker colours (where it's
     * easy to read, at least 3:1 contrast), otherwise near-black.
     * @param h the colour, e.g. "#3672e9".
     * @return DARK_INK or LIGHT_INK.
     */
    public static String inkFor(String h) {
        double lum = 0.2126 * channel(h, 1) + 0.7152 * channel(h, 3) + 0.0722 * channel(h, 5);
        return 1.05 / (lum + 0.05) >= 3.0 ? LIGHT_INK : DARK_INK;
    }

    /**
     * One part of a colour (red, green or blue) as the eye sees its brightness.
     * @param hex e.g. "#e94b4d".
     * @param at where the part starts in the text (1, 3 or 5).
     * @return 0 (none) to 1 (full).
     */
    private static double channel(String hex, int at) {
        double c = Integer.parseInt(hex.substring(at, at + 2), 16) / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /**
     * How different two colours look: the distance between them as the eye sees colour
     * (OKLab). Around 0.1 is clearly different; 0.02 is hard to tell apart.
     * @param a a colour's number.
     * @param b another colour's number.
     * @return the distance.
     */
    public static double difference(int a, int b) {
        double dl = LAB[a][0] - LAB[b][0], da = LAB[a][1] - LAB[b][1], db = LAB[a][2] - LAB[b][2];
        return Math.sqrt(dl * dl + da * da + db * db);
    }

    /**
     * The colours someone can pick right now: every free main colour, then the extras that
     * look most different from everything in use and on offer, up to 6 in all. If every
     * colour is taken, all of them (colours repeat).
     * @param everyone everyone who has joined (playing or waiting).
     * @return the colours' numbers, main colours first.
     */
    public static List<Integer> open(Collection<Player> everyone) {
        boolean[] used = new boolean[COLORS.length];
        for (Player p : everyone) {
            if (p.getColor() >= 0 && p.getColor() < COLORS.length) {
                used[p.getColor()] = true;
            }
        }
        List<Integer> open = new ArrayList<>();
        for (int i = 0; i < MAIN; i++) {
            if (!used[i]) {
                open.add(i);
            }
        }
        // add extras one at a time, each the farthest from everything in use or already offered
        while (open.size() < OFFERED) {
            int best = -1;
            double bestGap = -1;
            for (int i = MAIN; i < COLORS.length; i++) {
                if (used[i] || open.contains(i)) {
                    continue;
                }
                double gap = Double.MAX_VALUE;
                for (int j = 0; j < COLORS.length; j++) {
                    if (used[j] || open.contains(j)) {
                        gap = Math.min(gap, difference(i, j));
                    }
                }
                if (gap > bestGap) {
                    bestGap = gap;
                    best = i;
                }
            }
            if (best < 0) {
                break; // no free extras left
            }
            open.add(best);
        }
        if (open.isEmpty()) {
            for (int i = 0; i < COLORS.length; i++) {
                open.add(i); // everything is taken: colours can repeat now
            }
        }
        return open;
    }

    /**
     * A random colour for someone who didn't pick one: one of the free main colours if there
     * are any, otherwise one of the extras on offer. If every colour is taken, one of the
     * least used ones.
     * @param everyone everyone who has joined.
     * @param random the random generator.
     * @return the colour's number.
     */
    public static int random(Collection<Player> everyone, Random random) {
        List<Integer> open = open(everyone);
        if (open.size() == COLORS.length && everyone.size() >= COLORS.length) {
            HashMap<Integer, Integer> uses = new HashMap<>();
            for (Player p : everyone) {
                uses.merge(p.getColor(), 1, Integer::sum);
            }
            int fewest = Integer.MAX_VALUE;
            for (int i = 0; i < COLORS.length; i++) {
                fewest = Math.min(fewest, uses.getOrDefault(i, 0));
            }
            List<Integer> least = new ArrayList<>();
            for (int i = 0; i < COLORS.length; i++) {
                if (uses.getOrDefault(i, 0) == fewest) {
                    least.add(i);
                }
            }
            return least.get(random.nextInt(least.size()));
        }
        List<Integer> main = new ArrayList<>();
        for (int i : open) {
            if (i < MAIN) {
                main.add(i);
            }
        }
        List<Integer> from = main.isEmpty() ? open : main;
        return from.get(random.nextInt(from.size()));
    }

    /**
     * A colour as the eye sees it: OKLab (lightness, green-red, blue-yellow).
     * @param hex e.g. "#e94b4d".
     * @return {L, a, b}.
     */
    private static double[] oklab(String hex) {
        double r = linear(hex, 1), g = linear(hex, 3), b = linear(hex, 5);
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        return new double[] {
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        };
    }

    private static double linear(String hex, int at) {
        double c = Integer.parseInt(hex.substring(at, at + 2), 16) / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /**
     * The palette and which colours can be picked now, as JSON for the phones' colour picker.
     * @param everyone everyone who has joined.
     * @return e.g. ,"palette":[{"name":"Red","hex":"#e94b4d","ink":"#ffffff"},...],"openColors":[0,1,2]
     */
    static String pickerJson(Collection<Player> everyone) {
        StringBuilder sb = new StringBuilder(",\"palette\":[");
        for (int i = 0; i < COLORS.length; i++) {
            sb.append(i > 0 ? "," : "").append("{\"name\":").append(Json.text(name(i)))
              .append(",\"hex\":").append(Json.text(hex(i)))
              .append(",\"ink\":").append(Json.text(ink(i))).append('}');
        }
        sb.append("],\"openColors\":").append(open(everyone));
        return sb.toString().replace(", ", ","); // List.toString puts spaces after commas
    }
}
