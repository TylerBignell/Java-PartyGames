// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package games.mapquiz;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

import platform.Game;
import platform.HostButton;
import platform.Json;
import platform.Player;
import platform.PlayerColors;
import platform.PlayerStatus;
import platform.Request;
import platform.Resources;
import platform.Response;
import platform.Room;

/**
 * MAP QUIZ: name places on a map. Each one you name fills in with your colour (or your
 * team's).
 * <p>
 * Two modes, picked in the lobby:
 * <ul>
 *   <li>Classic Game: type any country (or state) on the map. First to name it gets it.</li>
 *   <li>Clue Game: one place at a time, with up to three clues 10 seconds apart (two
 *       random clues, then its flag). First to name it gets it; if nobody does within 10
 *       seconds of the last clue, it's out of the game (black on the map).</li>
 * </ul>
 * The lobby also picks the map (a region of the world, the whole world, the US states, or
 * Random), the time (1-15 minutes), solo or teams, and the scoring: 1 point a place, or by
 * land area. The game ends when time runs out, every place has been found (or asked), or
 * every team presses Ready to end.
 */
public class MapQuizGame implements Game {
    /// CLASS ATTRIBUTES ===================================================================
    static final String TITLE = "MAP QUIZ";

    static final int stateLobby = 0; // players joining, pick the settings
    static final int stateTeams = 1; // team game: everyone picks a team
    static final int statePlay = 2;  // naming places
    static final int stateFinal = 3; // the final map and scores

    static final int MIN_MINUTES = 1;
    static final int MAX_MINUTES = 15;
    static final int DEFAULT_MINUTES = 5;
    static final int MAX_TEAMS = 6;
    static final int CLUES = 3;            // clues per place: two random ones, then the flag
    static final long CLUE_MS = 10_000;    // how long each clue shows before the next one
    static final long REVEAL_MS = 2_500;   // the answer shows this long before the next clue
    static final long COUNTDOWN_MS = 3_000; // "Game ends in 3..." once every team is ready
    static final long START_MS = 2_400;     // the "Get ready" screen before the first place
    static final long WHEEL_MS = 4_200;     // ...or the wheel, for a Random map
    static final int MAX_GUESS = 60;

    // the maps, in the order shown in the lobby
    static final String[] MAPS = {"world", "americas", "europe", "asia", "africa", "us"};
    static final Map<String, String> MAP_NAMES = Map.of(
        "world", "Whole world", "americas", "The Americas", "europe", "Europe",
        "asia", "Asia & Oceania", "africa", "Africa", "us", "United States");

    /** One player (solo) or team (team game): owns the places it finds. */
    static final class Side {
        final String key;     // "p:<player id>" or "t:<team number>"
        String name;          // e.g. "Ann" or "Team Blue"
        String color;         // kept for the map if the player leaves
        double spread;        // how far its shades go (see Shades)
        boolean ready;        // Ready to end
        boolean skip;         // Skip (Clue Game): skip this place

        Side(String key) {
            this.key = key;
        }
    }

    /** A place someone found. */
    static final class Claim {
        final String side;
        final String playerId;
        final String playerName;
        final int shade;
        final long order;

        Claim(String side, String playerId, String playerName, int shade, long order) {
            this.side = side;
            this.playerId = playerId;
            this.playerName = playerName;
            this.shade = shade;
            this.order = order;
        }
    }

    private final Random random;
    private Room room;

    private int state = stateLobby;
    // the settings (from the lobby)
    private boolean clueMode;
    private String mapKey = "world";
    private boolean randomMap;
    private int minutes = DEFAULT_MINUTES;
    private int teamCount = 0;            // 0 = solo
    private boolean byArea;               // score by land area instead of 1 point a place
    // teams: who's on each, in the order they joined it (the first is the leader)
    private final List<List<String>> teams = new ArrayList<>();
    private final List<List<String>> lastTeams = new ArrayList<>(); // the last team game's teams (player ids), for "Same teams"
    // the game
    private final Map<String, Side> sides = new LinkedHashMap<>();
    private final Map<String, Claim> claims = new LinkedHashMap<>();
    private final LinkedHashSet<String> missed = new LinkedHashSet<>(); // Clue Game: nobody got these
    private long order = 0;
    private long playStartsAt = -1;  // after the "Get ready" screen
    private boolean started;         // phones have been told the "Get ready" screen is over
    private long gameEndsAt = -1;
    private long allReadyAt = -1;
    private String endReason = "";   // "time", "complete" or "ended"
    private int games = 0;           // games started, so phones know a new game began
    // Clue Game
    private final List<String> pool = new ArrayList<>(); // places still to ask, in order
    private String clueCode;          // the answer to the clue showing (null between clues)
    private final List<String> clueTexts = new ArrayList<>(); // this place's clues ("FLAG" = its flag), in order
    private int clueShown = 0;        // how many of them are showing
    private int clueNumber = 0;
    private long clueEndsAt = -1;
    private String revealCode;        // the answer just revealed
    private String revealSide;        // who got it (null = nobody)
    private String revealBy;          // the player's name
    private long revealUntil = -1;

