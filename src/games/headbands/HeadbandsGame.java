// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package games.headbands;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import platform.Game;
import platform.HostButton;
import platform.Player;
import platform.PlayerStatus;
import platform.Request;
import platform.Response;
import platform.Room;
import platform.Text;

/**
 * All the rules of Headbands. There is no networking in here, so it can be tested with JUnit.
 * Joining, kicking and leaving are handled by the platform's Room, which also holds the
 * lock: every method here is called while the room is locked, so two phones can never
 * change the game at the same moment.
 */
public class HeadbandsGame implements Game {
    /// CLASS ATTRIBUTES ===================================================================
    static final String TITLE = "HEADBANDS"; // big title on the phones and host page
    // phones shrink images first (about 100-200 KB), so this is plenty, and keeps one
    // online server's memory safe
    static final int MAX_IMAGE_BYTES = 3 * 1024 * 1024; // 3 MB
    // picture formats phones send for photos (SVG is left out on purpose: it can carry code)
    static final Set<String> PHOTO_TYPES = Set.of("image/jpeg", "image/png",
            "image/gif", "image/webp", "image/heic", "image/heif", "image/avif", "image/bmp");

    // game states, in the order they happen
    static final int stateLobby = 0;   // players joining, pick a game mode
    static final int stateTheme = 1;   // Themed Game only: everyone types a theme
    static final int stateUpload = 2;  // everyone finds an image for their target
    static final int stateGuess = 3;   // in-person guessing, "Got it!" / "Forfeit"
    static final int stateReveal = 4;  // everyone sees their own image and the scores
    static final int stateFinal = 5;   // host ended the game: final scores and the winner

    static final int minPlayers = 2; // can't go lower: nobody else could find your image
                                     // no maximum: anyone can join while in the lobby
    static final int maxThemeLength = 40;
    static final long guessDelayMs = 3000; // wait this long after everyone taps, so mistakes can be undone
    // each turn: questions (a guess counts as one), or a timer
    static final int DEFAULT_QUESTIONS = 5;
    static final int MAX_QUESTIONS = 20;
    static final int MIN_TIMER_SECONDS = 10;
    static final int MAX_TIMER_SECONDS = 599;   // 9:59, so the timer never needs more than 4 characters
    static final long TIMER_ZERO_MS = 2000;     // how long the red "0" shows when time runs out
    static final int MAX_ROUNDS = 99;           // the most rounds a game can be set to

    private final Random random;
    private Room room;              // everyone who has joined (set by attach)

    private int state = stateLobby;
    private int round = 0;
    // different for every round ever played (round numbers restart each game, and when the
    // program restarts), so phones never show a saved copy of an old round's image
    private String imageKey = "";
    private int roundsEver = 0;
    private int themesSubmitted = 0; // themes submitted this round (for their order on the wheel)
    private long pressCount = 0; // counts "Got it!" presses, to know who pressed first
    private long scoreCount = 0; // counts score changes, to know who reached a score first
    private long allGuessedAt = -1; // when everyone had a button selected (-1 = not everyone yet)
    private long delayMs = guessDelayMs; // tests set this to 0
    private boolean themed = true;  // Themed Game (true) or No Theme Game (false)
    private int maxRounds = 0;      // game ends after this many rounds (0 = no limit)
    // each turn, picked in the lobby: a number of questions (a guess counts as one), or a
    // shared timer (in seconds; picking minutes in the lobby is just a convenience)
    private int turnQuestions = DEFAULT_QUESTIONS; // questions per turn (0 in timer mode)
    private int turnSeconds = 0;                   // seconds per turn (0 in questions mode)
    // the shared timer (timer mode, while guessing): anyone can start or stop it
    private long timerEndsAt = -1;   // when it runs out (-1 = not running)
    private long timerZeroUntil = -1; // it just ran out: shows a red "0" until this time
    private boolean gameOver;       // a limit was reached; the reveal leads to the final scores
    private String winningTheme;    // the theme picked this round (null in a No Theme Game)
    private String themeFrom;       // who suggested it
    private int themeChanges = 0;   // how many times the host picked a new theme this round
    private boolean endedByHost;    // true if the host pressed End round this round
    private HeadbandsPlayer firstGuesser; // picked at random when guessing starts

    ///CONSTRUCTORS ===================================================================
    /** Creates a game with a normal random generator. */
    public HeadbandsGame() {
        this(new Random());
    }

    /**
     * Creates a game with a given random generator (lets tests be repeatable).
     * @param random used for picking the theme, the first guesser, and targets.
     */
    public HeadbandsGame(Random random) {
        this.random = random;
    }

