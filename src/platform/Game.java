// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.util.List;

/**
 * What every game has to provide to run on the platform.
 * <p>
 * The platform handles everything games share: the web server, the internet link and
 * QR code, rooms, joining (names, rejoining, the waiting list), kicking and leaving, the host
 * page, and the phone page around the game (Leave button, instructions popup,
 * transition screens, the chime). A game only handles its own rules and screens.
 * <p>
 * A game's files live in its own folder (see getFolder): its Java classes, plus
 * phone.js (the game's screens), phone.css (their styles), and optionally logo.svg
 * (its logo, on phones and the host page).
 * <p>
 * Locking: the Room calls every method below while holding its lock, so a game never
 * has to worry about two phones changing it at the same moment. In return, a game must
 * only be used through its Room (never from another thread directly).
 */
public interface Game {
    /// ABOUT THE GAME ===================================================================
    /** @return the game's name, e.g. "Headbands" (game picker, browser tab). */
    String getName();

    /** @return the big title on the phones and host page, e.g. "HEADBANDS". */
    String getTitle();

    /** @return one line for the game picker, e.g. "Guess the picture everyone else can see." */
    String getDescription();

    /** @return the game's folder inside src, e.g. "games/headbands". */
    String getFolder();

    /** @return true to show logo.svg from the game's folder instead of the title text. */
    boolean hasLogo();

    /// SETTING UP ===================================================================
    /**
     * Makes this game's kind of player (the shared Player plus the game's own fields).
     * @param id their secret id.
     * @param name their name.
     * @return the new player.
     */
    Player newPlayer(String id, String name);

    /**
     * Called once, when the host picks this game. The room holds the players and the
     * clock; the game keeps it to use them.
     * @param room the room.
     */
    void attach(Room room);

    /// PLAYERS ===================================================================
    /** @return true if someone joining now goes straight into the game (false = waiting list). */
    boolean canJoinNow();

    /** @return true while in the game's lobby (the host can switch games then). */
    boolean isInLobby();

    /**
     * Called just before a player is taken out (kicked or left), while they're still in
     * the list, e.g. so someone else can take over their job.
     * @param index their place in room.getPlayers().
     */
    void beforeRemoving(int index);

    /**
     * Called just after a player was taken out, e.g. to fix up anything that pointed to
     * players by their place in the list, or to end the game if too few are left.
     * @param index the place they had in the list.
     */
    void afterRemoving(int index);

    /// PHONES ===================================================================
    /** @return the most bytes a phone may send in one go (e.g. an uploaded photo). */
    int getMaxUploadBytes();

    /**
     * Handles an action from a phone that the platform doesn't handle itself
     * (everything except joining, leaving and the page itself), e.g. "/guess".
     * @param request what the phone sent.
     * @param player who sent it (null if they're not in the game, e.g. on the waiting list).
     * @return what to send back.
     */
    Response handle(Request request, Player player);

    /**
     * Called several times a second, for anything on a timer (like a countdown).
     */
    void tick();

    /**
     * Adds the game's part of what a phone shows to the JSON, starting each with a comma,
     * e.g. ,"state":"GUESS","round":2. Must include "state" (the game's current stage).
     * @param json the JSON being built.
     * @param viewer the player whose phone is asking (null if they haven't joined).
     */
    void writeState(StringBuilder json, Player viewer);

    /**
     * Adds the game's part of one player's entry in the phones' player list, starting
     * each with a comma, e.g. ,"done":true. The platform already wrote name and scores.
     * @param json the JSON being built.
     * @param player the player being described.
     * @param index their place in the list.
     * @param viewer the player whose phone is asking (null if they haven't joined).
     */
    void writePlayer(StringBuilder json, Player player, int index, Player viewer);

    /// HOST PAGE ===================================================================
    // (a game can also call room.chime() to chime on every phone, e.g. when a timer runs out)
    /**
     * @return the line under the QR code on the host page, e.g. "Game in progress - Round 2 of 5"
     *         ("" for none, e.g. in the lobby, where the player list already says it).
     */
    String getHostStatus();

    /**
     * What a player is doing, for the host page's player list.
     * @param player the player.
     * @return the status text and row colour.
     */
    PlayerStatus getStatus(Player player);

    /**
     * The game's own buttons on the host page, e.g. "End round". (End game, Pick
     * different game and the timer chime switch are always there and come from the platform.)
     * @return the buttons, left to right.
     */
    List<HostButton> getHostButtons();

    /** @return the question the host confirms before End game, e.g. "End the game?". */
    String getEndGameQuestion();

    /**
     * @return the End game button's words for what it does now: "End game" (to the final
     *         scores), "Back to lobby" (from the final scores) or "Reset lobby" (in the lobby).
     */
    String getEndGameLabel();

    /**
     * The host's End game button. Must always work, from any point in the game.
     */
    void hostEndGame();

    /**
     * Draws the game's logo for one showing. Most logos just shuffle their colours (see
     * LogoColors); a game can draw its own instead.
     * @param svg the logo file (logo.svg in the game's folder).
     * @param random for shuffling.
     * @return the logo to send.
     */
    default String drawLogo(String svg, java.util.Random random) {
        return LogoColors.shuffle(svg, random);
    }
}
