// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Everyone who has joined, and the game they're playing (picked by the host).
 * Handles what every game shares: joining, names, rejoining after going offline, the
 * waiting list, kicking and leaving, and the parts of the phone page that aren't the game.
 * <p>
 * Every public method is synchronized: phones talk to the server at the same time (each
 * request runs on its own thread), and the room is the one lock for the whole game.
 * The game is only ever called from inside these methods.
 * <p>
 * Each room has a code (e.g. "KQXT", in the address phones use) and a secret host key that
 * only the host's page knows. Online, a server can have many rooms at once; on a laptop
 * there's one.
 */
public class Room {
    /// CLASS ATTRIBUTES ===================================================================
    public static final int maxNameLength = 20;
    public static final long offlineMs = 5000; // host list shows "offline" after this long without a check-in
    // typing an offline player's name gives you their spot once they're offline (the same
    // moment their host row turns orange). A second person with the same name is warned by
    // the phone's orange "Ann is in this game" popup first, so nobody takes a spot by accident.
    public static final long rejoinMs = offlineMs;
    // the letters room codes are made from: no vowels (so codes never spell words) and no
    // letters that look like numbers
    public static final String CODE_LETTERS = "BCDFGHJKLMNPQRSTVWXZ";
    public static final int CODE_LENGTH = 4;
    private static final SecureRandom SECRETS = new SecureRandom();

    private final String siteTitle;   // shown while the host is choosing a game
    private final String code;        // e.g. "KQXT": in the address, e.g. /KQXT/
    private final String hostKey;     // secret: only the host's page has it
    private int maxPlayers = 0;       // 0 = no limit (online rooms have one)
    // new every time the program starts, so phones can tell an old game from a new one
    private final String serverId = UUID.randomUUID().toString().substring(0, 8);
    private final ArrayList<Player> players = new ArrayList<>();
    private final ArrayList<Player> waiting = new ArrayList<>(); // joined mid-game, enter when the game lets them
    private final HashSet<String> kicked = new HashSet<>();        // ids the host removed
    // everyone who left this session (or was removed), remembered with their session scores until
    // the session ends, so they stay on the scoreboard and can come back by typing their name.
    // Their icon is gone (so others can take the colour) and they don't count towards the limit.
    private final ArrayList<Player> gone = new ArrayList<>();
    // those who left during the game being played: still on its scoreboards until it's over
    private final ArrayList<Player> leftThisGame = new ArrayList<>();
    private static final int PARTY_FIRST = 3; // party points for 1st place in a game type (2nd one less, ...)
    private static final int MAX_GONE = 60;   // the most who left that a session remembers (the oldest go first)

    private Game game;                 // null while the host is choosing a game
    private int version = 0;           // goes up on every change so phones know to redraw
    private int roster = 0;            // goes up when someone is removed, so phones reload images
    private LongSupplier clock = System::currentTimeMillis;
    private final Random random = new Random(); // for random icon colours
    // phones waiting for news (see awaitState): a phone with a question waiting counts as online
    private final HashMap<String, Integer> waitingForNews = new HashMap<>();
    private boolean soundOn = true;   // the host's Sound switch: chimes on every phone (and the host page)
    private int chimes = 0;           // goes up each time something should chime (e.g. a timer ran out)
    private long lastActive;          // the last time any phone or the host asked anything
    private long hostSeen;            // the last time the host page checked in
    private boolean closed = false;   // closed (online, after being empty for a while): phones are told

    /**
     * What happened when someone tried to join: their secret id, or why it didn't work.
     */
    public static class JoinResult {
        private final String id;
        private final String error;

        JoinResult(String id, String error) {
            this.id = id;
            this.error = error;
        }

        /** @return the new player's secret id, or null if they couldn't join. */
        public String getId() {return this.id;}

        /** @return why they couldn't join (shown on their phone), or null if they did. */
        public String getError() {return this.error;}
    }

    ///CONSTRUCTORS ===================================================================
    /**
     * @param siteTitle the name shown on phones while no game is picked, e.g. "PARTY GAMES".
     */
    public Room(String siteTitle) {
        this(siteTitle, newCode(), newSecret());
    }

    /**
     * @param siteTitle the name shown on phones while no game is picked, e.g. "PARTY GAMES".
     * @param code the room's code, e.g. "KQXT" (see newCode).
     * @param hostKey the host's secret key (see newSecret).
     */
    public Room(String siteTitle, String code, String hostKey) {
        this.siteTitle = siteTitle;
        this.code = code;
        this.hostKey = hostKey;
        this.lastActive = this.now();
        this.hostSeen = this.lastActive;
    }