    /// ABOUT THE GAME (see Game) ===================================================================
    @Override public String getName() {return "Headbands";}
    @Override public String getTitle() {return TITLE;}
    @Override public String getDescription() {return "Everyone can see your image except you. Ask yes or no questions and guess it!";}
    @Override public String getFolder() {return "games/headbands";}
    // the logo says HEADBANDS, so it's only used while TITLE is HEADBANDS
    @Override public boolean hasLogo() {return TITLE.equalsIgnoreCase("HEADBANDS");}
    @Override public Player newPlayer(String id, String name) {return new HeadbandsPlayer(id, name);}
    @Override public void attach(Room room) {this.room = room;}
    @Override public int getMaxUploadBytes() {return MAX_IMAGE_BYTES;}

    /**
     * In the lobby, or while themes are being typed, new players join straight away.
     * Later in a round they go on the waiting list and join when the next round starts
     * (or when the host ends the game), so they get to suggest a theme.
     * @return true if someone joining now goes straight into the game.
     */
    @Override
    public boolean canJoinNow() {
        return this.state == stateLobby || this.state == stateTheme;
    }

    @Override
    public boolean isInLobby() {
        return this.state == stateLobby;
    }

    /// PHONES ===================================================================
    /**
     * Handles an action from a phone (see the buttons in phone.js).
     * @param r what the phone sent.
     * @param player who sent it (null if they're not in the game).
     * @return what to send back.
     */
    @Override
    public Response handle(Request r, Player player) {
        String id = player == null ? null : player.getId();
        switch (r.getPath()) {
            case "/start": // blank = -1 = the default (5 questions; no rounds limit)
                return Response.result(this.start(id, !"false".equals(r.param("themed")),
                        r.number("turn"), r.param("unit"), r.number("rounds")));
            case "/timer/start":
                return Response.result(this.startTimer(id));
            case "/timer/stop":
                return Response.result(this.stopTimer(id));
            case "/theme":
                return Response.result(this.submitTheme(id, r.text(maxThemeLength * 4)));
            case "/upload":
                if (r.isTooBig()) {
                    return Response.text(413, "That image is too big (max 3 MB).");
                }
                if (!PHOTO_TYPES.contains(r.getContentType())) {
                    // only real photo formats: an SVG "image" can carry code, so it's refused
                    return Response.text(415, "That file type isn't supported. Try a JPEG or PNG photo.");
                }
                return Response.result(this.upload(id, r.getBody(), r.number("thumb"), r.getContentType()));
            case "/image": {
                // size=small: the small copy, for the picture tiles (the full image when tapped)
                ImageData image = this.imageFor(id, r.number("of"), "small".equals(r.param("size")));
                if (image == null) {
                    return Response.text(404, "Not allowed");
                }
                // the address changes whenever the image does, so phones can keep it
                return new Response(200, image.bytes, image.type, "private, max-age=86400");
            }
            case "/guess": // phones send choice=got|forfeit|none
                return Response.result(r.param("choice") != null ? this.setGuess(id, r.param("choice"))
                        : this.guess(id, "true".equals(r.param("got"))));
            case "/next":
                return Response.result(this.nextRound(id));
            case "/end":
                return Response.result(this.playerEndGame(id));
            case "/lobby":
                return Response.result(this.backToLobby(id));
            default:
                return Response.notFound();
        }
    }

    /// THE GAME ===================================================================
    /**
     * Starts a Themed Game (used by tests).
     * @param id the player pressing start.
     * @return true if the game started.
     */
    boolean start(String id) {
        return this.start(id, true);
    }

    /**
     * Starts a game with the default turn rule (5 questions) and no rounds limit.
     * @param id the player pressing start.
     * @param themed true for a Themed Game, false for a No Theme Game.
     * @return true if the game started.
     */
    boolean start(String id, boolean themed) {
        return this.start(id, themed, -1, "questions", 0);
    }

    /**
     * Starts the first round once enough players have joined. Any player can press start.
     * The mode, the turn rule and the rounds limit stay the same until the game ends.
     * @param id the player pressing start.
     * @param themed true for a Themed Game, false for a No Theme Game.
     * @param turnAmount how many questions, seconds or minutes per turn (0 or less = the
     *                   default, 5 questions). Kept within 1-20 questions or 10 s - 9:59.
     * @param turnUnit "questions", "seconds" or "minutes".
     * @param maxRounds end the game after this many rounds (0 or less = no limit; at most 99).
     * @return true if the game started.
     */
    boolean start(String id, boolean themed, int turnAmount, String turnUnit, int maxRounds) {
        if (this.find(id) != null && this.state != stateLobby) {
            return true; // someone else started it a moment earlier: nothing to do
        }
        if (this.find(id) == null || this.players().size() < minPlayers) {
            return false;
        }
        this.themed = themed;
        int[] rule = turnRule(turnAmount, turnUnit);
        this.turnQuestions = rule[0];
        this.turnSeconds = rule[1];
        this.maxRounds = Math.max(0, Math.min(MAX_ROUNDS, maxRounds));
        this.gameOver = false;
        this.startRound();
        return true;
    }

