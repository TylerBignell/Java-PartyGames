// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

/**
 * A small helper for building the JSON messages sent to phones.
 */
public final class Json {
    private Json() {
        // only static methods
    }

    /**
     * Turns a Java string into a JSON string with quotes and escapes.
     * @param s the text (can be null).
     * @return the JSON version, e.g. "Tyler" becomes "\"Tyler\"" and null becomes null.
     */
    public static String text(String s) {
        if (s == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }

    /**
     * A list of texts as JSON.
     * @param items e.g. ["FR", "DE"].
     * @return e.g. ["FR","DE"]
     */
    public static String list(java.util.List<String> items) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            sb.append(i > 0 ? "," : "").append(text(items.get(i)));
        }
        return sb.append(']').toString();
    }
}
