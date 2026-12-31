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
 * Shuffles a game's logo, so phones get a different look each time the logo loads.
 * A logo marks the shapes to shuffle:
 * <ul>
 *   <li>data-shuffle="card": these get all six theme colours, once each (if there are more
 *       than six, the colours start again)</li>
 *   <li>data-shuffle="screen": these get different colours from each other (any of the six)</li>
 * </ul>
 * Faces can swap places: groups marked data-face="some name" (e.g. "card") swap what's
 * inside them at random, among groups with the same name, while each group keeps its own
 * position and size. (These groups can't have other groups inside them.)
 * <p>
 * Little cards on screens can show part of one imaginary game: groups marked
 * data-cell="some name" (e.g. "phone1"), the same number for each name (e.g. two side by
 * side). The six colours are dealt into one grid that every name shares, with that many
 * columns (two columns: 3 rows of 2, like six players on the guessing screen). Each name is
 * a different player: one cell of the grid is theirs, shown as a "?" (the logo's #hidden),
 * and no two names get the same one. Each name then shows one row of the grid, picked at
 * random, as coloured cards (a #person on a card of that colour) or its own "?". (These
 * groups can't have other groups inside them.) A phone's player icon, marked
 * data-profile="the same name", gets the colour of that name's own card.
 * <p>
 * Phones can have a top bar: a Leave button (data-leave="name"), a Host button
 * (data-host="name", hidden), and a player icon (data-profile="name") with a letter on it
 * (data-initial="name", one of the #ini-A to #ini-F letters). Each icon's letter is different
 * and readable on its colour. A logo is one imaginary game of six players, even if it shows
 * fewer phones, so the host is one of the six: if the host's phone is shown, it has the Host
 * button instead of Leave (with two phones shown, that's a 2 in 6 chance).
 * <p>
 * It can also have alternatives: groups marked data-choose="some name" (e.g. "phone1"),
 * one per version, with display="none" on all but the main design's. One group of each
 * name is kept at random and shown; the others are removed. (These groups can't have
 * other groups inside them.)
 * <p>
 * Anything not marked stays as it is. What's written in the file is the main design.
 */
public final class LogoColors {
    // e.g. data-shuffle="card" fill="#e94b4d"
    private static final Pattern MARKED = Pattern.compile("data-shuffle=\"(card|screen)\" fill=\"#[0-9a-fA-F]{6}\"");

    // e.g. <g data-face="card" transform="scale(1.09)">...</g>
    private static final Pattern FACE = Pattern.compile(
            "(<g data-face=\"([\\w-]+)\"[^>]*>)(.*?)</g>", Pattern.DOTALL);
    // e.g. <g transform="..." data-cell="phone1">...</g>
    private static final Pattern CELL = Pattern.compile(
            "(<g [^>]*data-cell=\"([\\w-]+)\"[^>]*>)(.*?)</g>", Pattern.DOTALL);
    // e.g. <g data-choose="phone1" display="none">...</g>
    private static final Pattern CHOICE = Pattern.compile(
            "<g data-choose=\"([\\w-]+)\"(?: display=\"none\")?>(.*?)</g>", Pattern.DOTALL);

    // e.g. <circle data-profile="phone1" cx="79" cy="26" r="6.5" fill="#e94b4d"
    static final Pattern PROFILE = Pattern.compile("(<circle data-profile=\"([\\w-]+)\"[^>]*?fill=\")(#[0-9a-fA-F]{6})\"");
    // e.g. <use data-initial="phone1" href="#ini-A" fill="#ffffff"
    private static final Pattern INITIAL = Pattern.compile("<use data-initial=\"([\\w-]+)\" href=\"#ini-[A-Z]\" fill=\"#[0-9a-fA-F]{6}\"");
    // e.g. <g data-leave="phone1">
    private static final Pattern LEAVE = Pattern.compile("<g data-leave=\"([\\w-]+)\">");
    private static final String LETTERS = "ABCDEF"; // the letters a logo has (#ini-A to #ini-F)

    private LogoColors() {
        // only static methods
    }

    /**
     * Gives the marked shapes in a logo shuffled theme colours.
     * @param svg the logo.
     * @param random the random generator.
     * @return the logo with new colours.
     */
    public static String shuffle(String svg, Random random) {
        svg = swapFaces(svg, random); // first, so the colours below follow the faces around
        List<String> cards = shuffled(random);
        List<String> screens = shuffled(random);
        int card = 0;
        int screen = 0;
        Matcher m = MARKED.matcher(svg);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            boolean isCard = m.group(1).equals("card");
            String colour = isCard ? cards.get(card++ % cards.size()) : screens.get(screen++ % screens.size());
            m.appendReplacement(sb, "data-shuffle=\"" + m.group(1) + "\" fill=\"" + colour + "\"");
        }
        m.appendTail(sb);
        return topBars(choose(dealCells(sb.toString(), random, Map.of()), random), random);
    }

    /**
     * Deals the six colours into one grid shared by every data-cell name, gives each name its
     * own "?" cell (never the same as another's), and shows one random row for each name. Each
     * name's player icon (data-profile) gets the colour of its own cell.
     * @param svg the logo.
     * @param random the random generator.
     * @param own each name's own colour, if it's already decided (e.g. by its player icon);
     *            names not in it get a random cell.
     * @return the logo with its little cards dealt.
     */
    static String dealCells(String svg, Random random, Map<String, String> own) {
        Map<String, Integer> perName = new java.util.LinkedHashMap<>();
        Matcher m = CELL.matcher(svg);
        while (m.find()) {
            perName.merge(m.group(2), 1, Integer::sum);
        }
        if (perName.isEmpty()) {
            return svg;
        }
        List<String> grid = shuffled(random);                  // the same grid for everyone
        int columns = perName.values().iterator().next();
        int rows = grid.size() / columns;
        List<Integer> mine = new ArrayList<>();                 // each name's own cell: all different
        for (int i = 0; i < grid.size(); i++) {
            mine.add(i);
        }
        Collections.shuffle(mine, random);
        for (String name : perName.keySet()) {
            if (own.containsKey(name)) {
                mine.remove(Integer.valueOf(grid.indexOf(own.get(name)))); // taken
            }
        }
        Map<String, Integer> hidden = new HashMap<>();
        Map<String, Integer> row = new HashMap<>();
        int n = 0;
        for (String name : perName.keySet()) {
            hidden.put(name, own.containsKey(name) ? grid.indexOf(own.get(name)) : mine.get(n++ % mine.size()));
            row.put(name, random.nextInt(rows));
        }
        Map<String, Integer> seen = new HashMap<>();
        m = CELL.matcher(svg);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String name = m.group(2);
            int column = seen.merge(name, 1, Integer::sum) - 1;
            int cell = row.get(name) * columns + column;
            String inside = cell == hidden.get(name) ? "<use href=\"#hidden\"/>"
                    : "<rect x=\"0\" y=\"0\" width=\"120\" height=\"120\" rx=\"12\" fill=\""
                      + grid.get(cell % grid.size()) + "\"/><use href=\"#person\"/>";
            m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + inside + "</g>"));
        }
        m.appendTail(sb);
        svg = sb.toString();
        // each player icon: the colour of its own "?" card
        m = PROFILE.matcher(svg);
        sb = new StringBuilder();
        while (m.find()) {
            Integer mineCell = hidden.get(m.group(2));
            String colour = mineCell == null ? m.group(3) : grid.get(mineCell % grid.size());
            m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + colour + "\""));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * Finishes the phones' top bars: each player icon gets a different letter, readable on its
     * colour. The host is one of six players, so if the host's phone is shown, it gets the
     * Host button instead of Leave.
     * @param svg the logo, with its player icons' colours set.
     * @param random the random generator.
     * @return the logo with its top bars done.
     */
    static String topBars(String svg, Random random) {
        Map<String, String> colours = new HashMap<>();
        Matcher m = PROFILE.matcher(svg);
        while (m.find()) {
            colours.put(m.group(2), m.group(3));
        }
        List<Character> letters = new ArrayList<>();
        for (char c : LETTERS.toCharArray()) {
            letters.add(c);
        }
        Collections.shuffle(letters, random);
        Map<String, Character> letter = new HashMap<>();
        m = INITIAL.matcher(svg);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String name = m.group(1);
            letter.putIfAbsent(name, letters.get(letter.size() % letters.size()));
            String colour = colours.getOrDefault(name, "#8b93a1");
            m.appendReplacement(sb, Matcher.quoteReplacement("<use data-initial=\"" + name + "\" href=\"#ini-"
                    + letter.get(name) + "\" fill=\"" + PlayerColors.inkFor(colour) + "\""));
        }
        m.appendTail(sb);
        svg = sb.toString();

        // the host: one of the six players, who may not be one of the phones shown
        List<String> phones = new ArrayList<>();
        m = LEAVE.matcher(svg);
        while (m.find()) {
            phones.add(m.group(1));
        }
        int player = random.nextInt(Math.max(PlayerColors.MAIN, phones.size()));
        if (player >= phones.size()) {
            return svg; // the host's phone isn't in the logo
        }
        String host = phones.get(player);
        return svg.replace("<g data-leave=\"" + host + "\">", "<g data-leave=\"" + host + "\" display=\"none\">")
                .replace("<g data-host=\"" + host + "\" display=\"none\">", "<g data-host=\"" + host + "\">");
    }

    /**
     * Swaps what's inside the data-face groups at random, among groups with the same name.
     * @param svg the logo.
     * @param random the random generator.
     * @return the logo with its faces in new places.
     */
    static String swapFaces(String svg, Random random) {
        Map<String, List<String>> faces = new HashMap<>();
        Matcher m = FACE.matcher(svg);
        while (m.find()) {
            faces.computeIfAbsent(m.group(2), k -> new ArrayList<>()).add(m.group(3));
        }
        for (List<String> list : faces.values()) {
            Collections.shuffle(list, random);
        }
        Map<String, Integer> used = new HashMap<>();
        m = FACE.matcher(svg);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            int n = used.merge(m.group(2), 1, Integer::sum) - 1;
            m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + faces.get(m.group(2)).get(n) + "</g>"));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * Keeps one random group of each data-choose name, shown, and removes the others.
     * @param svg the logo.
     * @param random the random generator.
     * @return the logo with one version of each choice.
     */
    static String choose(String svg, Random random) {
        Map<String, Integer> count = new HashMap<>();
        Matcher m = CHOICE.matcher(svg);
        while (m.find()) {
            count.merge(m.group(1), 1, Integer::sum);
        }
        Map<String, Integer> keep = new HashMap<>();
        for (Map.Entry<String, Integer> e : count.entrySet()) {
            keep.put(e.getKey(), random.nextInt(e.getValue()));
        }
        Map<String, Integer> seen = new HashMap<>();
        m = CHOICE.matcher(svg);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            int n = seen.merge(m.group(1), 1, Integer::sum) - 1;
            String replacement = n == keep.get(m.group(1))
                    ? "<g data-choose=\"" + m.group(1) + "\">" + m.group(2) + "</g>"
                    : "";
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * The six theme colours in a random order.
     * @param random the random generator.
     * @return e.g. ["#3672e9", "#e94b4d", ...].
     */
    private static List<String> shuffled(Random random) {
        List<String> colours = new ArrayList<>();
        for (int i = 0; i < PlayerColors.MAIN; i++) {
            colours.add(PlayerColors.hex(i)); // the first six player colours are the theme
        }
        Collections.shuffle(colours, random);
        return colours;
    }
}