    ///CONSTRUCTORS ===================================================================
    public MapQuizGame() {
        this(new Random());
    }

    public MapQuizGame(Random random) {
        this.random = random;
        Places.world(); // load the places now, rather than during someone's first game
        Places.states();
    }

    @Override public String getName() {return "Map Quiz";}
    @Override public String getTitle() {return TITLE;}
    @Override public String getDescription() {return "Name the countries on the map. Each one you get fills in with your colour.";}
    @Override public String getFolder() {return "games/mapquiz";}
    @Override public boolean hasLogo() {return true;}
    @Override public Player newPlayer(String id, String name) {return new MapQuizPlayer(id, name);}
    @Override public void attach(Room room) {this.room = room;}
    @Override public int getMaxUploadBytes() {return 0;}
    @Override public boolean canJoinNow() {return true;} // no waiting list: latecomers join straight in
    @Override public boolean isInLobby() {return this.state == stateLobby;}
    @Override public String drawLogo(String svg, Random random) {return MapQuizLogo.draw(svg, random);}

    /// PHONES ===================================================================
    @Override
    public Response handle(Request r, Player player) {
        String id = player == null ? null : player.getId();
        this.placeLatecomers();
        switch (r.getPath()) {
            case "/start":
                return Response.result(this.start(id, "clue".equals(r.param("mode")), r.param("map"),
                        r.number("minutes"), r.number("teams"), "area".equals(r.param("score")), !"shuffle".equals(r.param("teamsBy"))));
            case "/team":
                return Response.result(this.pickTeam(id, r.number("t")));
            case "/shuffle":
                return Response.result(this.shuffle(id));
            case "/same":
                return Response.result(this.sameTeams(id));
            case "/go":
                return Response.result(this.go(id));
            case "/back":
                return Response.result(this.backToLobby(id));
            case "/guess":
                return Response.json(this.guess(id, r.text(MAX_GUESS * 4)));
            case "/ready":
                return Response.result(this.setReady(id, "true".equals(r.param("on"))));
            case "/skip":
                return Response.result(this.setSkip(id, "true".equals(r.param("on"))));
            case "/flag":
                return this.flag();
            case "/lobby":
                return Response.result(this.finalToLobby(id));
            default:
                return Response.notFound();
        }
    }

    /// STARTING ===================================================================
    /**
     * Starts a game (solo), or goes to the team screen (team game).
     * @param id the player pressing it.
     * @param clue true for a Clue Game.
     * @param map a map key, or "random".
     * @param minutes 1-15 (-1 = the default, 5).
     * @param teams 0 for solo, or 2-6 teams.
     * @param area score by land area.
     * @param choose team game: everyone starts with no team (the default), or false to shuffle them.
     * @return true if it worked.
     */
    boolean start(String id, boolean clue, String map, int minutes, int teams, boolean area, boolean choose) {
        if (this.find(id) == null || this.state != stateLobby) {
            return false;
        }
        int players = this.players().size();
        if (teams < 0) {
            teams = 0;
        }
        if (teams > 0 && (teams < 2 || teams > MAX_TEAMS || teams * 2 > players)) {
            return false; // every team needs at least 2 players
        }
        this.clueMode = clue;
        this.randomMap = map == null || map.equals("random");
        this.mapKey = this.randomMap ? MAPS[this.random.nextInt(MAPS.length)]
                : MAP_NAMES.containsKey(map) ? map : "world";
        this.minutes = minutes < 0 ? DEFAULT_MINUTES : Math.max(MIN_MINUTES, Math.min(MAX_MINUTES, minutes));
        this.teamCount = teams;
        this.byArea = area;
        this.teams.clear();
        for (MapQuizPlayer p : this.players()) {
            p.setTeam(-1);
        }
        if (teams == 0) {
            this.begin();
            return true;
        }
        for (int t = 0; t < teams; t++) {
            this.teams.add(new ArrayList<>());
        }
        if (!choose) {
            this.shuffleTeams();
        }
        this.state = stateTeams;
        this.room.changed();
        return true;
    }

    /** Puts everyone into even teams at random. */
    private void shuffleTeams() {
        for (List<String> t : this.teams) {
            t.clear();
        }
        ArrayList<MapQuizPlayer> all = new ArrayList<>(this.players());
        Collections.shuffle(all, this.random);
        for (int i = 0; i < all.size(); i++) {
            all.get(i).setTeam(i % this.teamCount);
            this.teams.get(i % this.teamCount).add(all.get(i).getId());
        }
    }

    boolean shuffle(String id) {
        if (this.find(id) == null || this.state != stateTeams) {
            return false;
        }
        this.shuffleTeams();
        this.room.changed();
        return true;
    }

