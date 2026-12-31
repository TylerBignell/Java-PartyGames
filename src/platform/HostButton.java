// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * One of a game's own buttons on the host page, e.g. Headbands' "End round".
 * The game says what it's called, its colour, when it shows, and what it does.
 * (End game, Pick different game and the timer chime switch come from the platform.)
 */
public class HostButton {
    /// CLASS ATTRIBUTES ===================================================================
    // the colours a button can be (see the colour meanings in the README)
    public static final String BLUE = "blue";     // go / main action
    public static final String GREEN = "green";   // done / on
    public static final String RED = "red";       // stop / end
    public static final String ORANGE = "orange"; // heads-up / the host stepping in
    public static final String PURPLE = "purple"; // the game's content, e.g. its theme
    public static final String GREY = "grey";     // quiet / off

    private final Supplier<String> label;    // asked every time the host page checks, so it can change
    private final Supplier<String> colour;
    private final BooleanSupplier visible;   // should it show right now?
    private final Supplier<String> question; // "are you sure?" text (null = no question)
    private final Runnable action;           // what it does once confirmed

    ///CONSTRUCTORS ===================================================================
    /**
     * @param label the button text, e.g. "End round".
     * @param colour one of the colours above, e.g. HostButton.ORANGE.
     * @param visible whether it should show right now.
     * @param question the "are you sure?" text shown first (or null to skip it).
     * @param action what it does.
     */
    public HostButton(String label, String colour, BooleanSupplier visible, Supplier<String> question, Runnable action) {
        this(() -> label, () -> colour, visible, question, action);
    }

    /**
     * A button whose text and colour can change.
     * @param label the button text right now.
     * @param colour the button colour right now.
     * @param visible whether it should show right now.
     * @param question the "are you sure?" text shown first (or null to skip it).
     * @param action what it does.
     */
    public HostButton(Supplier<String> label, Supplier<String> colour, BooleanSupplier visible, Supplier<String> question, Runnable action) {
        this.label = label;
        this.colour = colour;
        this.visible = visible;
        this.question = question;
        this.action = action;
    }

    /// SETTERS & GETTERS ===================================================================
    public String getLabel() {return this.label.get();}
    public String getColour() {return this.colour.get();}
    public boolean isVisible() {return this.visible.getAsBoolean();}
    public String getQuestion() {return this.question == null ? null : this.question.get();}
    public void run() {this.action.run();}
}
