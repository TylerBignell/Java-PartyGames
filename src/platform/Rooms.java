// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Every room on this server, found by its code.
 * <ul>
 *   <li>Laptop: one room, made when the program starts, open until it closes.</li>
 *   <li>Online: a room for each host who taps Host a game. Rooms close by themselves once
 *       they're empty and quiet for a while, and there are limits so one server stays
 *       healthy on the open internet (rooms at once, players per room, new rooms per
 *       person).</li>
 * </ul>
 */
public class Rooms {
    /// CLASS ATTRIBUTES ===================================================================
    public static final int MAX_ROOMS = 40;              // online: rooms open at once
    public static final int MAX_PLAYERS = 24;            // online: players (and wait list) per room
    public static final int MAX_PLAYERS_LAPTOP = 30;     // laptop: players per room (one for each colour)
    public static final int NEW_ROOMS_PER_PERSON = 6;    // online: new rooms per address...
    public static final long NEW_ROOMS_WINDOW_MS = 10 * 60_000; // ...in this long
    public static final long EMPTY_MS = 15 * 60_000;     // online: an empty, quiet room closes after this
    public static final long IDLE_MS = 3 * 60 * 60_000;  // online: any room nobody uses closes after this

    private final String siteTitle;
    private final boolean online;
    private final ArrayList<Game> samples = new ArrayList<>(); // see sampleGame
    private final List<Supplier<Game>> games; // the games a host can pick, in order
    private final Map<String, Room> rooms = new LinkedHashMap<>();
    private final Map<String, ArrayList<Long>> newRoomTimes = new HashMap<>(); // per address

    ///CONSTRUCTORS ===================================================================
    /**
     * @param siteTitle the name shown while no game is picked, e.g. "PARTY GAMES".
     * @param online true on a website (many rooms, with limits), false on a laptop (one room).
     * @param games the games a host can pick.
     */
    public Rooms(String siteTitle, boolean online, List<Supplier<Game>> games) {
        this.siteTitle = siteTitle;
        this.online = online;
        this.games = games;
    }

    /// METHODS ===================================================================
    /**
     * Makes a new room with a code nobody else is using.
     * @param who the address asking (online: limits new rooms per person; null = no limit).
     * @return the room, or null if the server is full or this person made too many.
     */
    public synchronized Room create(String who) {
        if (this.online && this.rooms.size() >= MAX_ROOMS) {
            return null;
        }
        if (this.online && who != null) {
            long now = System.currentTimeMillis();
            ArrayList<Long> times = this.newRoomTimes.computeIfAbsent(who, k -> new ArrayList<>());
            times.removeIf(t -> now - t > NEW_ROOMS_WINDOW_MS);
            if (times.size() >= NEW_ROOMS_PER_PERSON) {
                return null;
            }
            times.add(now);
        }
        String code;
        do {
            code = Room.newCode();
        } while (this.rooms.containsKey(code));
        Room room = new Room(this.siteTitle, code, Room.newSecret());
        room.setMaxPlayers(this.online ? MAX_PLAYERS : MAX_PLAYERS_LAPTOP);
        this.rooms.put(code, room);
        return room;
    }

    /**
     * Finds a room by its code (capitals don't matter).
     * @param code e.g. "KQXT".
     * @return the room, or null if there's no open room with that code.
     */
    public synchronized Room find(String code) {
        return code == null ? null : this.rooms.get(code.toUpperCase());
    }

    /** @return every open room (a copy, so it can be used without the lock). */
    public synchronized List<Room> all() {
        return new ArrayList<>(this.rooms.values());
    }

    /**
     * Online: closes rooms that have been empty and quiet for a while. Phones still on one
     * are told the game has ended. (The laptop's room never closes this way.)
     */
    public void closeAbandoned() {
        if (!this.online) {
            return;
        }
        for (Room room : this.all()) {
            if (room.isAbandoned(EMPTY_MS, IDLE_MS)) {
                room.close();
                synchronized (this) {
                    this.rooms.remove(room.getCode());
                }
            }
        }
        synchronized (this) {
            long now = System.currentTimeMillis();
            this.newRoomTimes.values().removeIf(t -> t.isEmpty() || now - t.get(t.size() - 1) > NEW_ROOMS_WINDOW_MS);
        }
    }

    /**
     * Makes a new copy of one of the games (the host picking it).
     * @param index its place in the list.
     * @return the game, or null if there's no game there.
     */
    public Game newGame(int index) {
        return index >= 0 && index < this.games.size() ? this.games.get(index).get() : null;
    }

    /**
     * The games a host can pick, for the host page.
     * @return e.g. [{"name":"Headbands","title":"HEADBANDS","description":"...","logo":true}]
     */
    public String gamesJson() {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < this.games.size(); i++) {
            Game g = this.sampleGame(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"name\":").append(Json.text(g.getName()))
              .append(",\"title\":").append(Json.text(g.getTitle()))
              .append(",\"description\":").append(Json.text(g.getDescription()))
              .append(",\"logo\":").append(g.hasLogo())
              .append(",\"folder\":").append(Json.text(g.getFolder()))
              .append('}');
        }
        return sb.append(']').toString();
    }

    /** @return the game folders, so the server can show a game's logo on the host page. */
    public List<String> gameFolders() {
        ArrayList<String> folders = new ArrayList<>();
        for (int i = 0; i < this.games.size(); i++) {
            folders.add(this.sampleGame(i).getFolder());
        }
        return folders;
    }

    /**
     * One copy of each game, made once, for its name, description and logo (so the host
     * page's game picker doesn't make a new game every time it loads).
     * @param index the game's place in the list.
     * @return the copy, or null if there's no such game.
     */
    public synchronized Game sampleGame(int index) {
        if (index < 0 || index >= this.games.size()) {
            return null;
        }
        while (this.samples.size() < this.games.size()) {
            this.samples.add(null);
        }
        if (this.samples.get(index) == null) {
            this.samples.set(index, this.games.get(index).get());
        }
        return this.samples.get(index);
    }

    public boolean isOnline() {return this.online;}
    public String getSiteTitle() {return this.siteTitle;}
    public synchronized int count() {return this.rooms.size();}
}