    /**
     * "Same teams as last game" (the final scores of a team game): straight to the team screen
     * with the same settings and everyone back in their team. Anyone who wasn't in it (or joined
     * since) starts with no team, and if the teams are now more than 1 apart (or over the limit),
     * the last players of the biggest team move to no team until they're even.
     * @param id the player pressing it.
     * @return true if it worked.
     */
    boolean sameTeams(String id) {
        if (this.find(id) == null || !this.canUseSameTeams()) {
            return false;
        }
        int count = this.teamCount;
        String map = this.randomMap ? "random" : this.mapKey;
        this.resetToLobby(); // (remembers the teams)
        if (!this.start(id, this.clueMode, map, this.minutes, count, this.byArea, true)) {
            return false;
        }
        for (int t = 0; t < count; t++) {
            for (String member : this.lastTeams.get(t)) {
                MapQuizPlayer p = this.find(member);
                if (p != null) {
                    this.teams.get(t).add(member);
                    p.setTeam(t);
                }
            }
        }
        while (true) {
            int big = 0;
            int small = 0;
            for (int t = 1; t < count; t++) {
                big = this.teams.get(t).size() > this.teams.get(big).size() ? t : big;
                small = this.teams.get(t).size() < this.teams.get(small).size() ? t : small;
            }
            List<String> biggest = this.teams.get(big);
            if (biggest.size() - this.teams.get(small).size() <= 1 && biggest.size() <= this.teamLimit()) {
                break;
            }
            this.find(biggest.remove(biggest.size() - 1)).setTeam(-1); // the last one in the list
        }
        this.room.changed();
        return true;
    }

    /**
     * @return true if "Same teams as last game" can be used: the final scores of a team game,
     *         with enough players for that many teams (2 each).
     */
    private boolean canUseSameTeams() {
        return this.state == stateFinal && this.teamCount > 0 && this.players().size() >= this.teamCount * 2;
    }

    /**
     * Moves a player to a team (if it isn't full), or to the teamless list (-1).
     * A team is full when it has as many players as the biggest even split allows.
     */
    boolean pickTeam(String id, int team) {
        MapQuizPlayer p = this.find(id);
        if (p == null || this.state != stateTeams || team < -1 || team >= this.teamCount) {
            return false;
        }
        if (team == p.getTeam()) {
            return true;
        }
        if (team >= 0 && this.teams.get(team).size() >= this.teamLimit()) {
            return false;
        }
        this.leaveTeam(p);
        if (team >= 0) {
            this.teams.get(team).add(p.getId());
        }
        p.setTeam(team);
        this.room.changed();
        return true;
    }

    /** @return the most players a team can have: everyone split as evenly as possible. */
    int teamLimit() {
        int n = this.players().size();
        return (n + this.teamCount - 1) / this.teamCount;
    }

    private void leaveTeam(MapQuizPlayer p) {
        if (p.getTeam() >= 0 && p.getTeam() < this.teams.size()) {
            this.teams.get(p.getTeam()).remove(p.getId());
        }
    }

    /** @return why the team game can't start yet, or null if it can. */
    String teamProblem() {
        for (MapQuizPlayer p : this.players()) {
            if (p.getTeam() < 0) {
                return "Everyone needs a team.";
            }
        }
        int min = Integer.MAX_VALUE, max = 0;
        for (List<String> t : this.teams) {
            min = Math.min(min, t.size());
            max = Math.max(max, t.size());
        }
        if (min == 0) {
            return "Every team needs a player.";
        }
        if (max - min > 1) {
            return "Teams must be within one player of each other.";
        }
        return null;
    }

    boolean go(String id) {
        if (this.find(id) == null || this.state != stateTeams || this.teamProblem() != null) {
            return false;
        }
        this.begin();
        return true;
    }

    boolean backToLobby(String id) {
        if (this.find(id) == null || this.state != stateTeams) {
            return false;
        }
        this.resetToLobby();
        return true;
    }

    /** Starts naming places: clears the last game, then the "Get ready" screen and the timer. */
    private void begin() {
        this.claims.clear();
        this.missed.clear();
        this.sides.clear();
        this.order = 0;
        this.allReadyAt = -1;
        this.endReason = "";
        this.games++;
        for (MapQuizPlayer p : this.players()) {
            p.resetScore();
            p.resetFound();
        }
        this.placeLatecomers();
        this.lockShades();
        long now = this.room.now();
        this.playStartsAt = now + (this.randomMap ? WHEEL_MS : START_MS);
        this.started = false;
        this.gameEndsAt = this.playStartsAt + this.minutes * 60_000L;
        this.pool.clear();
        this.clueCode = null;
        this.clueTexts.clear();
        this.clueShown = 0;
        this.clueNumber = 0;
        this.clueEndsAt = -1;
        this.revealCode = null;
        this.revealUntil = -1;
        if (this.clueMode) {
            for (Places.Place p : this.places()) {
                this.pool.add(p.code);
            }
            Collections.shuffle(this.pool, this.random);
        }
        this.state = statePlay;
        for (MapQuizPlayer p : this.players()) {
            p.joinSession(); // everyone playing is in the session scores, even with nothing found
        }
        this.room.changed();
    }

    /// SIDES (who owns places) ===================================================================
    /** @return the side a player plays for: themselves (solo) or their team (null: no team yet). */
    private Side sideOf(MapQuizPlayer p) {
        if (this.teamCount > 0 && p.getTeam() < 0) {
            return null; // joined a moment ago: placed in a team on the next tick
        }
        String key = this.teamCount == 0 ? "p:" + p.getId() : "t:" + p.getTeam();
        Side s = this.sides.get(key);
        if (s == null) {
            s = new Side(key);
            this.sides.put(key, s);
            this.refreshSide(s);
            s.spread = Shades.spread(s.color, this.colours(s));
        }
        return s;
    }

