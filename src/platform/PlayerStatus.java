// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

/**
 * What a player is doing, for their row in the host page's player list.
 */
public class PlayerStatus {
    public static final String GREEN = "green"; // done their part / got it
    public static final String RED = "red";     // e.g. forfeited
    public static final String GRAY = "gray";   // still going, or nothing to show

    private final String text;
    private final String colour;

    /**
     * @param text e.g. "Finding image - done".
     * @param colour GREEN, RED or GRAY.
     */
    public PlayerStatus(String text, String colour) {
        this.text = text;
        this.colour = colour;
    }

    public String getText() {return this.text;}
    public String getColour() {return this.colour;}
}
