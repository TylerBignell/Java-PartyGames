// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package games.mapquiz;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import platform.PlayerColors;

/**
 * Colours in the MAP QUIZ logo's world map, differently every time it loads: like a moment
 * from a real game.
 * <ul>
 *   <li>One piece in each of the six continents is coloured in, each a different main
 *       colour, faded a little towards the grey land so the map stays calm. Each piece is
 *       only in one continent. Pieces mostly hidden behind the title are skipped, so the
 *       colour always shows, and bigger pieces are likelier, so it's easy to see.</li>
 *   <li>The six map pins at the sides (three on each side) get the six main colours, one
 *       each, in a random order.</li>
 * </ul>
 */
final class MapQuizLogo {
    // one piece is coloured in each of the six continents (North and South America, Europe,
    // Africa, Asia, Oceania), picked from those mostly outside the title's dark patch
    static final String[] CONTINENTS = {"na", "sa", "eu", "af", "as", "oc"};
    static final int MIN_VISIBLE = 45;   // % of a piece that must show to be picked (else the most showing)
    static final double SOFTEN = 0.35;   // how faded the colours are (0 = full colour)
    static final String LAND = "#3a4150";                // the grey land (and uncoloured pieces)
    static final double MIN_AREA = 190;          // only pieces at least this big are coloured (small islands stay grey)
    // every piece has a light outline, so the map reads as countries even where it's grey
    static final String BORDER = " stroke=\"#9aa3b2\" stroke-width=\"1.5\"";
    // each piece of the map in the logo: its code, size, neighbours, continent and how much of
    // it shows (%): <path data-c="FR" data-a="123" data-n="BE DE" data-k="eu" data-v="48" fill="#2a2f3a" ...
    private static final Pattern COUNTRY = Pattern.compile(
            "<path data-c=\"([A-Z]{2})\" data-a=\"(\\d+)\" data-n=\"([A-Z ]*)\" data-k=\"([a-z]*)\" data-v=\"(\\d+)\" fill=\"(#[0-9a-f]{6})\"");

    // a pin slot in the logo: <g data-pin-slot="x y tilt size"/> (x, y = where the point is)
    private static final Pattern PIN_SLOT = Pattern.compile("<g data-pin-slot=\"([-\\d.]+) ([-\\d.]+) ([-\\d.]+) ([\\d.]+)\"/>");
    // a map pin, point at (0, 0): a round head 60 wide, and a curved point
    private static final String PIN = "M0,0 C-8,-16 -30,-34 -30,-58 A30,30 0 1 1 30,-58 C30,-34 8,-16 0,0 Z";

    private MapQuizLogo() {
        // only static methods
    }

    static String draw(String svg, Random random) {
        return draw(svg, random, SOFTEN);
    }

    /**
     * Colours one piece in each of the six continents, each a different main colour, faded a
     * little towards the grey land so the map stays calm.
     * @param soften how far each colour is faded towards the grey land (0 = full colour).
     */
    static String draw(String svg, Random random, double soften) {
        // each continent's pieces that mostly show (not hidden behind the title)
        Map<String, List<String>> showing = new HashMap<>();
        Map<String, String> mostShowing = new HashMap<>();
        Map<String, Integer> visible = new HashMap<>();
        Map<String, Double> weight = new HashMap<>(); // bigger, more visible pieces are likelier
        Matcher m = COUNTRY.matcher(svg);
        while (m.find()) {
            String c = m.group(1), k = m.group(4);
            int v = Integer.parseInt(m.group(5));
            if (k.isEmpty() || Double.parseDouble(m.group(2)) < MIN_AREA) {
                continue;
            }
            visible.put(c, v);
            weight.put(c, Math.sqrt(Double.parseDouble(m.group(2))) * v); // (sqrt: so Russia doesn't always win)
            if (v >= MIN_VISIBLE) {
                showing.computeIfAbsent(k, x -> new ArrayList<>()).add(c);
            }
            if (!mostShowing.containsKey(k) || v > visible.get(mostShowing.get(k))) {
                mostShowing.put(k, c);
            }
        }
        ArrayList<Integer> six = new ArrayList<>();
        for (int i = 0; i < PlayerColors.MAIN; i++) {
            six.add(i);
        }
        Collections.shuffle(six, random);
        Map<String, String> fill = new HashMap<>();
        int n = 0;
        for (String k : CONTINENTS) {
            List<String> options = showing.getOrDefault(k, List.of());
            String c = options.isEmpty() ? mostShowing.get(k) : pick(options, weight, random);
            if (c != null) {
                fill.put(c, fade(PlayerColors.hex(six.get(n++ % six.size())), soften));
            }
        }
        // write the colours in
        StringBuilder out = new StringBuilder();
        m = COUNTRY.matcher(svg);
        while (m.find()) {
            String c = m.group(1);
            String f = (fill.containsKey(c) ? fill.get(c) : LAND) + "\"" + BORDER;
            m.appendReplacement(out, Matcher.quoteReplacement(m.group(0).substring(0, m.group(0).lastIndexOf("fill=\""))
                    + "fill=\"" + f));
        }
        m.appendTail(out);
        return pins(out.toString(), random);
    }

    /** A random piece, likelier the bigger and more visible it is. */
    private static String pick(List<String> options, Map<String, Double> weight, Random random) {
        double total = 0;
        for (String c : options) {
            total += weight.get(c);
        }
        double r = random.nextDouble() * total;
        for (String c : options) {
            r -= weight.get(c);
            if (r < 0) {
                return c;
            }
        }
        return options.get(options.size() - 1);
    }

    /** A colour faded towards the land's grey: soften 0 = the colour, 1 = the grey. */
    static String fade(String hex, double soften) {
        int c = Integer.parseInt(hex.substring(1), 16);
        int g = Integer.parseInt(LAND.substring(1), 16);
        int r = mix(c >> 16, g >> 16, soften), gr = mix(c >> 8, g >> 8, soften), b = mix(c, g, soften);
        return String.format("#%02x%02x%02x", r, gr, b);
    }

    private static int mix(int a, int b, double t) {
        return (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
    }

    /** Gives each pin one of the six main colours, in a random order. */
    static String pins(String svg, Random random) {
        ArrayList<Integer> six = new ArrayList<>();
        for (int i = 0; i < PlayerColors.MAIN; i++) {
            six.add(i);
        }
        Collections.shuffle(six, random);
        StringBuilder out = new StringBuilder();
        Matcher m = PIN_SLOT.matcher(svg);
        int n = 0;
        while (m.find()) {
            String colour = PlayerColors.hex(six.get(n % six.size()));
            m.appendReplacement(out, Matcher.quoteReplacement(pin(colour, m.group(1), m.group(2), m.group(3), m.group(4))));
            n++;
        }
        m.appendTail(out);
        return out.toString();
    }

    /** One map pin: a round head with a point, a white edge and shadow, and a white dot. */
    private static String pin(String colour, String x, String y, String tilt, String size) {
        return "<g transform=\"translate(" + x + " " + y + ") rotate(" + tilt + ") scale(" + size + ")\" filter=\"url(#shadow)\">"
            + "<path d=\"" + PIN + "\" fill=\"" + colour + "\" stroke=\"#ffffff\" stroke-width=\"7\" stroke-linejoin=\"round\" paint-order=\"stroke\"/>"
            + "<circle cx=\"0\" cy=\"-58\" r=\"11\" fill=\"#ffffff\"/></g>";
    }
}