    /**
     * Works out the turn rule from what was typed in the lobby, kept within the limits:
     * 1-20 questions, or a timer of 10 seconds to 9:59 (minutes are turned into seconds).
     * @param amount the number typed (0 or less = the default, 5 questions).
     * @param unit "questions", "seconds" or "minutes" (anything else = questions).
     * @return {questions per turn, seconds per turn}; one of them is 0.
     */
    static int[] turnRule(int amount, String unit) {
        if ("seconds".equals(unit) || "minutes".equals(unit)) {
            if (amount <= 0) {
                amount = "minutes".equals(unit) ? 1 : 60;
            }
            long seconds = "minutes".equals(unit) ? amount * 60L : amount;
            return new int[]{0, (int) Math.max(MIN_TIMER_SECONDS, Math.min(MAX_TIMER_SECONDS, seconds))};
        }
        int questions = amount <= 0 ? DEFAULT_QUESTIONS : Math.min(MAX_QUESTIONS, amount);
        return new int[]{questions, 0};
    }

    /// THE SHARED TIMER ===================================================================
    /**
     * Starts the shared timer (timer mode, while guessing). Any player can start it, and
     * every phone shows the same countdown. Got it! and Forfeit don't touch it.
     * @param id the player pressing it.
     * @return true if it's running now.
     */
    boolean startTimer(String id) {
        if (this.find(id) == null || this.state != stateGuess || this.turnSeconds <= 0) {
            return false;
        }
        if (this.timerEndsAt < 0) {
            this.timerEndsAt = this.room.now() + this.turnSeconds * 1000L;
            this.timerZeroUntil = -1;
            this.room.changed();
        }
        return true;
    }

    /**
     * Stops the shared timer (after the phone asked "Stop the timer?"). Any player can.
     * @param id the player pressing it.
     * @return true if it's stopped now.
     */
    boolean stopTimer(String id) {
        if (this.find(id) == null) {
            return false;
        }
        if (this.timerEndsAt >= 0 || this.timerZeroUntil >= 0) {
            this.clearTimer();
            this.room.changed();
        }
        return true;
    }

    /** Puts the timer back to its start button (e.g. when guessing ends). */
    private void clearTimer() {
        this.timerEndsAt = -1;
        this.timerZeroUntil = -1;
    }

    /**
     * @return milliseconds left on the timer, or -1 if it isn't running.
     */
    long getTimerLeft() {
        return this.timerEndsAt < 0 ? -1 : Math.max(0, this.timerEndsAt - this.room.now());
    }

    /** @return true while the red "0" shows (the timer just ran out). */
    boolean isTimerAtZero() {return this.timerZeroUntil >= 0;}

    /**
     * Clears last round's data. A Themed Game goes to the theme screen; a No Theme Game
     * goes straight to finding images. Scores are kept.
     */
    private void startRound() {
        this.room.admitWaiting(); // anyone who joined mid-round comes in now
        this.clearTimer();
        for (HeadbandsPlayer p : this.players()) {
            p.resetRound();
        }
        this.winningTheme = null;
        this.endedByHost = false;
        this.firstGuesser = null;
        this.allGuessedAt = -1;
        this.themeFrom = null;
        this.themeChanges = 0;
        this.round++;
        this.roundsEver++;
        this.themesSubmitted = 0;
        this.imageKey = Long.toString(System.currentTimeMillis(), 36) + "-" + this.roundsEver;
        if (this.themed) {
            this.state = stateTheme;
        } else {
            this.assignTargets();
            this.state = stateUpload;
        }
        this.room.changed();
    }

    /**
     * Saves a player's theme. When everyone has one, the game picks one at random.
     * @param id the player.
     * @param text the theme they typed.
     * @return true if it was accepted.
     */
    boolean submitTheme(String id, String text) {
        HeadbandsPlayer p = this.find(id);
        if (p == null || this.state != stateTheme || text == null || p.getTheme() != null) {
            return false;
        }
        text = Text.clean(text, maxThemeLength);
        if (text.isEmpty()) {
            return false;
        }
        p.setTheme(text);
        p.setThemeOrder(++this.themesSubmitted); // the theme wheel lists them in this order
        this.advanceIfReady();
        this.room.changed();
        return true;
    }