    /** The other sides' colours (for working out how far a side's shades can spread). */
    private List<String> colours(Side except) {
        ArrayList<String> out = new ArrayList<>();
        for (Side s : this.sides.values()) {
            if (s != except) {
                out.add(s.color);
            }
        }
        if (this.teamCount == 0) {
            for (MapQuizPlayer p : this.players()) {
                if (!("p:" + p.getId()).equals(except.key)) {
                    out.add(Room.colorOf(p));
                }
            }
        }
        return out;
    }

    /** Works out every side's shades from the colours in play when the game starts. */
    private void lockShades() {
        for (MapQuizPlayer p : this.players()) {
            this.sideOf(p);
        }
        for (Side s : this.sides.values()) {
            s.spread = Shades.spread(s.color, this.colours(s));
        }
    }

    /** Updates a side's name and colour from its player (or team leader), if still here. */
    private void refreshSide(Side s) {
        if (s.key.startsWith("p:")) {
            MapQuizPlayer p = this.find(s.key.substring(2));
            if (p != null) {
                s.name = p.getName();
                s.color = Room.colorOf(p);
            }
        } else {
            int t = Integer.parseInt(s.key.substring(2));
            MapQuizPlayer leader = this.leader(t);
            if (leader != null) {
                s.color = Room.colorOf(leader);
                s.name = "Team " + PlayerColors.name(leader.getColor());
            } else if (s.name == null) {
                s.name = "Team " + (t + 1);
                s.color = "#8b93a1";
            }
        }
    }

    /** @return a team's leader: its earliest member still here (their colour is the team's). */
    MapQuizPlayer leader(int team) {
        if (team < 0 || team >= this.teams.size()) {
            return null;
        }
        for (String id : this.teams.get(team)) {
            MapQuizPlayer p = this.find(id);
            if (p != null) {
                return p;
            }
        }
        return null;
    }

    /** People who joined mid-game go straight into the smallest team (counting who's still here). */
    private void placeLatecomers() {
        if (this.state == statePlay) {
            for (MapQuizPlayer p : this.players()) {
                p.joinSession(); // in the session scores from when they join, even with nothing found
            }
        }
        if (this.teamCount == 0 || (this.state != statePlay && this.state != stateFinal)) {
            return;
        }
        for (MapQuizPlayer p : this.players()) {
            if (p.getTeam() < 0) {
                int best = 0;
                for (int t = 1; t < this.teams.size(); t++) {
                    if (this.here(t) < this.here(best)) {
                        best = t;
                    }
                }
                p.setTeam(best);
                this.teams.get(best).add(p.getId());
                this.allReadyAt = -1; // a new teammate hasn't pressed Ready to end
                this.room.changed();
            }
        }
    }

    /** @return how many of a team's players are still in the game (the list keeps those who left). */
    private int here(int team) {
        int n = 0;
        for (String id : this.teams.get(team)) {
            if (this.find(id) != null) {
                n++;
            }
        }
        return n;
    }

    /// NAMING PLACES ===================================================================
    /** @return the places on this game's map. */
    List<Places.Place> places() {
        return this.mapKey.equals("us") ? Places.states().on("us") : Places.world().on(this.mapKey);
    }

    private Places book() {
        return this.mapKey.equals("us") ? Places.states() : Places.world();
    }

    boolean isPlaying() {
        return this.state == statePlay && this.room.now() >= this.playStartsAt;
    }

    /**
     * Someone typed a name.
     * @return JSON for the phone: {"k":kind,"t":text}. Kinds: new (green), taken and info
     *         (orange), mine and wait (grey), wrong (red).
     */
    String guess(String id, String typed) {
        MapQuizPlayer p = this.find(id);
        if (p == null || !this.isPlaying()) {
            return reply("wait", "Not yet");
        }
        Side side = this.sideOf(p);
        if (side == null) {
            return reply("wait", "Not yet");
        }
        String noun = this.mapKey.equals("us") ? "state" : "country";
        Places.Match m = this.book().match(typed);
        if (m.reply != null) {
            return reply("info", m.reply);
        }
        if (m.place == null) {
            return reply("wrong", "Not a " + noun);
        }
        Places.Place place = m.place;
        if (this.clueMode) {
            if (this.clueCode == null) {
                return reply("wait", "Wait for the next clue");
            }
            if (!place.code.equals(this.clueCode)) {
                return reply("wrong", "Not " + place.name);
            }
            this.claim(place, side, p);
            this.reveal(side.key, p.getName());
            return reply("new", place.name);
        }
        if (!place.maps.contains(this.mapKey)) {
            return reply("info", place.name + " isn't in " + MAP_NAMES.get(this.mapKey));
        }
        Claim c = this.claims.get(place.code);
        if (c != null) {
            if (c.side.equals(side.key)) {
                String who = this.teamCount == 0 ? "You already have " : "Your team already has ";
                return reply("mine", who + place.name);
            }
            return reply("taken", place.name + ": " + c.playerName + " got it first");
        }
        this.claim(place, side, p);
        if (this.claims.size() == this.places().size()) {
            this.end("complete");
        }
        return reply("new", place.name);
    }

