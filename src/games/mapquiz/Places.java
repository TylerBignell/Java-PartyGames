// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package games.mapquiz;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import platform.Resources;

/**
 * MAP QUIZ's places: the 198 countries and the 50 US states, their clues, and how typed
 * names are matched to them. Loaded once from the game's folder (countries.txt, states.txt,
 * clues.txt, not-counted.txt and not-states.txt), and shared by every game.
 * <p>
 * Typed names are forgiving: capitals, accents, spaces and punctuation don't matter, nor do
 * "the", "of" and "and" anywhere, and small typos are accepted for longer names (one for 6
 * letters or more, two for 11 or more), as long as only one place is that close. Shorter
 * names (4 or 5 letters) only forgive two letters next to each other swapped (e.g. "Japna"):
 * a letter missing or changed there too often makes a different place's name.
 * Accepted names: the usual name, official full names, common short forms and spellings,
 * recent former names (e.g. Burma), and names commonly used in English (e.g. Côte d'Ivoire).
 * Historic names (e.g. Persia) aren't accepted.
 */
final class Places {
    /** One country or state. */
    static final class Place {
        final String code;        // e.g. "FR", or "us-06" for California
        final String name;        // e.g. "France"
        final List<String> maps;  // the maps it's on, e.g. [world, europe]
        final double area;        // its land in km² (not counting territories)
        final List<String> neighbours;
        final List<String> clues = new ArrayList<>(); // "FLAG" = its flag
        final String flag;        // its flag's file, e.g. "flags/fr.svg"

        Place(String code, String name, List<String> maps, double area, List<String> neighbours, String flag) {
            this.code = code;
            this.name = name;
            this.maps = maps;
            this.area = area;
            this.neighbours = neighbours;
            this.flag = flag;
        }
    }

    /** What a typed name turned out to be. */
    static final class Match {
        final Place place;   // the country or state typed (null if none)
        final String reply;  // otherwise, an orange reply like "England is part of the United Kingdom"

        Match(Place place, String reply) {
            this.place = place;
            this.reply = reply;
        }
    }

    private static final String FOLDER = "games/mapquiz/";
    private static final int SHORT_TYPOS = 4; // names this long or longer forgive two swapped letters
    private static Places world;  // the countries
    private static Places states; // the US states

    final Map<String, Place> byCode = new LinkedHashMap<>();
    private final Map<String, Place> names = new HashMap<>();     // tidied name -> place
    private final Map<String, String> replies = new HashMap<>();  // tidied name -> orange reply

    private Places() {
    }

    /** @return the 198 countries. */
    static synchronized Places world() {
        if (world == null) {
            world = new Places();
            world.loadCountries();
        }
        return world;
    }

    /** @return the 50 states. */
    static synchronized Places states() {
        if (states == null) {
            states = new Places();
            states.loadStates();
        }
        return states;
    }