    /**
     * Moves to the next state if everyone has done what the current state asks.
     * Called after every action, and after someone leaves (they may have been the one
     * everyone was waiting on).
     */
    private void advanceIfReady() {
        List<HeadbandsPlayer> players = this.players();
        boolean allDone = true;
        for (HeadbandsPlayer p : players) {
            if (!this.isDone(p)) {
                allDone = false;
            }
        }
        if (this.state == stateTheme && allDone) {
            HeadbandsPlayer picked = players.get(this.random.nextInt(players.size()));
            this.winningTheme = picked.getTheme();
            this.themeFrom = picked.getName();
            this.assignTargets();
            this.state = stateUpload;
        } else if (this.state == stateUpload && allDone) {
            this.state = stateGuess;
            // pick who guesses first; the group goes clockwise (to the left) from there
            this.firstGuesser = players.get(this.random.nextInt(players.size()));
        } else if (this.state == stateGuess) {
            if (!allDone) {
                this.allGuessedAt = -1;            // someone changed their mind: stop the countdown
            } else if (this.delayMs == 0) {
                this.finishGuessing();
            } else if (this.allGuessedAt < 0) {
                this.allGuessedAt = this.room.now(); // start the countdown (see tick)
            }
        }
    }

    /**
     * Gives every player someone to find an image for (see Targets).
     */
    void assignTargets() {
        Targets.assign(this.players(), this.random);
    }

    /**
     * Saves the image a player found for their target. They can replace it until
     * everyone has uploaded. When everyone has, guessing starts.
     * @param id the player uploading.
     * @param data the image bytes.
     * @param type the image format, e.g. image/jpeg.
     * @return true if it was accepted.
     */
    boolean upload(String id, byte[] data, String type) {
        return this.upload(id, data, -1, type);
    }

    /**
     * Saves an image with its small copy: the phone sends the small copy first, then the
     * image, in one go.
     * @param id the player uploading.
     * @param data the small copy followed by the image.
     * @param thumbLength how many bytes the small copy is (-1 or 0 = there isn't one).
     * @param type the format of both, e.g. image/webp.
     * @return true if it was accepted.
     */
    boolean upload(String id, byte[] data, int thumbLength, String type) {
        HeadbandsPlayer p = this.find(id);
        if (p == null || this.state != stateUpload || data == null || data.length == 0
                || thumbLength >= data.length) {
            return false;
        }
        byte[] thumb = null;
        byte[] image = data;
        if (thumbLength > 0) {
            thumb = java.util.Arrays.copyOfRange(data, 0, thumbLength);
            image = java.util.Arrays.copyOfRange(data, thumbLength, data.length);
        }
        HeadbandsPlayer target = this.players().get(p.getTarget());
        target.setImage(image, thumb, type);
        p.setUploaded(true);
        this.advanceIfReady();
        this.room.changed();
        return true;
    }

    /**
     * Called when a player taps "Got it!" or "Forfeit". They work as toggles:
     * <ul>
     *   <li>tapping a button selects it; tapping it again un-selects it</li>
     *   <li>tapping the other button switches to it</li>
     * </ul>
     * Who got it first is decided by when "Got it!" was last selected, so un-selecting and
     * re-selecting moves you to the back of the line.
     * The round ends once every player has a button selected.
     * @param id the player.
     * @param gotIt true for "Got it!", false for "Forfeit".
     * @return true if it counted.
     */
    boolean guess(String id, boolean gotIt) {
        HeadbandsPlayer p = this.find(id);
        if (p == null || this.state != stateGuess) {
            return false;
        }
        boolean hadForfeit = p.isGuessDone() && !p.hasGotIt();
        String choice;
        if (gotIt) {
            choice = p.hasGotIt() ? "none" : "got";   // tapped again: un-select
        } else {
            choice = hadForfeit ? "none" : "forfeit";
        }
        return this.setGuess(id, choice);
    }

    /**
     * Sets a player's choice directly: "got" (Got it!), "forfeit", or "none" (nothing
     * selected). Phones send this instead of "toggle", so if a message gets sent twice
     * (a bad connection retrying), the second one changes nothing instead of undoing the first.
     * Selecting "got" when it's already selected keeps your place in the order.
     * @param id the player.
     * @param choice "got", "forfeit" or "none".
     * @return true if it counted.
     */
    boolean setGuess(String id, String choice) {
        HeadbandsPlayer p = this.find(id);
        if (p == null || this.state != stateGuess || choice == null) {
            return false;
        }
        switch (choice) {
            case "got" -> {
                if (!p.hasGotIt()) {
                    p.setGuessDone(true);
                    this.pressCount++;
                    p.setGotItOrder(this.pressCount);
                    p.setForfeitOrder(0);
                }
            }
            case "forfeit" -> {
                if (p.getForfeitOrder() == 0) { // already selected: keep their place in the list
                    p.setGuessDone(true);
                    this.pressCount++;
                    p.setForfeitOrder(this.pressCount);
                    p.setGotItOrder(0);
                }
            }
            case "none" -> {
                p.setGuessDone(false);
                p.setGotItOrder(0);
                p.setForfeitOrder(0);
            }
            default -> {
                return false;
            }
        }
        Scoring.updatePlaces(this.players());
        this.advanceIfReady();
        this.room.changed();
        return true;
    }

