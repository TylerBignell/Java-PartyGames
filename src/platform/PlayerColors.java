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
 * They unlock in stages of 6: everyone picks from the first 6 (red, orange, yellow, green,
 * blue, purple) until all 6 are taken, then the next 6 unlock, and so on up to 30.
 * Each stage was chosen to be as different as possible from the colours before it, and
 * every colour is bright enough to stand out on the dark background.
 * If more than 30 people join, colours can repeat (the initials still tell them apart).
 * <p>
 * Colours are only kept while the program runs, so everyone picks fresh each game night.
 */
public final class PlayerColors {
    /// CLASS ATTRIBUTES ===================================================================
    public static final int PER_STAGE = 6;

    // {name, colour}, in the order they unlock
    private static final String[][] COLORS = {
        // stage 1
        {"Red", "#e5484d"}, {"Orange", "#ff8a1f"}, {"Yellow", "#ffd60a"},
        {"Green", "#2fbf71"}, {"Blue", "#3b82f6"}, {"Purple", "#9b5de5"},
        // stage 2
        {"Cyan", "#1ae0ff"}, {"Pink", "#ff4dac"}, {"Lime", "#94ff1a"},
        {"Light blue", "#b2ccff"}, {"Copper", "#b26634"}, {"Light pink", "#eec4dd"},
        // stage 3
        {"Cream", "#e0eec4"}, {"Peach", "#ffd1b2"}, {"Gold", "#b29034"},
        {"Aqua", "#1affe0"}, {"Ocean", "#3499b2"}, {"Olive", "#99b234"},
        // stage 4
        {"Salmon", "#ec9993"}, {"Lilac", "#d493ec"}, {"White", "#f2f2f2"},
        {"Teal", "#34b2a1"}, {"Ice", "#bef4f0"}, {"Sky", "#4db8ff"},
        // stage 5
        {"Mint", "#1aff94"}, {"Flame", "#ff571a"}, {"Lemon", "#f6ff80"},
        {"Apricot", "#f2b55a"}, {"Magenta", "#ff1aff"}, {"Periwinkle", "#9393ec"},
    };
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
     * @return its colour code, e.g. "#e5484d".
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
     * @param h the colour, e.g. "#3b82f6".
     * @return DARK_INK or LIGHT_INK.
     */
    public static String inkFor(String h) {
        double lum = 0.2126 * channel(h, 1) + 0.7152 * channel(h, 3) + 0.0722 * channel(h, 5);
        return 1.05 / (lum + 0.05) >= 3.0 ? LIGHT_INK : DARK_INK;
    }

    /**
     * One part of a colour (red, green or blue) as the eye sees its brightness.
     * @param hex e.g. "#e5484d".
     * @param at where the part starts in the text (1, 3 or 5).
     * @return 0 (none) to 1 (full).
     */
    private static double channel(String hex, int at) {
        double c = Integer.parseInt(hex.substring(at, at + 2), 16) / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /**
     * The colours someone can pick right now: the free colours in the first stage that
     * still has any (earlier stages are all taken). If every colour is taken, all of them.
     * @param everyone everyone who has joined (playing or waiting).
     * @return the colours' numbers.
     */
    public static List<Integer> open(Collection<Player> everyone) {
        boolean[] used = new boolean[COLORS.length];
        for (Player p : everyone) {
            if (p.getColor() >= 0 && p.getColor() < COLORS.length) {
                used[p.getColor()] = true;
            }
        }
        List<Integer> open = new ArrayList<>();
        for (int stage = 0; stage * PER_STAGE < COLORS.length && open.isEmpty(); stage++) {
            for (int i = stage * PER_STAGE; i < Math.min((stage + 1) * PER_STAGE, COLORS.length); i++) {
                if (!used[i]) {
                    open.add(i);
                }
            }
        }
        if (open.isEmpty()) {
            for (int i = 0; i < COLORS.length; i++) {
                open.add(i); // everything is taken: colours can repeat now
            }
        }
        return open;
    }

    /**
     * A random colour for someone who didn't pick one: one of the open colours.
     * If every colour is taken, one of the least used ones.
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
            open = least;
        }
        return open.get(random.nextInt(open.size()));
    }

    /**
     * The palette and which colours can be picked now, as JSON for the phones' colour picker.
     * @param everyone everyone who has joined.
     * @return e.g. ,"palette":[{"name":"Red","hex":"#e5484d","ink":"#ffffff"},...],"openColors":[0,1,2]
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