    private static String reply(String kind, String text) {
        return "{\"k\":" + Json.text(kind) + ",\"t\":" + Json.text(text) + "}";
    }

    /** Gives a place to a side, with the shade most different from its neighbours'. */
    private void claim(Places.Place place, Side side, MapQuizPlayer by) {
        ArrayList<Integer> near = new ArrayList<>();
        for (String n : place.neighbours) {
            Claim c = this.claims.get(n);
            if (c != null && c.side.equals(side.key)) {
                near.add(c.shade);
            }
        }
        int shade = Shades.pick(near, this.random);
        this.order++;
        this.claims.put(place.code, new Claim(side.key, by.getId(), by.getName(), shade, this.order));
        by.addFound(place.area);
        // (the session scores count countries either way, so every MAP QUIZ game adds up the same)
        by.addPoints(this.byArea ? (int) Math.round(place.area) : 1, this.order, 1);
        this.room.changed();
    }

    boolean setReady(String id, boolean on) {
        MapQuizPlayer p = this.find(id);
        if (p == null || this.state != statePlay) {
            return false;
        }
        Side side = this.sideOf(p);
        if (side == null) {
            return false;
        }
        side.ready = on;
        this.checkReady();
        this.room.changed();
        return true;
    }

    /** Once every side still playing is ready, the 3-second countdown starts. */
    private void checkReady() {
        boolean all = !this.players().isEmpty();
        for (MapQuizPlayer p : this.players()) {
            Side s = this.sideOf(p);
            all &= s != null && s.ready;
        }
        if (!all) {
            this.allReadyAt = -1;
        } else if (this.allReadyAt < 0) {
            this.allReadyAt = this.room.now();
        }
    }

    boolean setSkip(String id, boolean on) {
        MapQuizPlayer p = this.find(id);
        if (p == null || this.state != statePlay || !this.clueMode || this.clueCode == null) {
            return false;
        }
        Side side = this.sideOf(p);
        if (side == null) {
            return false;
        }
        side.skip = on;
        boolean all = true;
        for (MapQuizPlayer q : this.players()) {
            Side s = this.sideOf(q);
            all &= s != null && s.skip;
        }
        if (all) {
            this.miss(); // everyone skipped: nobody gets it, and it's out of the game
        }
        this.room.changed();
        return true;
    }

    /// CLUES ===================================================================
    private void nextClue() {
        for (Side s : this.sides.values()) {
            s.skip = false;
        }
        this.revealCode = null;
        this.revealUntil = -1;
        if (this.pool.isEmpty()) {
            this.end(this.claims.size() == this.places().size() ? "complete" : "ended");
            return;
        }
        this.clueCode = this.pool.remove(0);
        // two random clues, then the flag (the biggest hint) last
        List<String> others = new ArrayList<>();
        boolean hasFlag = false;
        for (String c : this.book().get(this.clueCode).clues) {
            if ("FLAG".equals(c)) {
                hasFlag = true;
            } else {
                others.add(c);
            }
        }
        java.util.Collections.shuffle(others, this.random);
        this.clueTexts.clear();
        this.clueTexts.addAll(others.subList(0, Math.min(others.size(), hasFlag ? CLUES - 1 : CLUES)));
        if (hasFlag) {
            this.clueTexts.add("FLAG");
        }
        this.clueShown = 1;
        this.clueNumber++;
        this.clueEndsAt = this.room.now() + CLUE_MS;
        this.room.changed();
    }

    /** The next clue for this place, or, after the last one, it's missed. */
    private void nextClueOrMiss() {
        if (this.clueCode == null) {
            return;
        }
        if (this.clueShown >= this.clueTexts.size()) {
            this.miss();
            return;
        }
        this.clueShown++;
        this.clueEndsAt = this.room.now() + CLUE_MS;
        this.room.changed();
    }

    /** Nobody got it (time ran out, or everyone skipped): it's out of the game. */
    private void miss() {
        if (this.clueCode == null) {
            return;
        }
        this.missed.add(this.clueCode);
        this.reveal(null, null);
    }

    private void reveal(String side, String by) {
        this.revealCode = this.clueCode;
        this.revealSide = side;
        this.revealBy = by;
        this.revealUntil = this.room.now() + REVEAL_MS;
        this.clueCode = null;
        this.clueEndsAt = -1;
        this.room.changed();
    }

    /** The flag for the clue showing (its address doesn't say whose flag it is). */
    private Response flag() {
        if (this.clueCode == null || !this.clueTexts.subList(0, this.clueShown).contains("FLAG")) {
            return Response.notFound();
        }
        try {
            byte[] svg = Resources.read(this.getFolder() + "/" + this.book().get(this.clueCode).flag);
            return new Response(200, svg, "image/svg+xml", "no-store");
        } catch (IOException e) {
            return Response.notFound();
        }
    }