    /**
     * Called by the server several times a second. Ends the round once everyone has had a
     * button selected for 3 seconds without changing their mind.
     */
    @Override
    public void tick() {
        long now = this.room.now();
        if (this.timerEndsAt >= 0 && now >= this.timerEndsAt) {
            this.timerEndsAt = -1;                    // time's up: a red "0" for a moment
            this.timerZeroUntil = now + TIMER_ZERO_MS;
            this.room.chime();                        // every phone (and the host page) chimes
        } else if (this.timerZeroUntil >= 0 && now >= this.timerZeroUntil) {
            this.timerZeroUntil = -1;                 // back to the start button
            this.room.changed();
        }
        if (this.state == stateGuess && this.allGuessedAt >= 0
                && this.room.now() - this.allGuessedAt >= this.delayMs) {
            this.finishGuessing();
            this.room.changed();
        }
    }

    /**
     * Ends the guessing: adds everyone's round points to their scores and shows the reveal.
     */
    private void finishGuessing() {
        this.allGuessedAt = -1;
        this.finishRound();
    }

    /**
     * Adds up the round, then checks whether the rounds limit has been reached.
     * If so, the reveal's button leads to the final scores instead of another round.
     */
    private void finishRound() {
        List<HeadbandsPlayer> players = this.players();
        Scoring.updatePlaces(players);
        this.clearTimer();
        // Add points in "Got it!" order, noting when each player reached their new score.
        // On scoreboards, tied players are then ordered by who got to that score first
        // (in the same round, whoever pressed Got it! first).
        ArrayList<HeadbandsPlayer> inOrder = new ArrayList<>(players);
        inOrder.sort((a, b) -> Long.compare(a.getPlace() > 0 ? a.getPlace() : Long.MAX_VALUE,
                                            b.getPlace() > 0 ? b.getPlace() : Long.MAX_VALUE));
        for (HeadbandsPlayer p : inOrder) {
            if (p.getRoundPoints() > 0) {
                this.scoreCount++;
                p.addPoints(p.getRoundPoints(), this.scoreCount);
            } else {
                p.joinSession(); // no points this round, but they played (session scores)
            }
        }
        this.gameOver = this.maxRounds > 0 && this.round >= this.maxRounds; // the last round
        this.state = stateReveal;
    }

    /**
     * Whether the host's "New theme" button can be used right now: a Themed Game, while
     * images are being found, and at least one other (different) theme was suggested.
     * @return true if there's another theme to switch to.
     */
    boolean canChangeTheme() {
        return !this.otherThemes().isEmpty();
    }

    /**
     * The host's "New theme" button: picks a different suggested theme at random.
     * Images already uploaded were found for the old theme, so they're cleared.
     * Who finds an image for whom stays the same.
     * @return true if the theme changed.
     */
    boolean newTheme() {
        ArrayList<HeadbandsPlayer> others = this.otherThemes();
        if (others.isEmpty()) {
            return false;
        }
        HeadbandsPlayer picked = others.get(this.random.nextInt(others.size()));
        this.winningTheme = picked.getTheme();
        this.themeFrom = picked.getName();
        for (HeadbandsPlayer p : this.players()) {
            p.setImage(null, null);
            p.setUploaded(false);
        }
        this.themeChanges++;
        this.room.changed();
        return true;
    }

    /**
     * Players whose theme is different from the current one (capitals ignored).
     * Empty unless it's a Themed Game in the uploading part.
     * @return the players whose theme could be picked instead.
     */
    private ArrayList<HeadbandsPlayer> otherThemes() {
        ArrayList<HeadbandsPlayer> others = new ArrayList<>();
        if (!this.themed || this.state != stateUpload) {
            return others;
        }
        for (HeadbandsPlayer p : this.players()) {
            if (p.getTheme() != null && !p.getTheme().equalsIgnoreCase(this.winningTheme)) {
                others.add(p);
            }
        }
        return others;
    }

    /**
     * From the reveal screen, starts another round with the same players, or shows the
     * final scores if the rounds limit was reached.
     * @param id the player pressing the button.
     * @return true if a new round started.
     */
    boolean nextRound(String id) {
        if (this.find(id) == null) {
            return false;
        }
        if (this.state != stateReveal) {
            return true; // someone else pressed it a moment earlier: the game already moved on
        }
        if (this.gameOver) {
            this.endGame(); // the rounds limit was reached: show the final scores
        } else {
            this.startRound();
        }
        return true;
    }