    /// LOADING ===================================================================
    private static List<String[]> rows(String file) {
        ArrayList<String[]> rows = new ArrayList<>();
        try {
            String text = new String(Resources.read(FOLDER + file), StandardCharsets.UTF_8);
            for (String line : text.split("\n")) {
                if (!line.isBlank() && !line.startsWith("#")) {
                    rows.add(line.split("\t", -1));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("MAP QUIZ can't find " + file, e);
        }
        return rows;
    }

    private static List<String> list(String cell) {
        if (cell.isBlank()) {
            return Collections.emptyList();
        }
        return List.of(cell.split(";"));
    }

    private void loadCountries() {
        for (String[] r : rows("countries.txt")) {
            Place p = new Place(r[0], r[1], list(r[3]), Double.parseDouble(r[4]), list(r[5]),
                    "flags/" + r[0].toLowerCase(Locale.ROOT) + ".svg");
            this.byCode.put(p.code, p);
            this.addName(r[1], p);
            for (String other : list(r[2])) {
                this.addName(other, p);
            }
        }
        this.loadClues("");
        for (String[] r : rows("not-counted.txt")) {
            this.replies.put(tidy(r[0]), r[1]);
        }
    }

    private void loadStates() {
        for (String[] r : rows("states.txt")) {
            Place p = new Place("us-" + r[0], r[1], List.of("us"), Double.parseDouble(r[3]),
                    list(r[4]).stream().map(n -> "us-" + n).toList(),
                    "flags/us-" + r[2].toLowerCase(Locale.ROOT) + ".svg");
            this.byCode.put(p.code, p);
            this.addName(r[1], p);
            for (String other : list(r.length > 5 ? r[5] : "")) {
                this.addName(other, p);
            }
        }
        this.loadClues("us-");
        for (String[] r : rows("not-states.txt")) {
            this.replies.put(tidy(r[0]), r[1]);
        }
    }

    private void loadClues(String prefix) {
        for (String[] r : rows("clues.txt")) {
            boolean isState = r[0].startsWith("us-");
            if (isState == prefix.equals("us-")) {
                Place p = this.byCode.get(r[0]);
                if (p != null) {
                    p.clues.add(r[1]);
                }
            }
        }
    }

    private void addName(String name, Place p) {
        String t = tidy(name);
        if (!t.isEmpty()) {
            this.names.put(t, p);
        }
    }

    /// LOOKING UP ===================================================================
    /** @return the places on a map (e.g. "europe"), in the order of the list. */
    List<Place> on(String map) {
        ArrayList<Place> out = new ArrayList<>();
        for (Place p : this.byCode.values()) {
            if (p.maps.contains(map)) {
                out.add(p);
            }
        }
        return out;
    }

    Place get(String code) {
        return this.byCode.get(code);
    }

    /**
     * Works out what someone typed.
     * @param typed e.g. "cote d'ivoire".
     * @return the place, an orange reply (e.g. for England), or neither (not a place).
     */
    Match match(String typed) {
        String t = tidy(typed);
        if (t.isEmpty()) {
            return new Match(null, null);
        }
        Place exact = this.names.get(t);
        if (exact != null) {
            return new Match(exact, null);
        }
        String reply = this.replies.get(t);
        if (reply != null) {
            return new Match(null, reply);
        }
        // small typos: only when exactly one place is that close
        Place best = null;
        int bestDistance = Integer.MAX_VALUE;
        boolean tie = false;
        for (Map.Entry<String, Place> e : this.names.entrySet()) {
            String name = e.getKey();
            int allowed = name.length() >= 11 ? 2 : name.length() >= 6 ? 1 : 0;
            int d;
            if (allowed > 0 && Math.abs(name.length() - t.length()) <= allowed) {
                d = distance(t, name, allowed);
            } else if (name.length() >= SHORT_TYPOS && swapped(t, name)) {
                d = 1;
                allowed = 1;
            } else {
                continue;
            }
            if (d > allowed) {
                continue;
            }
            if (d < bestDistance) {
                bestDistance = d;
                best = e.getValue();
                tie = false;
            } else if (d == bestDistance && best != e.getValue()) {
                tie = true;
            }
        }
        return new Match(tie ? null : best, null);
    }

    /**
     * Tidies a name for comparing: lower case, no accents, no spaces or punctuation,
     * "st" as "saint", and no "the", "of", "and" or "&".
     * @param name e.g. "St. Kitts & Nevis".
     * @return e.g. "saintkittsnevis".
     */
    static String tidy(String name) {
        String t = Normalizer.normalize(name.toLowerCase(Locale.ROOT).trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace("&", " and ")
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        StringBuilder out = new StringBuilder();
        for (String word : t.split(" ")) {
            if (word.equals("the") || word.equals("of") || word.equals("and")) {
                continue; // "the", "of" and "and" don't matter, wherever they are
            }
            out.append(word.equals("st") ? "saint" : word);
        }
        return out.toString();
    }

    /**
     * Whether two words are the same except for two letters next to each other swapped.
     * @param a a word, e.g. "japna".
     * @param b another word, e.g. "japan".
     * @return true if one swap turns one into the other.
     */
    static boolean swapped(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        int i = 0;
        while (i < a.length() && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        return i + 1 < a.length() && a.charAt(i) == b.charAt(i + 1) && a.charAt(i + 1) == b.charAt(i)
                && a.substring(i + 2).equals(b.substring(i + 2));
    }

    /**
     * How many single-letter changes turn one word into another (adding, removing,
     * changing, or swapping two letters next to each other).
     * @param a a word.
     * @param b another word.
     * @param limit stop early once it's clearly more than this.
     * @return the number of changes (or limit + 1 if more).
     */
    static int distance(String a, String b, int limit) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            d[i][0] = i;
        }
        for (int j = 0; j <= b.length(); j++) {
            d[0][j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int rowBest = Integer.MAX_VALUE;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1); // two letters swapped
                }
                rowBest = Math.min(rowBest, d[i][j]);
            }
            if (rowBest > limit) {
                return limit + 1;
            }
        }
        return d[a.length()][b.length()];
    }
}