    /// TIME ===================================================================
    @Override
    public void tick() {
        this.placeLatecomers();
        if (this.state != statePlay) {
            return;
        }
        long now = this.room.now();
        if (now >= this.gameEndsAt) {
            this.room.chime(); // time's up: every phone (and the big screen) chimes
            this.end("time");
            return;
        }
        if (!this.started && now >= this.playStartsAt) {
            this.started = true; // "Get ready" is over: the typing box opens on every phone
            this.room.changed();
        }
        if (this.allReadyAt >= 0 && now - this.allReadyAt >= COUNTDOWN_MS) {
            this.end("ended");
            return;
        }
        if (this.clueMode && now >= this.playStartsAt) {
            if (this.clueCode == null && this.revealCode == null) {
                this.nextClue();
            } else if (this.clueCode != null && now >= this.clueEndsAt) {
                this.nextClueOrMiss(); // 10 seconds up: the next clue (or, after the last, it's missed)
            } else if (this.revealCode != null && now >= this.revealUntil) {
                this.nextClue();
            }
        }
    }

    private void end(String reason) {
        if (this.state != statePlay) {
            return;
        }
        if (this.clueMode && this.clueCode != null) {
            this.clueCode = null; // the clue showing doesn't count as missed: it was cut short
        }
        this.endReason = reason;
        this.allReadyAt = -1;
        this.state = stateFinal;
        this.room.changed();
    }

    boolean finalToLobby(String id) {
        if (this.find(id) == null) {
            return false;
        }
        if (this.state == stateFinal) {
            this.resetToLobby();
        }
        return true;
    }

    private void resetToLobby() {
        if (this.teamCount > 0 && (this.state == statePlay || this.state == stateFinal)) {
            // remembered, so the next team game can start with the same teams
            this.lastTeams.clear();
            for (List<String> t : this.teams) {
                this.lastTeams.add(new ArrayList<>(t));
            }
        }
        this.state = stateLobby;
        this.teams.clear();
        this.teamCount = 0;
        for (MapQuizPlayer p : this.players()) {
            p.setTeam(-1);
        }
        this.room.changed();
    }

    /// SOMEONE LEAVES ===================================================================
    @Override
    public void beforeRemoving(int index) {
        MapQuizPlayer p = this.players().get(index);
        Side own = this.teamCount == 0 ? this.sides.get("p:" + p.getId()) : null;
        if (own != null) {
            this.refreshSide(own); // keep their name and colour for the map
        }
        if (this.state == stateTeams) {
            this.leaveTeam(p);
        }
    }

    @Override
    public void afterRemoving(int index) {
        if (this.players().isEmpty()) {
            this.resetToLobby();
            return;
        }
        if (this.state == stateLobby && this.teamCount > 0) {
            this.teamCount = 0;
        }
        if (this.state == statePlay) {
            this.checkReady();
            if (this.clueMode && this.clueCode != null) {
                boolean all = true;
                for (MapQuizPlayer q : this.players()) {
                    Side s = this.sideOf(q);
                    all &= s != null && s.skip;
                }
                if (all) {
                    this.miss();
                }
            }
        }
        this.room.changed();
    }

    /// THE HOST ===================================================================
    @Override
    public List<HostButton> getHostButtons() {
        return List.of(
            new HostButton("Skip country", HostButton.ORANGE,
                () -> this.state == statePlay && this.clueMode && this.clueCode != null,
                () -> "Skip this " + (this.mapKey.equals("us") ? "state" : "country") + "? Nobody gets it, and it's out of the game.",
                () -> {
                    this.miss();
                    this.room.changed();
                }));
    }

    @Override
    public String getEndGameQuestion() {
        if (this.state == stateLobby || this.state == stateTeams) {
            return "Reset the lobby? Teams and settings are cleared.";
        } else if (this.state == stateFinal) {
            return "Close the final scores and send everyone back to the lobby?";
        }
        return "End the game? Everyone sees the final map and scores.";
    }

    @Override
    public String getEndGameLabel() {
        if (this.state == stateLobby || this.state == stateTeams) {
            return "Reset lobby";
        } else if (this.state == stateFinal) {
            return "Back to lobby";
        }
        return "End game";
    }

    @Override
    public void hostEndGame() {
        if (this.state == statePlay) {
            this.end("ended");
        } else {
            this.resetToLobby();
        }
    }

    @Override
    public String getHostStatus() {
        String map = MAP_NAMES.get(this.mapKey);
        String mode = this.clueMode ? "Clue Game" : "Classic Game";
        return switch (this.state) {
            case stateLobby -> ""; // the player list already shows who's in the lobby
            case stateTeams -> "Picking teams · " + mode + " · " + map;
            case statePlay -> mode + " · " + map + " · " + this.claims.size() + " of " + this.places().size() + " found";
            default -> "Final map · " + map + " · " + this.claims.size() + " of " + this.places().size() + " found";
        };
    }