    /**
     * From the reveal screen, ends the game for everyone (the phones' "End game" button).
     * Everyone sees the final scores, the same as when a limit is reached.
     * @param id the player pressing the button.
     * @return true if it ended.
     */
    boolean playerEndGame(String id) {
        if (this.find(id) == null) {
            return false;
        }
        if (this.state != stateReveal) {
            return true; // the game already moved on (someone else pressed a button first)
        }
        this.endGame();
        return true;
    }

    /**
     * Ends the current round early (the host's "End round" button), for when someone
     * is stuck or won't respond. Works while themes, uploads, or guesses are going on.
     * Anyone with "Got it!" selected keeps their points. Everyone else gets 0.
     * Goes straight to the reveal.
     * @return true if a round was ended.
     */
    boolean endRound() {
        if (this.state < stateTheme || this.state > stateGuess) {
            return false;
        }
        for (HeadbandsPlayer p : this.players()) {
            if (!p.isGuessDone()) {
                p.setGuessDone(true); // counts as a forfeit
                p.setGotItOrder(0);
            }
        }
        this.endedByHost = true;
        this.finishGuessing();
        this.room.changed();
        return true;
    }

    /// SOMEONE LEAVES (kicked by the host, or the Leave button) =================================
    /**
     * While images are being found, whoever was finding an image for the person leaving
     * takes over their job (see Targets).
     * @param index their place in the list.
     */
    @Override
    public void beforeRemoving(int index) {
        List<HeadbandsPlayer> players = this.players();
        if (this.state == stateUpload && players.size() > 2) {
            Targets.beforeRemoving(players, index);
        }
        // the first guesser is leaving mid-round: pick a new one at random (the same way
        // the first was picked), so everyone still knows whose turn starts
        if (this.state == stateGuess && players.get(index) == this.firstGuesser && players.size() > 1) {
            ArrayList<HeadbandsPlayer> others = new ArrayList<>(players);
            others.remove(index);
            this.firstGuesser = others.get(this.random.nextInt(others.size()));
        }
    }

    /**
     * The round carries on without them:
     * <ul>
     *   <li>if they were the last one everyone was waiting on, the game moves on</li>
     *   <li>if fewer than 2 players are left, it's the same as the host pressing End game</li>
     *   <li>if nobody is left at all, it goes straight back to the lobby</li>
     * </ul>
     * @param index the place they had in the list.
     */
    @Override
    public void afterRemoving(int index) {
        List<HeadbandsPlayer> players = this.players();
        Targets.afterRemoving(players, index); // everyone after them moved up one place
        if (this.state != stateLobby && players.isEmpty()) {
            this.forceLobby(); // nobody left at all: straight back to the lobby
        } else if (this.state != stateLobby && players.size() < minPlayers) {
            // not enough people left to play: same as the host pressing End game
            // (mid-game -> final scores; already on the final scores -> back to the lobby)
            this.hostEndGame();
        } else {
            if (this.state == stateGuess) {
                Scoring.updatePlaces(players); // fewer players, so places and points change
            }
            this.advanceIfReady();
        }
    }

    /// ENDING THE GAME ===================================================================
    /**
     * Ends the game from any point (the host's "End game" button).
     * Everyone sees the final scores and the winner. Scores reset when someone presses
     * "Back to lobby". If it ends while people are guessing, that round is counted first,
     * exactly like the host's End round (Got it! taps keep their points, everyone else
     * forfeits), so nobody loses points they already earned.
     */
    void endGame() {
        if (this.state == stateLobby || this.state == stateFinal) {
            return;
        }
        if (this.state == stateGuess) {
            for (HeadbandsPlayer p : this.players()) {
                if (!p.isGuessDone()) {
                    p.setGuessDone(true); // counts as a forfeit
                    p.setGotItOrder(0);
                }
            }
            this.allGuessedAt = -1;
            this.finishRound();
        }
        this.endedByHost = false;
        this.firstGuesser = null;
        this.allGuessedAt = -1;
        this.gameOver = false;
        this.state = stateFinal;
        this.room.changed();
    }

    /**
     * The host's "End game" button, which always works:
     * <ul>
     *   <li>during a game: shows everyone the final scores</li>
     *   <li>on the final scores: takes everyone back to the lobby</li>
     *   <li>in the lobby: resets it (scores to 0, leftover round data cleared)</li>
     * </ul>
     * If anything goes wrong, it falls back to a plain reset to the lobby, so the host
     * can never get stuck in a game.
     */
    @Override
    public void hostEndGame() {
        try {
            if (this.state == stateLobby || this.state == stateFinal) {
                this.resetToLobby();
            } else {
                this.endGame();
            }
        } catch (RuntimeException e) {
            e.printStackTrace();
            this.forceLobby();
        }
    }

