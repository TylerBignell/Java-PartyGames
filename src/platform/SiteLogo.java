// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills in the PARTY GAMES logo (platform/web/logo.svg) each time it loads: six phones, like six
 * people playing.
 * <ul>
 *   <li>Each player icon gets one of the six main colours (once each) and a letter, and one
 *       random phone has the blue Host button instead of Leave.</li>
 *   <li>Each phone shows a game picked at random (its folder's screen.svg), so every game
 *       turns up, and new games join in by themselves.</li>
 *   <li>What's on each screen is shuffled too. A screen's parts marked "phone" (data-cell and
 *       data-choose, see LogoColors) are dealt and chosen for that phone, with its own "?" card
 *       in its player's colour. Shapes marked data-piece get the main colours: 3 to 6 of them
 *       at random, each a different colour (e.g. countries on a map).</li>
 * </ul>
 */
final class SiteLogo {
    /// CLASS ATTRIBUTES ===================================================================
    private static final Pattern SCREEN = Pattern.compile("<g data-screen=\"(p\\d+)\"/>");
    // a screen.svg's drawing: everything inside its <svg> (its comments and wrapper are dropped)
    private static final Pattern INSIDE = Pattern.compile("<svg[^>]*>(.*)</svg>", Pattern.DOTALL);
    // e.g. <path ... fill="#3a4150" data-piece=""/>
    private static final Pattern PIECE = Pattern.compile("fill=\"#[0-9a-fA-F]{6}\" data-piece=\"\"");
    private static final int FEWEST_PIECES = 3; // the fewest shapes coloured on a screen (most: 6)

    private SiteLogo() {
        // only static methods
    }

    /// METHODS ===================================================================
    /**
     * @param svg the logo template.
     * @param screens each game's screen.svg (games without one are left out).
     * @param random for the choices.
     * @return the logo, filled in.
     */
    static String draw(String svg, List<String> screens, Random random) {
        ArrayList<String> drawings = new ArrayList<>();
        for (String s : screens) {
            Matcher m = INSIDE.matcher(s);
            if (m.find()) {
                drawings.add("<g>" + m.group(1).replaceAll("(?s)<!--.*?-->", "").trim() + "</g>");
            }
        }
        // each phone: a game at random, with its parts named after the phone
        StringBuilder out = new StringBuilder();
        Matcher m = SCREEN.matcher(svg);
        while (m.find()) {
            String drawing = drawings.isEmpty() ? "" : drawings.get(random.nextInt(drawings.size()));
            drawing = drawing.replace("data-cell=\"phone\"", "data-cell=\"" + m.group(1) + "\"")
                    .replace("data-choose=\"phone\"", "data-choose=\"" + m.group(1) + "\"");
            m.appendReplacement(out, Matcher.quoteReplacement(pieces(drawing, random)));
        }
        m.appendTail(out);
        svg = out.toString();

        // each player icon: a main colour (once each)
        List<String> colours = mainColours(random);
        Map<String, String> own = new HashMap<>();
        out = new StringBuilder();
        m = LogoColors.PROFILE.matcher(svg);
        while (m.find()) {
            String colour = colours.get(own.size() % colours.size());
            own.put(m.group(2), colour);
            m.appendReplacement(out, Matcher.quoteReplacement(m.group(1) + colour + "\""));
        }
        m.appendTail(out);
        svg = out.toString();

        // the screens' cards (each phone's "?" is its own colour), buttons, and top bars
        svg = LogoColors.dealCells(svg, random, own);
        svg = LogoColors.choose(svg, random);
        return LogoColors.topBars(svg, random);
    }

    /**
     * Colours 3 to 6 of a screen's data-piece shapes, each a different main colour.
     * @param drawing one phone's screen.
     * @param random for the choices.
     * @return the screen, coloured.
     */
    private static String pieces(String drawing, Random random) {
        int count = 0;
        Matcher m = PIECE.matcher(drawing);
        while (m.find()) {
            count++;
        }
        if (count == 0) {
            return drawing;
        }
        int coloured = Math.min(count, FEWEST_PIECES + random.nextInt(PlayerColors.MAIN - FEWEST_PIECES + 1));
        List<Integer> which = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            which.add(i);
        }
        Collections.shuffle(which, random);
        List<String> colours = mainColours(random);
        StringBuilder out = new StringBuilder();
        m = PIECE.matcher(drawing);
        int n = 0;
        while (m.find()) {
            int place = which.indexOf(n++);
            if (place < coloured) {
                m.appendReplacement(out, Matcher.quoteReplacement("fill=\"" + colours.get(place) + "\" data-piece=\"\""));
            }
        }
        m.appendTail(out);
        return out.toString();
    }

    /**
     * @param random for the order.
     * @return the six main colours in a random order.
     */
    private static List<String> mainColours(Random random) {
        List<String> colours = new ArrayList<>();
        for (int i = 0; i < PlayerColors.MAIN; i++) {
            colours.add(PlayerColors.hex(i));
        }
        Collections.shuffle(colours, random);
        return colours;
    }
}