    @Override
    public PlayerStatus getStatus(Player player) {
        MapQuizPlayer p = (MapQuizPlayer) player;
        String noun = this.mapKey.equals("us") ? "states" : "countries";
        return switch (this.state) {
            case stateLobby -> new PlayerStatus("In lobby", PlayerStatus.GRAY);
            case stateTeams -> p.getTeam() < 0 ? new PlayerStatus("No team yet", PlayerStatus.GRAY)
                    : new PlayerStatus(this.teamName(p.getTeam()), PlayerStatus.GREEN);
            case statePlay -> {
                boolean ready = this.sides.containsKey(this.sideKey(p)) && this.sides.get(this.sideKey(p)).ready;
                yield new PlayerStatus(p.getFound() + " " + noun + (ready ? " · ready to end" : ""),
                        ready ? PlayerStatus.GREEN : PlayerStatus.GRAY);
            }
            default -> new PlayerStatus("Final map · " + p.getFound() + " " + noun, PlayerStatus.GRAY);
        };
    }

    private String sideKey(MapQuizPlayer p) {
        return this.teamCount == 0 ? "p:" + p.getId() : "t:" + p.getTeam();
    }

    String teamName(int t) {
        MapQuizPlayer leader = this.leader(t);
        return leader == null ? "Team " + (t + 1) : "Team " + PlayerColors.name(leader.getColor());
    }

    /// WHAT PHONES SEE ===================================================================
    @Override
    public void writeState(StringBuilder json, Player viewer) {
        long now = this.room.now();
        json.append(",\"state\":").append(Json.text(new String[] {"LOBBY", "TEAMS", "PLAY", "FINAL"}[this.state]));
        json.append(",\"mode\":").append(Json.text(this.clueMode ? "clue" : "classic"));
        json.append(",\"map\":").append(Json.text(this.mapKey));
        json.append(",\"mapName\":").append(Json.text(MAP_NAMES.get(this.mapKey)));
        json.append(",\"randomMap\":").append(this.randomMap);
        json.append(",\"minutes\":").append(this.minutes);
        json.append(",\"teams\":").append(this.teamCount);
        json.append(",\"byArea\":").append(this.byArea);
        json.append(",\"games\":").append(this.games);
        json.append(",\"placeCount\":").append(this.places().size());
        double land = 0;
        for (Places.Place p : this.places()) {
            land += p.area;
        }
        json.append(",\"land\":").append(Math.round(land));
        if (this.state == stateTeams) {
            json.append(",\"teamLimit\":").append(this.teamLimit());
            json.append(",\"teamProblem\":").append(Json.text(this.teamProblem()));
            json.append(",\"teamList\":[");
            for (int t = 0; t < this.teamCount; t++) {
                json.append(t > 0 ? "," : "").append("{\"name\":").append(Json.text(this.teamName(t)));
                MapQuizPlayer leader = this.leader(t);
                json.append(",\"color\":").append(Json.text(leader == null ? null : Room.colorOf(leader)));
                json.append(",\"members\":").append(this.indexes(this.teams.get(t))).append('}');
            }
            json.append(']');
        }
        if (this.state == statePlay || this.state == stateFinal) {
            if (this.state == statePlay) {
                json.append(",\"startsIn\":").append(Math.max(0, this.playStartsAt - now));
                json.append(",\"timeLeft\":").append(Math.max(0, this.gameEndsAt - Math.max(now, this.playStartsAt)));
                if (this.allReadyAt >= 0) {
                    json.append(",\"endsIn\":").append(Math.max(0, COUNTDOWN_MS - (now - this.allReadyAt)));
                }
            }
            json.append(",\"endReason\":").append(Json.text(this.endReason));
            json.append(",\"sameTeams\":").append(this.canUseSameTeams());
            this.writeSides(json);
            json.append(",\"claims\":[");
            boolean first = true;
            for (Map.Entry<String, Claim> e : this.claims.entrySet()) {
                Claim c = e.getValue();
                Side s = this.sides.get(c.side);
                json.append(first ? "" : ",").append('[').append(Json.text(e.getKey()))
                    .append(',').append(Json.text(c.side))
                    .append(',').append(Json.text(Shades.shade(s.color, c.shade, s.spread)))
                    .append(',').append(Json.text(c.playerName))
                    .append(',').append(c.order)
                    .append(',').append(Json.text(this.book().get(e.getKey()).name));
                MapQuizPlayer finder = this.find(c.playerId);              // -1 if they've left
                json.append(',').append(finder == null ? -1 : this.players().indexOf(finder)).append(']');
                first = false;
            }
            json.append(']');
            json.append(",\"missed\":").append(Json.list(new ArrayList<>(this.missed)));
            if (this.clueMode) {
                json.append(",\"clueNumber\":").append(this.clueNumber);
                if (this.clueCode != null) {
                    // the clues showing so far (null = the flag), and how many there'll be
                    List<String> shown = new ArrayList<>();
                    for (String c : this.clueTexts.subList(0, this.clueShown)) {
                        shown.add("FLAG".equals(c) ? null : c);
                    }
                    json.append(",\"clue\":{\"clues\":").append(Json.list(shown))
                        .append(",\"total\":").append(this.clueTexts.size())
                        .append(",\"left\":").append(Math.max(0, this.clueEndsAt - now))
                        .append(",\"ms\":").append(CLUE_MS).append('}');
                }
                if (this.revealCode != null) {
                    Places.Place p = this.book().get(this.revealCode);
                    json.append(",\"reveal\":{\"code\":").append(Json.text(p.code))
                        .append(",\"name\":").append(Json.text(p.name))
                        .append(",\"side\":").append(Json.text(this.revealSide))
                        .append(",\"by\":").append(Json.text(this.revealBy)).append('}');
                }
                if (this.state == stateFinal) {
                    json.append(",\"asked\":").append(Json.list(this.askedCodes()));
                }
            }
            if (this.state == stateFinal) {
                json.append(",\"names\":{");
                boolean f = true;
                for (Places.Place p : this.places()) {
                    json.append(f ? "" : ",").append(Json.text(p.code)).append(':').append(Json.text(p.name));
                    f = false;
                }
                json.append('}');
            }
        }
        if (viewer instanceof MapQuizPlayer me && (this.state == statePlay || this.state == stateFinal)) {
            json.append(",\"mySide\":").append(Json.text(this.sideKey(me)));
        }
    }