    /** @return a random room code, e.g. "KQXT". */
    public static String newCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(CODE_LETTERS.charAt(SECRETS.nextInt(CODE_LETTERS.length())));
        }
        return sb.toString();
    }

    /** @return a long random secret (the host key), hard to guess. */
    public static String newSecret() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 24; i++) {
            sb.append(Integer.toHexString(SECRETS.nextInt(16)));
        }
        return sb.toString();
    }

    /// CHOOSING A GAME ===================================================================
    /**
     * Switches to a game (the host's game picker), or back to choosing (null).
     * Only works while nobody is in the middle of a game. Everyone who has joined stays
     * joined, with their score reset.
     * @param newGame the game to play, or null to go back to the game picker.
     * @return true if it switched.
     */
    public synchronized boolean setGame(Game newGame) {
        if (this.game != null && !this.game.isInLobby()) {
            return false;
        }
        convert(this.players, newGame);
        convert(this.waiting, newGame);
        this.players.addAll(this.waiting); // nobody needs to wait when a new game starts
        this.waiting.clear();
        this.game = newGame;
        this.leftThisGame.clear(); // a new game: only the players in it are on its scoreboards
        if (newGame != null) {
            newGame.attach(this);
        }
        this.bump();
        return true;
    }

    /**
     * Swaps each player for the new game's kind of player (same id, name and connection).
     * @param list the players or the waiting list.
     * @param newGame the game (or null for plain players).
     */
    private static void convert(ArrayList<Player> list, Game newGame) {
        for (int i = 0; i < list.size(); i++) {
            Player old = list.get(i);
            Player fresh = newGame == null ? new Player(old.getId(), old.getName())
                                           : newGame.newPlayer(old.getId(), old.getName());
            fresh.copyFrom(old);
            fresh.setSessionGame(newGame == null ? null : newGame.getTitle());
            list.set(i, fresh);
        }
    }

    /// JOINING AND LEAVING ===================================================================
    /**
     * Adds a new player once they've typed a name. If the game allows it (e.g. in its lobby),
     * they join straight away; otherwise they go on the waiting list until the game lets
     * them in (see admitWaiting).
     * @param name the name typed on the phone.
     * If the name belongs to a player who has gone offline, they rejoin as that player.
     * @return the player's secret id, or null if the name is blank or taken by someone online.
     */
    public synchronized String join(String name) {
        return this.join(name, null);
    }

    /**
     * Adds a player, like join(name), but with a one-time code from the phone. If the same
     * code arrives twice (the phone retried because the first answer got lost on a bad
     * connection), the player who already joined with it is returned instead of "name taken".
     * @param name the name typed on the phone.
     * @param joinKey a random code the phone made for this join (or null).
     * @return the player's secret id, or null if the name is blank or taken by someone online.
     */
    public synchronized String join(String name, String joinKey) {
        return this.joinPlayer(name, joinKey, -1).getId();
    }

    /**
     * Adds a player with the name and icon colour they picked.
     * If the same one-time code arrives twice, or the name belongs to someone whose phone
     * went offline, that player comes back with their old colour.
     * @param name the name typed on the phone.
     * @param joinKey a random code the phone made for this join (or null).
     * @param color the colour they picked (see PlayerColors), or -1 for a random one.
     * @return their secret id, or why they couldn't join.
     */
    public synchronized JoinResult joinPlayer(String name, String joinKey, int color) {
        long now = this.clock.getAsLong();
        if (joinKey != null && !joinKey.isBlank()) {
            for (Player p : this.everyone()) {
                if (joinKey.equals(p.getJoinKey())) {
                    p.setLastSeen(now);
                    return new JoinResult(p.getId(), null);
                }
            }
        }
        name = Text.clean(name, maxNameLength);
        if (name.isEmpty()) {
            return new JoinResult(null, "Type your name first.");
        }
        // rejoining: if that name belongs to someone whose phone is offline
        // (closed tab, new browser...), give them their spot back with their score,
        // progress and colour
        for (Player p : this.everyone()) {
            if (p.getName().equalsIgnoreCase(name) && this.isOffline(p, now, rejoinMs)) {
                p.setLastSeen(now);
                this.bump();
                return new JoinResult(p.getId(), null);
            }
        }
        if (this.maxPlayers > 0 && this.everyone().size() >= this.maxPlayers) {
            return new JoinResult(null, "This game is full (" + this.maxPlayers + " players).");
        }
        // coming back: that name belongs to someone who left this session, so they get their
        // profile and session scores back (and, if the game they left is still going, their
        // score in it)
        for (Player old : this.gone) {
            if (old.getName().equalsIgnoreCase(name)) {
                return this.comeBack(old, joinKey, color, now);
            }
        }
        if (this.isNameTaken(name)) {
            // someone online already has this name
            return new JoinResult(null, "That name is already taken, pick another. "
                    + "(If it's you on a new tab, wait a few seconds and try again.)");
        }
        if (color >= 0 && !PlayerColors.open(this.everyone()).contains(color)) {
            // someone else picked it a moment ago (or its stage isn't open)
            return new JoinResult(null, "That colour was just taken. Pick another one.");
        }
        String id = UUID.randomUUID().toString();
        Player p = this.game == null ? new Player(id, name) : this.game.newPlayer(id, name);
        p.setSessionGame(this.game == null ? null : this.game.getTitle());
        p.setLastSeen(now);
        p.setJoinKey(joinKey);
        p.setColor(color >= 0 ? color : PlayerColors.random(this.everyone(), this.random));
        if (this.game == null || this.game.canJoinNow()) {
            this.players.add(p);
        } else {
            this.waiting.add(p);
        }
        this.bump();
        return new JoinResult(id, null);
    }

    /**
     * Brings back someone who left this session (see joinPlayer).
     * @param old the player who left.
     * @param joinKey the phone's one-time code for this join.
     * @param color the colour they picked, or -1 for their old one if it's free (else random).
     * @return their secret id, or why they couldn't join.
     */
    private JoinResult comeBack(Player old, String joinKey, int color, long now) {
        List<Integer> open = PlayerColors.open(this.everyone());
        if (color >= 0 && !open.contains(color)) {
            return new JoinResult(null, "That colour was just taken. Pick another one.");
        }
        int wanted = color >= 0 ? color : old.getColor();
        Player p;
        if (this.leftThisGame.contains(old)) {
            p = old; // back to the game they left, with their score in it
        } else {
            p = this.game == null ? new Player(old.getId(), old.getName()) : this.game.newPlayer(old.getId(), old.getName());
            p.copyFrom(old);
            p.setSessionGame(this.game == null ? null : this.game.getTitle());
        }
        this.gone.remove(old);
        this.leftThisGame.remove(old);
        this.kicked.remove(p.getId());
        p.setLastSeen(now);
        p.setJoinKey(joinKey);
        p.setColor(wanted >= 0 && open.contains(wanted) ? wanted : PlayerColors.random(this.everyone(), this.random));
        if (this.game == null || this.game.canJoinNow()) {
            this.players.add(p);
        } else {
            this.waiting.add(p);
        }
        this.bump();
        return new JoinResult(p.getId(), null);
    }

    /**
     * Changes a player's icon colour (tapping their icon, at any point in the game).
     * @param id the player's secret id.
     * @param color the new colour (see PlayerColors).
     * @return true if it changed (or was already that colour).
     */
    public synchronized boolean setColor(String id, int color) {
        Player p = findIn(this.everyone(), id);
        if (p == null || color < 0 || color >= PlayerColors.count()) {
            return false;
        }
        if (p.getColor() == color) {
            return true;
        }
        if (!PlayerColors.open(this.everyone()).contains(color)) {
            return false; // taken, or its stage isn't open yet
        }
        p.setColor(color);
        this.bump();
        return true;
    }

    /**
     * Changes a player's name (tapping their icon, at any point in the game). It's blocked
     * only if someone here already has that name.
     * @param id the player's secret id.
     * @param newName the name they typed.
     * @return null if it worked, or why it didn't (shown on their phone).
     */
    public synchronized String rename(String id, String newName) {
        Player p = findIn(this.everyone(), id);
        if (p == null) {
            return "You're not in the game.";
        }
        newName = Text.clean(newName, maxNameLength);
        if (newName.isEmpty()) {
            return "Type your name first.";
        }
        if (newName.equals(p.getName())) {
            return null; // nothing to change
        }
        for (Player other : this.known()) {
            if (other != p && other.getName().equalsIgnoreCase(newName)) {
                return "That name is already taken, pick another.";
            }
        }
        p.setName(newName); // (their old name is free again)
        this.bump();
        return null;
    }

    /**
     * What a name someone is typing to join would mean, so their phone can ask "is that
     * you?" first:
     *   "rejoin:Ann" - a player in this game (their name as they spelled it) whose phone
     *              has been offline long enough that joining with this name gives you
     *              their spot (orange popup)
     *   "none"   - nothing to ask (a free name, your own name, or someone here who's still
     *              online, which gets "name taken" instead)
     * @param id who's asking (can be unknown, e.g. someone on the join screen).
     * @param name the name they typed.
     * @return "rejoin:<name>" or "none".
     */
    public synchronized String checkName(String id, String name) {
        name = Text.clean(name, maxNameLength);
        if (name.isEmpty()) {
            return "none";
        }
        for (Player p : this.everyone()) {
            if (p.getName().equalsIgnoreCase(name)) {
                boolean offline = this.isOffline(p, this.now(), rejoinMs);
                return offline && !p.getId().equals(id) ? "rejoin:" + p.getName() : "none";
            }
        }
        for (Player p : this.gone) {
            if (p.getName().equalsIgnoreCase(name)) {
                return "rejoin:" + p.getName(); // someone who left this session
            }
        }
        return "none";
    }

    /**
     * Checks if someone (playing or waiting) already has this name.
     * Capitals don't matter, so "john" and "JOHN" count as the same name.
     * @param name the name to check.
     * @return true if it's taken.
     */
    public synchronized boolean isNameTaken(String name) {
        name = Text.clean(name, maxNameLength);
        for (Player p : this.known()) {
            if (p.getName().equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Removes someone (the host's red X button). Works on waiting players and players in
     * the middle of a game; the game decides how to carry on without them.
     * Their phone shows that they were removed.
     * @param id the secret id of the person to remove.
     * @return true if someone was removed.
     */
    public synchronized boolean kick(String id) {
        return this.remove(id, true);
    }

    /**
     * A player leaves on their own (the red "Leave" button on their phone).
     * The game carries on without them, exactly like a kick, but their phone isn't told
     * "the host removed you": it shows "You left the game" by itself.
     * @param id the player's secret id.
     * @return true if they were in the game (or on the waiting list).
     */
    public synchronized boolean leave(String id) {
        return this.remove(id, false);
    }

    /**
     * Takes someone out, letting the game fix things up around them.
     * @param id their secret id.
     * @param byHost true if the host kicked them (their phone then says so).
     * @return true if someone was removed.
     */
    private boolean remove(String id, boolean byHost) {
        Player w = findIn(this.waiting, id);
        Player p = findIn(this.players, id);
        if (w == null && p == null) {
            return false;
        }
        if (byHost) {
            this.kicked.add(id);
        }
        this.bump();
        if (w != null) {
            this.waiting.remove(w);
            this.remember(w);
            return true;
        }
        int k = this.players.indexOf(p);
        if (this.game != null) {
            this.game.beforeRemoving(k);
        }
        this.players.remove(k);
        this.roster++;
        if (this.game != null) {
            this.game.afterRemoving(k);
        }
        this.remember(p);
        if (this.game != null && !this.game.isInLobby()) {
            this.leftThisGame.add(p); // stays on this game's scoreboards, with their score
        }
        return true;
    }

    /**
     * Remembers someone who left, for the session scores and so they can come back. A session
     * only remembers so many (MAX_GONE), so it can't grow forever: the first to leave go first.
     * @param p who left.
     */
    private void remember(Player p) {
        this.gone.add(p);
        while (this.gone.size() > MAX_GONE) {
            this.leftThisGame.remove(this.gone.remove(0));
        }
    }

    /// USED BY GAMES (while the room's lock is held) =========================================
    /**
     * Moves everyone on the waiting list into the game, e.g. when a new round starts.
     */
    public void admitWaiting() {
        this.players.addAll(this.waiting);
        this.waiting.clear();
    }

    /**
     * Tells phones something changed, so they redraw.
     */
    public void changed() {
        if (this.game != null && this.game.isInLobby()) {
            this.leftThisGame.clear(); // back in the lobby: those who left drop off the game's lists
        }
        this.bump();
    }

    /**
     * Something changed: phones redraw, and any phone waiting for news gets it straight away.
     * (Safe to call with or without the lock: Java's locks can be taken twice by one thread.)
     */
    private void bump() {
        synchronized (this) {
            this.version++;
            this.notifyAll();
        }
    }

    /**
     * Plays the chime on every phone and the host page (if the host's Sound switch is on),
     * e.g. when a turn timer runs out.
     */
    public void chime() {
        synchronized (this) {
            this.chimes++;
            this.bump();
        }
    }

    /**
     * Finds a player in the game (not the waiting list) by their secret id.
     * @param id the id.
     * @return the player, or null.
     */
    public Player find(String id) {
        return findIn(this.players, id);
    }

    /** @return everyone in the game, in join order. Games may read it but not add or remove. */
    public List<Player> getPlayers() {return this.players;}

    /** @return everyone waiting to join. */
    public List<Player> getWaiting() {return this.waiting;}

    /** @return the current time (tests can set the clock). */
    public long now() {return this.clock.getAsLong();}

    /// PHONES ===================================================================
    /**
     * Passes an action from a phone to the game (e.g. "/guess").
     * @param request what the phone sent.
     * @param id who sent it.
     * @return what to send back.
     */
    public synchronized Response handle(Request request, String id) {
        if (this.game == null) {
            return Response.text(409, "The host is still choosing a game.");
        }
        return this.game.handle(request, this.find(id));
    }

    /**
     * Called by the server several times a second, for anything on a timer.
     */
    public synchronized void tick() {
        if (this.game == null) {
            return;
        }
        try {
            this.game.tick();
        } catch (RuntimeException e) {
            // an error here would quietly stop the timer for good (Java cancels a repeating
            // task that throws), and every later countdown would get stuck, so log it and go on
            e.printStackTrace();
        }
    }

    /**
     * Builds what one phone needs to draw its screen, as JSON.
     * Never includes anything a player shouldn't know (like other players' ids).
     * Also notes that this phone is still connected (for "offline" on the host list).
     * @param id the player asking (can be unknown, e.g. someone who hasn't joined).
     * @return the state as a JSON string.
     */
    public synchronized String stateJson(String id) {
        Player me = this.find(id);
        int meIndex = me == null ? -1 : this.players.indexOf(me);
        Player waiter = findIn(this.waiting, id);
        boolean known = me != null || waiter != null;
        if (known) {
            (me != null ? me : waiter).setLastSeen(this.now()); // phone is still there
        }

        StringBuilder sb = new StringBuilder("{");
        sb.append("\"version\":").append(this.version);
        sb.append(",\"server\":").append(Json.text(this.serverId)); // changes when the host restarts
        sb.append(",\"site\":").append(Json.text(this.siteTitle));
        sb.append(",\"code\":").append(Json.text(this.code));
        sb.append(",\"sound\":").append(this.soundOn);  // the host's Sound switch
        sb.append(",\"chimes\":").append(this.chimes);  // a phone chimes when this goes up
        if (this.game == null) {
            sb.append(",\"game\":null");
        } else {
            sb.append(",\"game\":{\"name\":").append(Json.text(this.game.getName()))
              .append(",\"title\":").append(Json.text(this.game.getTitle()))
              .append(",\"logo\":").append(this.game.hasLogo()).append('}');
            sb.append(",\"inLobby\":").append(this.game.isInLobby()); // join screen: "a game is in progress"
        }
        sb.append(",\"me\":").append(meIndex);
        sb.append(",\"roster\":").append(this.roster);
        sb.append(",\"known\":").append(known);
        sb.append(",\"kicked\":").append(id != null && this.kicked.contains(id));
        sb.append(PlayerColors.pickerJson(this.everyone())); // for the colour pickers
        if (waiter != null) {
            sb.append(",\"waitingName\":").append(Json.text(waiter.getName()));
            sb.append(",\"waiter\":{\"name\":").append(Json.text(waiter.getName())); // their icon, for the top of the screen
            appendIcon(sb, waiter);
            sb.append('}');
        }

        sb.append(",\"players\":[");
        for (int i = 0; i < this.players.size(); i++) {
            Player p = this.players.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"name\":").append(Json.text(p.getName()));
            sb.append(",\"total\":").append(p.getTotalScore());
            sb.append(",\"reached\":").append(p.getReachedAt()); // ties: who got there first
            sb.append(",\"party\":").append(this.partyJson(p));   // their session scores
            appendIcon(sb, p);
            if (this.game != null) {
                this.game.writePlayer(sb, p, i, me);
            }
            sb.append('}');
        }
        sb.append(']');
        if (this.game == null) {
            sb.append(",\"state\":\"CHOOSING\"");
        } else {
            this.game.writeState(sb, me);
        }
        // who left during this game (on its scoreboards until it's over), and everyone who left
        // this session (for the session scores)
        if (this.game == null || this.game.isInLobby()) {
            this.leftThisGame.clear();
        }
        sb.append(",\"gone\":[");
        for (int i = 0; i < this.leftThisGame.size(); i++) {
            Player p = this.leftThisGame.get(i);
            sb.append(i > 0 ? "," : "").append("{\"name\":").append(Json.text(p.getName()))
              .append(",\"total\":").append(p.getTotalScore())
              .append(",\"reached\":").append(p.getReachedAt()).append(",\"left\":true}");
        }
        sb.append("],\"away\":[");
        for (int i = 0; i < this.gone.size(); i++) {
            Player p = this.gone.get(i);
            sb.append(i > 0 ? "," : "").append("{\"name\":").append(Json.text(p.getName()))
              .append(",\"party\":").append(this.partyJson(p)).append(",\"left\":true}");
        }
        sb.append("]}");
        return sb.toString();
    }

    /**
     * Like stateJson, but if nothing has changed since the version the phone already has, waits
     * (up to maxMs) for something to change first. So phones hear about changes the moment
     * they happen, and almost nothing is sent while nothing happens. While a phone is
     * waiting, it counts as online.
     * @param id the player asking.
     * @param since the version the phone already has (-1 = answer straight away).
     * @param maxMs the longest to wait.
     * @return the state as a JSON string, or null if the room has closed.
     */
    public synchronized String awaitState(String id, int since, long maxMs) {
        String key = id == null ? "" : id;
        this.waitingForNews.merge(key, 1, Integer::sum);
        try {
            long end = System.currentTimeMillis() + maxMs;
            this.touchPlayer(id);
            while (!this.closed && since == this.version) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) {
                    break;
                }
                try {
                    this.wait(left);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            return this.closed ? null : this.stateJson(id);
        } finally {
            if (this.waitingForNews.merge(key, -1, Integer::sum) <= 0) {
                this.waitingForNews.remove(key);
            }
        }
    }

    /**
     * Notes that a player's phone is still there (it asked something).
     * @param id their secret id (unknown ids are ignored).
     */
    private void touchPlayer(String id) {
        Player p = findIn(this.everyone(), id);
        if (p != null) {
            p.setLastSeen(this.now());
        }
    }

    /// HOST ===================================================================
    /**
     * Checks the host's secret key.
     * @param key the key the host page sent.
     * @return true if it's this room's host.
     */
    public boolean isHost(String key) {
        if (key == null || key.length() != this.hostKey.length()) {
            return false;
        }
        // compare every character, so how long it takes says nothing about the key
        int diff = 0;
        for (int i = 0; i < key.length(); i++) {
            diff |= key.charAt(i) ^ this.hostKey.charAt(i);
        }
        return diff == 0;
    }

    /**
     * What the host page shows, as JSON: the room, the game, the players and the buttons.
     * @param extra more fields from the server, each starting with a comma (e.g. the link).
     * @return the JSON.
     */
    public synchronized String hostJson(String extra) {
        this.hostSeen = this.now();
        long now = this.now();
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"version\":").append(this.version);
        sb.append(",\"code\":").append(Json.text(this.code));
        sb.append(",\"site\":").append(Json.text(this.siteTitle));
        sb.append(",\"sound\":").append(this.soundOn);
        sb.append(",\"chimes\":").append(this.chimes);
        if (this.game == null) {
            sb.append(",\"game\":null");
        } else {
            sb.append(",\"game\":{\"name\":").append(Json.text(this.game.getName()))
              .append(",\"title\":").append(Json.text(this.game.getTitle()))
              .append(",\"logo\":").append(this.game.hasLogo())
              .append(",\"inLobby\":").append(this.game.isInLobby())
              .append(",\"status\":").append(Json.text(this.game.getHostStatus()))
              .append(",\"endQuestion\":").append(Json.text(this.game.getEndGameQuestion()))
              .append(",\"endLabel\":").append(Json.text(this.game.getEndGameLabel()))
              .append(",\"buttons\":[");
            List<HostButton> buttons = this.game.getHostButtons();
            for (int i = 0; i < buttons.size(); i++) {
                HostButton b = buttons.get(i);
                if (i > 0) {
                    sb.append(',');
                }
                sb.append("{\"label\":").append(Json.text(b.getLabel()))
                  .append(",\"colour\":").append(Json.text(b.getColour()))
                  .append(",\"visible\":").append(b.isVisible())
                  .append(",\"question\":").append(Json.text(b.getQuestion()))
                  .append('}');
            }
            sb.append("]}");
        }
        sb.append(",\"players\":[");
        boolean first = true;
        for (String[] row : this.hostList()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append("{\"id\":").append(Json.text(row[0]))
              .append(",\"name\":").append(Json.text(row[1]))
              .append(",\"status\":").append(Json.text(row[2]))
              .append(",\"shade\":").append(Json.text(row[3]))
              .append(",\"offline\":").append(row[4])
              .append(",\"color\":").append(Json.text(row[5]))
              .append(",\"initials\":").append(Json.text(row[6]))
              .append(",\"ink\":").append(Json.text(row[7]))
              .append(",\"party\":").append(row[8])
              .append(",\"left\":").append(row[9])
              .append('}');
        }
        sb.append(']');
        sb.append(extra == null ? "" : extra);
        sb.append('}');
        return sb.toString();
    }

    /**
     * Runs one of the game's host buttons (by its place in getHostButtons), if it's showing.
     * @param index the button's place.
     * @return true if it ran.
     */
    public synchronized boolean pressButton(int index) {
        if (this.game == null) {
            return false;
        }
        List<HostButton> buttons = this.game.getHostButtons();
        if (index < 0 || index >= buttons.size() || !buttons.get(index).isVisible()) {
            return false;
        }
        this.press(buttons.get(index));
        return true;
    }

    /**
     * The host's Sound switch: whether phones (and the host page) chime.
     * @param on true for on.
     */
    public synchronized void setSound(boolean on) {
        this.soundOn = on;
        this.bump();
    }

    /// HOST PAGE: PLAYERS ===================================================================
    /**
     * The players list on the host page: everyone who has joined, with what they're
     * doing. Players first, then the waiting list.
     * @return rows of {secret id, name, status, row colour, offline, icon colour, initials,
     *         initials colour, session scores (JSON, see partyJson), left}, where row colour is
     *         "green", "red" or "gray", and offline and left are "true"/"false". Players who left
     *         this session come last, with no icon colour.
     */
    public synchronized ArrayList<String[]> hostList() {
        ArrayList<String[]> rows = new ArrayList<>();
        long now = this.now();
        for (Player p : this.players) {
            PlayerStatus status = this.game == null ? new PlayerStatus("Waiting for the host", PlayerStatus.GRAY)
                                                    : this.game.getStatus(p);
            rows.add(new String[]{p.getId(), p.getName(), status.getText() + this.offline(p, now),
                status.getColour(), String.valueOf(this.isOffline(p, now, offlineMs)),
                colorOf(p), p.getInitials(), inkOf(p), this.partyJson(p), "false"});
        }
        for (Player p : this.waiting) {
            rows.add(new String[]{p.getId(), p.getName(), "Wait list" + this.offline(p, now),
                PlayerStatus.GRAY, String.valueOf(this.isOffline(p, now, offlineMs)),
                colorOf(p), p.getInitials(), inkOf(p), this.partyJson(p), "false"});
        }
        for (Player p : this.gone) {
            // at the bottom, with no icon (their colour is free for others)
            rows.add(new String[]{p.getId(), p.getName(), "Left the game", PlayerStatus.GRAY, "false",
                "", p.getInitials(), "", this.partyJson(p), "true"});
        }
        return rows;
    }

    /**
     * Someone's session scores, for the phones and the host page: their place in each game type
     * they've played this session (by session points in it, the same points sharing a place),
     * and their party points from those places (3 for 1st, 2 for 2nd, 1 for 3rd), so every game
     * type counts the same however it keeps score. A game type only counts once two or more
     * people have played it and they're not all tied.
     * @param p the player (playing, waiting, or left this session).
     * @return e.g. {"points":5,"results":[["HEADBANDS",1,14],["MAP QUIZ",2,22]]}.
     */
    private String partyJson(Player p) {
        List<Player> all = this.known();
        int points = 0;
        StringBuilder results = new StringBuilder();
        for (Map.Entry<String, Integer> e : p.getSession().entrySet()) {
            int played = 0;
            int ahead = 0;
            boolean allSame = true;
            for (Player other : all) {
                Integer theirs = other.getSession().get(e.getKey());
                if (theirs == null) {
                    continue;
                }
                played++;
                if (theirs > e.getValue()) {
                    ahead++;
                }
                if (!theirs.equals(e.getValue())) {
                    allSame = false;
                }
            }
            if (played < 2 || allSame) {
                continue; // nobody to beat yet
            }
            int place = ahead + 1;
            points += Math.max(0, PARTY_FIRST + 1 - place);
            results.append(results.length() > 0 ? "," : "").append('[').append(Json.text(e.getKey()))
                   .append(',').append(place).append(',').append(e.getValue()).append(']');
        }
        return "{\"points\":" + points + ",\"results\":[" + results + "]}";
    }

    /**
     * The host's End game button. Always works: if anything goes wrong in the game,
     * the error is printed and the game's own last-resort reset runs.
     */
    public synchronized void hostEndGame() {
        if (this.game != null) {
            this.game.hostEndGame();
            this.bump();
        }
    }

    /**
     * Reads something from the game while holding the lock.
     * @param reader what to read, e.g. () -> game.isInLobby().
     * @param <T> what it returns.
     * @return the value.
     */
    public synchronized <T> T read(Supplier<T> reader) {
        return reader.get();
    }

    /**
     * Runs a host button's action while holding the lock.
     * @param button the button.
     */
    public synchronized void press(HostButton button) {
        button.run();
        this.bump();
    }

    /**
     * Whether a host button should show right now.
     * @param button the button.
     * @return true if it should show.
     */
    public synchronized boolean isVisible(HostButton button) {
        return button.isVisible();
    }

    /// ICONS ===================================================================
    /**
     * Adds a player's icon to the JSON: its colour, the initials, and their colour.
     * @param sb the JSON being built.
     * @param p the player.
     */
    private static void appendIcon(StringBuilder sb, Player p) {
        sb.append(",\"color\":").append(Json.text(colorOf(p)));
        sb.append(",\"ink\":").append(Json.text(inkOf(p)));
        sb.append(",\"initials\":").append(Json.text(p.getInitials()));
    }

    /** @return the player's icon colour, e.g. "#e94b4d" (grey if they somehow have none). */
    public static String colorOf(Player p) {
        return p.getColor() >= 0 && p.getColor() < PlayerColors.count() ? PlayerColors.hex(p.getColor()) : "#8b93a1";
    }

    /** @return the colour of the initials on the player's icon. */
    public static String inkOf(Player p) {
        return p.getColor() >= 0 && p.getColor() < PlayerColors.count() ? PlayerColors.ink(p.getColor()) : PlayerColors.DARK_INK;
    }

    /// HELPERS ===================================================================
    /**
     * Adds " (offline)" if a player's phone hasn't checked in for a few seconds
     * (screen locked, page closed, or lost connection).
     */
    private String offline(Player p, long now) {
        return this.isOffline(p, now, offlineMs) ? " (offline)" : "";
    }

    /**
     * Whether a player's phone is offline: it hasn't asked anything for a while, and isn't
     * waiting for news right now.
     */
    private boolean isOffline(Player p, long now, long afterMs) {
        return !this.waitingForNews.containsKey(p.getId()) && now - p.getLastSeen() > afterMs;
    }

    /** @return the players and the waiting list together. */
    private ArrayList<Player> everyone() {
        ArrayList<Player> all = new ArrayList<>(this.players);
        all.addAll(this.waiting);
        return all;
    }

    /** @return everyone this session: playing, waiting, and those who left. */
    private ArrayList<Player> known() {
        ArrayList<Player> all = this.everyone();
        all.addAll(this.gone);
        return all;
    }

    private static Player findIn(List<Player> list, String id) {
        if (id == null) {
            return null;
        }
        for (Player p : list) {
            if (p.getId().equals(id)) {
                return p;
            }
        }
        return null;
    }

    /// CLOSING (online) ===================================================================
    /** Notes that someone (a phone or the host) asked something. */
    public synchronized void touch() {
        this.lastActive = this.now();
    }

    /**
     * Whether this room can be closed: nobody is in it, and neither phones nor the host have
     * asked anything for a while (or nothing at all has happened for a very long time).
     * @param emptyMs how long an empty room stays open.
     * @param idleMs how long a room with nobody asking anything stays open.
     * @return true if it can close.
     */
    public synchronized boolean isAbandoned(long emptyMs, long idleMs) {
        long now = this.now();
        boolean quiet = this.waitingForNews.isEmpty();
        boolean empty = this.players.isEmpty() && this.waiting.isEmpty();
        long last = Math.max(this.lastActive, this.hostSeen);
        return quiet && ((empty && now - last > emptyMs) || now - last > idleMs);
    }

    /** Closes the room: phones waiting for news are told straight away. */
    public synchronized void close() {
        this.closed = true;
        this.notifyAll();
    }

    /// SETTERS & GETTERS ===================================================================
    public synchronized Game getGame() {return this.game;}
    public String getSiteTitle() {return this.siteTitle;}
    public String getCode() {return this.code;}
    public String getHostKey() {return this.hostKey;}
    public synchronized boolean isClosed() {return this.closed;}
    public synchronized boolean isSoundOn() {return this.soundOn;}
    public synchronized int getChimes() {return this.chimes;}
    public synchronized void setMaxPlayers(int max) {this.maxPlayers = max;}
    public synchronized void setClock(LongSupplier clock) { // for tests
        this.clock = clock;
        this.lastActive = this.now();
        this.hostSeen = this.lastActive;
    }
}