    /**
     * Last-resort reset: back to the lobby with as little as possible that could go wrong.
     */
    private void forceLobby() {
        try {
            this.resetToLobby();
        } catch (RuntimeException e) {
            e.printStackTrace();
            this.state = stateLobby;
            this.round = 0;
            this.room.changed();
        }
    }

    /**
     * From the final scores screen, takes everyone back to the lobby.
     * Everyone stays joined, scores reset to 0, and anyone on the waiting list joins too.
     * @param id the player pressing the button.
     * @return true if everyone went back to the lobby.
     */
    boolean backToLobby(String id) {
        if (this.find(id) == null) {
            return false;
        }
        if (this.state != stateFinal) {
            return true; // someone else pressed it a moment earlier
        }
        this.resetToLobby();
        return true;
    }

    /**
     * Clears the game and goes to the lobby (scores reset, waiting players join).
     */
    private void resetToLobby() {
        this.scoreCount = 0;
        this.maxRounds = 0; // picked again for the next game
        this.turnQuestions = DEFAULT_QUESTIONS;
        this.turnSeconds = 0;
        this.clearTimer();
        for (HeadbandsPlayer p : this.players()) {
            p.resetRound();
            p.resetScore();
        }
        this.room.admitWaiting();
        this.winningTheme = null;
        this.themeFrom = null;
        this.themeChanges = 0;
        this.gameOver = false;
        this.endedByHost = false;
        this.firstGuesser = null;
        this.allGuessedAt = -1;
        this.round = 0;
        this.state = stateLobby;
        this.room.changed();
    }

    /// IMAGES ===================================================================
    /**
     * An image and its format, copied out together so they always match.
     */
    static class ImageData {
        final byte[] bytes;
        final String type;

        ImageData(byte[] bytes, String type) {
            this.bytes = bytes;
            this.type = type;
        }
    }

    /**
     * The image a player is allowed to see (see imageOwner), read in one go so the host
     * pressing New theme at the same moment can't leave it half-changed.
     * @param viewerId the player asking.
     * @param ofIndex index of the player whose image they want.
     * @return the image, or null if not allowed or there isn't one.
     */
    ImageData imageFor(String viewerId, int ofIndex) {
        return this.imageFor(viewerId, ofIndex, false);
    }

    /**
     * Like imageFor, but can give the small copy (for the picture tiles).
     * @param small true for the small copy.
     */
    ImageData imageFor(String viewerId, int ofIndex, boolean small) {
        HeadbandsPlayer owner = this.imageOwner(viewerId, ofIndex);
        if (owner == null || owner.getImage() == null) {
            return null;
        }
        return new ImageData(small ? owner.getThumb() : owner.getImage(), owner.getImageType());
    }

    /**
     * Decides whether a player is allowed to see someone's image.
     * While uploading you can see the image you found for your target.
     * During guessing you can see everyone's image except your own.
     * At the reveal you can see all of them (and so can the TV screen, which isn't a player).
     * @param viewerId the player asking.
     * @param ofIndex index of the player whose image they want.
     * @return the player who owns the image, or null if not allowed.
     */
    HeadbandsPlayer imageOwner(String viewerId, int ofIndex) {
        List<HeadbandsPlayer> players = this.players();
        HeadbandsPlayer viewer = this.find(viewerId);
        if (ofIndex < 0 || ofIndex >= players.size()) {
            return null;
        }
        if (viewer == null) {
            // the TV screen (or anyone who hasn't joined): everyone watches it, so it only
            // gets images at the reveal, when everyone sees them all anyway
            return this.state == stateReveal ? players.get(ofIndex) : null;
        }
        if (this.state == stateUpload) {
            // while uploading you can only see the image you found (for your target)
            HeadbandsPlayer target = players.get(ofIndex);
            return ofIndex == viewer.getTarget() && target.getImage() != null ? target : null;
        }
        if (this.state != stateGuess && this.state != stateReveal) {
            return null;
        }
        HeadbandsPlayer owner = players.get(ofIndex);
        if (owner.getImage() == null) {
            return null;
        }
        if (this.state == stateGuess && owner == viewer) {
            return null; // no peeking at your own
        }
        return owner;
    }

    /// WHAT SCREENS SHOW (see HeadbandsView) =========================================================
    @Override
    public void writeState(StringBuilder json, Player viewer) {
        HeadbandsView.writeState(this, json, (HeadbandsPlayer) viewer);
    }

    @Override
    public void writePlayer(StringBuilder json, Player player, int index, Player viewer) {
        HeadbandsView.writePlayer(this, json, (HeadbandsPlayer) player, index);
    }

    @Override
    public PlayerStatus getStatus(Player player) {
        return HeadbandsView.statusOf(this, (HeadbandsPlayer) player);
    }