    /** The places asked in a Clue Game (found or missed), for the final map. */
    private List<String> askedCodes() {
        ArrayList<String> out = new ArrayList<>(this.claims.keySet());
        out.addAll(this.missed);
        return out;
    }

    /** Every side (player or team), with its score, for the scoreboards. */
    private void writeSides(StringBuilder json) {
        for (MapQuizPlayer p : this.players()) {
            Side s = this.sideOf(p);
            if (s != null) {
                this.refreshSide(s);
            }
        }
        HashMap<String, int[]> found = new HashMap<>();
        HashMap<String, Double> land = new HashMap<>();
        for (Map.Entry<String, Claim> e : this.claims.entrySet()) {
            Claim c = e.getValue();
            found.computeIfAbsent(c.side, k -> new int[1])[0]++;
            land.merge(c.side, this.book().get(e.getKey()).area, Double::sum);
        }
        json.append(",\"sides\":[");
        boolean first = true;
        for (Side s : this.sides.values()) {
            json.append(first ? "" : ",").append("{\"key\":").append(Json.text(s.key))
                .append(",\"name\":").append(Json.text(s.name))
                .append(",\"color\":").append(Json.text(s.color))
                .append(",\"ink\":").append(Json.text(PlayerColors.inkFor(s.color)))
                .append(",\"found\":").append(found.containsKey(s.key) ? found.get(s.key)[0] : 0)
                .append(",\"area\":").append(Math.round(land.getOrDefault(s.key, 0.0)))
                .append(",\"ready\":").append(s.ready)
                .append(",\"skip\":").append(s.skip);
            if (s.key.startsWith("t:")) {
                int t = Integer.parseInt(s.key.substring(2));
                json.append(",\"members\":").append(t < this.teams.size() ? this.indexes(this.teams.get(t)) : "[]");
            } else {
                MapQuizPlayer p = this.find(s.key.substring(2));
                json.append(",\"player\":").append(p == null ? -1 : this.players().indexOf(p));
            }
            json.append('}');
            first = false;
        }
        json.append(']');
    }

    /** @return the players' places in the list, e.g. [0,3]. */
    private String indexes(List<String> ids) {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (String id : ids) {
            MapQuizPlayer p = this.find(id);
            if (p != null) {
                sb.append(first ? "" : ",").append(this.players().indexOf(p));
                first = false;
            }
        }
        return sb.append(']').toString();
    }

    @Override
    public void writePlayer(StringBuilder json, Player player, int index, Player viewer) {
        MapQuizPlayer p = (MapQuizPlayer) player;
        json.append(",\"found\":").append(p.getFound());
        json.append(",\"land\":").append(Math.round(p.getLand()));
        json.append(",\"teamNo\":").append(p.getTeam());
        if (this.teamCount > 0 && p.getTeam() >= 0 && this.state != stateLobby) {
            MapQuizPlayer leader = this.leader(p.getTeam());
            if (leader != null) {
                json.append(",\"team\":").append(Json.text(Room.colorOf(leader))); // the ring on their icon
            }
        }
    }

    /// HELPERS ===================================================================
    @SuppressWarnings("unchecked")
    List<MapQuizPlayer> players() {
        return (List<MapQuizPlayer>) (List<?>) this.room.getPlayers();
    }

    MapQuizPlayer find(String id) {
        if (id == null) {
            return null;
        }
        for (MapQuizPlayer p : this.players()) {
            if (p.getId().equals(id)) {
                return p;
            }
        }
        return null;
    }

    Room room() {return this.room;}
    int getState() {return this.state;}
    String getMapKey() {return this.mapKey;}
    Map<String, Claim> getClaims() {return this.claims;}
    String getClueCode() {return this.clueCode;}
    String getEndReason() {return this.endReason;}
    long getPlayStartsAt() {return this.playStartsAt;}
    List<List<String>> getTeams() {return this.teams;}

    /** Reads one of the game's files (used by the logo). */
    static String readFile(String name) throws IOException {
        return new String(Resources.read("games/mapquiz/" + name), StandardCharsets.UTF_8);
    }
}
