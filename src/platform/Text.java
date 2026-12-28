// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

/**
 * Tidies text that players type (names, themes, answers...).
 */
public final class Text {
    private Text() {
        // only static methods
    }

    /**
     * Tidies typed text: hidden characters like line breaks become spaces, runs of spaces
     * become one, and it's cut to the max length, so a name always fits on one line.
     * @param text the typed text (can be null).
     * @param max the longest it can be.
     * @return the tidied text ("" if nothing was typed).
     */
    public static String clean(String text, int max) {
        if (text == null) {
            return "";
        }
        text = text.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
        if (text.length() > max) {
            text = text.substring(0, max).trim();
        }
        return text;
    }

    /**
     * Up to two initials for a player's icon: the first letter of their first word, plus
     * the first letter of their last word if there's more than one word.
     * "John" is J, "John Smith" is JS, "John Smith Clark" is JC.
     * Symbols at the start of a word are skipped ("@sam" is S), numbers count
     * ("Player 2" is P2), and a name with no letters or numbers shows its first character.
     * Hyphenated names count as one word ("Mary-Jane" is M).
     * @param name the player's name.
     * @return the initials, in capitals (never empty for a real name).
     */
    public static String initials(String name) {
        String[] words = name == null ? new String[0] : name.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        String first = words.length > 0 ? firstLetter(words[0]) : "";
        String last = words.length > 1 ? firstLetter(words[words.length - 1]) : "";
        sb.append(first).append(last);
        if (sb.length() == 0 && name != null && !name.isBlank()) {
            String trimmed = name.trim();
            sb.appendCodePoint(trimmed.codePointAt(0)); // e.g. an emoji
        }
        return sb.toString();
    }

    /**
     * The first letter or number in a word, in capitals.
     * @param word the word.
     * @return e.g. "S" for "@sam", or "" if the word has none.
     */
    private static String firstLetter(String word) {
        for (int i = 0; i < word.length(); ) {
            int cp = word.codePointAt(i);
            if (Character.isLetterOrDigit(cp)) {
                return new String(Character.toChars(Character.toUpperCase(cp)));
            }
            i += Character.charCount(cp);
        }
        return "";
    }
}