    @Override
    public String getHostStatus() {
        if (this.state == stateLobby) {
            return ""; // the player list already shows who's in the lobby
        } else if (this.state == stateFinal) {
            return "Game over - phones show the final scores";
        }
        return "Game in progress - Round " + this.round + (this.maxRounds > 0 ? " of " + this.maxRounds : "");
    }

    /**
     * New theme (only in a Themed Game, while finding images, if another theme was
     * suggested) and End round (only while the game is waiting on players).
     * @return the buttons.
     */
    @Override
    public List<HostButton> getHostButtons() {
        return List.of(
            new HostButton("New theme", HostButton.PURPLE, this::canChangeTheme,
                () -> "Pick a new theme (\"" + this.winningTheme + "\" is the current one)?\n"
                    + "Images already uploaded will be cleared so everyone can find new ones.",
                this::newTheme),
            new HostButton("End round", HostButton.ORANGE, () -> this.state >= stateTheme && this.state <= stateGuess,
                () -> "End this round? Anyone who hasn't pressed Got it! gets 0 points.",
                this::endRound));
    }

    @Override
    public String getEndGameQuestion() {
        if (this.state == stateLobby) {
            return "Reset the lobby? Scores go back to 0 and any leftover game is cleared.";
        } else if (this.state == stateFinal) {
            return "Close the final scores and send everyone back to the lobby?";
        }
        return "End the game? Everyone sees the final scores, then goes back to the lobby.";
    }

    @Override
    public String getEndGameLabel() {
        if (this.state == stateLobby) {
            return "Reset lobby";
        } else if (this.state == stateFinal) {
            return "Back to lobby";
        }
        return "End game";
    }

    /// HELPERS ===================================================================
    /**
     * Whether a player has finished what the current state asks of them.
     * @param p the player.
     * @return true if they're waiting on others.
     */
    boolean isDone(HeadbandsPlayer p) {
        if (this.state == stateTheme) {
            return p.getTheme() != null;
        } else if (this.state == stateUpload) {
            return p.isUploaded();
        } else if (this.state == stateGuess || this.state == stateReveal) {
            return p.isGuessDone();
        }
        return false;
    }

    /**
     * Everyone in the game. The room only ever holds HeadbandsPlayers while this game is
     * being played (it makes them with newPlayer), so the list can be read as one.
     * @return the players, in join order.
     */
    @SuppressWarnings("unchecked")
    List<HeadbandsPlayer> players() {
        return (List<HeadbandsPlayer>) (List<?>) this.room.getPlayers();
    }

    /**
     * Finds a player in the game by their secret id.
     * @param id the id.
     * @return the player, or null.
     */
    private HeadbandsPlayer find(String id) {
        return (HeadbandsPlayer) this.room.find(id);
    }

    /**
     * Checks and returns current state.
     * @return the state's name.
     */
    String getStateName() {
        return switch (this.state) {
            case stateLobby -> "LOBBY";
            case stateTheme -> "THEME";
            case stateUpload -> "UPLOAD";
            case stateGuess -> "GUESS";
            case stateReveal -> "REVEAL";
            default -> "FINAL";
        };
    }

    /**
     * How long until the "round ends in 3..." countdown finishes.
     * @return milliseconds left, or -1 if there's no countdown.
     */
    long countdownLeft() {
        if (this.state != stateGuess || this.allGuessedAt < 0) {
            return -1;
        }
        return Math.max(0, this.delayMs - (this.room.now() - this.allGuessedAt));
    }

    /// SETTERS & GETTERS ===================================================================
    int getState() {return this.state;}
    int getRound() {return this.round;}
    String getImageKey() {return this.imageKey;}
    String getWinningTheme() {return this.winningTheme;}
    String getThemeFrom() {return this.themeFrom;}
    int getThemeChanges() {return this.themeChanges;}
    boolean isThemed() {return this.themed;}
    int getMaxRounds() {return this.maxRounds;}
    int getTurnQuestions() {return this.turnQuestions;}
    int getTurnSeconds() {return this.turnSeconds;}
    boolean isGameOver() {return this.gameOver;}
    boolean isEndedByHost() {return this.endedByHost;}
    HeadbandsPlayer getFirstGuesser() {return this.firstGuesser;}
    Room room() {return this.room;}
    ArrayList<HeadbandsPlayer> getPlayers() {return new ArrayList<>(this.players());}
    @SuppressWarnings("unchecked")
    ArrayList<HeadbandsPlayer> getWaiting() {return new ArrayList<>((List<HeadbandsPlayer>) (List<?>) this.room.getWaiting());}
    HeadbandsPlayer getPlayer(String id) {return this.find(id);}
    void setGuessDelay(long ms) {this.delayMs = ms;} // for tests
}
