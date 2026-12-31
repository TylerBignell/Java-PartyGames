// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

/**
 * Someone who has joined, with what every game needs to know about them.
 * Each game makes its own kind of player with extra fields (see Game.newPlayer),
 * e.g. HeadbandsPlayer adds the theme, target and image.
 */
public class Player {
    /// CLASS ATTRIBUTES ===================================================================
    private final String id;    // secret token the phone sends with every request
    private String name;        // can change (Edit player popup)
    private int totalScore;     // kept across rounds, reset when a game ends
    private long reachedAt;     // when they reached their current score (for ordering ties)
    private long lastSeen;      // last time their phone checked in (for "offline" on the host list)
    private String joinKey;     // one-time code from the phone, so a repeated join isn't a new player
    private int color = -1;     // their icon's colour (see PlayerColors)
    // the session: their points in each game type this session, e.g. {"HEADBANDS": 14, "MAP QUIZ": 22},
    // added to with every round's points, and kept until the session ends (even if they leave)
    private final java.util.LinkedHashMap<String, Integer> session = new java.util.LinkedHashMap<>();
    private String sessionGame;  // the game type their points go to now, e.g. "HEADBANDS" (null: none)

    ///CONSTRUCTORS ===================================================================
    /**
     * @param id their secret id.
     * @param name the name they typed.
     */
    public Player(String id, String name) {
        this.id = id;
        this.name = name;
    }

    /// METHODS ===================================================================
    /**
     * Copies what every game shares (id, name, connection, colour) from someone who was
     * playing another game, when the host switches games. Scores start over.
     * @param from the same person as the previous game's player.
     */
    public void copyFrom(Player from) {
        this.lastSeen = from.lastSeen;
        this.joinKey = from.joinKey;
        this.color = from.color;
        this.session.putAll(from.session);
    }

    /**
     * Says which game type their points go to in the session scores (the room sets it when
     * they join a game).
     * @param game the game's title, e.g. "MAP QUIZ".
     */
    public void setSessionGame(String game) {
        this.sessionGame = game;
    }

    /**
     * Puts them in this game type's session scores with 0 points if they aren't yet, e.g. when
     * a round ends and they scored nothing (they still played, so they rank).
     */
    public void joinSession() {
        if (this.sessionGame != null) {
            this.session.putIfAbsent(this.sessionGame, 0);
        }
    }

    /**
     * @return their session points in each game type they've played, e.g. {"HEADBANDS": 14}.
     */
    public java.util.Map<String, Integer> getSession() {
        return java.util.Collections.unmodifiableMap(this.session);
    }

    /**
     * Adds points to the total.
     * @param points how many.
     * @param order a number that goes up with every score change in the game, so ties can
     *              be ordered by who reached that score first.
     */
    public void addPoints(int points, long order) {
        this.addPoints(points, order, points);
    }

    /**
     * Adds points to the total, and a (possibly different) number to their session score for
     * this game type, e.g. MAP QUIZ with Land scoring: km² for the game, 1 a country for the session.
     * @param points how many for the game.
     * @param order see addPoints(points, order).
     * @param sessionPoints how many for the session.
     */
    public void addPoints(int points, long order, int sessionPoints) {
        this.totalScore += points;
        this.reachedAt = order;
        if (this.sessionGame != null) {
            this.session.merge(this.sessionGame, sessionPoints, Integer::sum);
        }
    }

    /**
     * Back to 0 points (a new game).
     */
    public void resetScore() {
        this.totalScore = 0;
        this.reachedAt = 0;
    }

    /// SETTERS & GETTERS ===================================================================
    public String getId() {return this.id;}
    public String getName() {return this.name;}
    void setName(String name) {this.name = name;} // only the Room renames players (see Room.rename)
    public int getTotalScore() {return this.totalScore;}
    public long getReachedAt() {return this.reachedAt;}
    public long getLastSeen() {return this.lastSeen;}
    public void setLastSeen(long lastSeen) {this.lastSeen = lastSeen;}
    public String getJoinKey() {return this.joinKey;}
    public void setJoinKey(String joinKey) {this.joinKey = joinKey;}
    public int getColor() {return this.color;}
    public void setColor(int color) {this.color = color;}
    public String getInitials() {return Text.initials(this.name);}
}
