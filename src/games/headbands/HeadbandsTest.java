// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package games.headbands;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Random;
import platform.Room;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for Headbands, through the platform's Room (which handles joining, kicking and
 * leaving). Each test plays part of a game and checks the rules were followed.
 */
class HeadbandsTest {

    /// Makes a game with no 3-second wait at the end of guessing, so tests run instantly
    private static HeadbandsGame newGame(Random random) {
        HeadbandsGame game = newGameWithDelay(random);
        game.setGuessDelay(0);
        return game;
    }

    /// Makes a game in a room that doesn't save high scores, with the real 3-second wait
    private static HeadbandsGame newGameWithDelay(Random random) {
        HeadbandsGame game = new HeadbandsGame(random);
        new Room("TEST").setGame(game);
        return game;
    }

    /// Joins three players and plays up to the guessing state.
    /// Returns the ids in join order.
    private static String[] playToGuess(HeadbandsGame game) {
        String[] ids = {game.room().join("A"), game.room().join("B"), game.room().join("C")};
        game.start(ids[0]);
        game.submitTheme(ids[0], "Animals");
        game.submitTheme(ids[1], "Foods");
        game.submitTheme(ids[2], "Cars"); // a theme is picked at random
        for (String id : ids) {
            game.upload(id, new byte[]{1, 2, 3}, "image/png");
        }
        return ids;
    }

    /// Can't start with 1 player, can with 2
    @org.junit.jupiter.api.Test
    void testJoinAndStart() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        assertFalse(game.start(a));
        game.room().join("B");
        assertTrue(game.start(a));
        assertEquals(HeadbandsGame.stateTheme, game.getState());
    }

    /// Someone joins during guessing: they wait, and aren't part of the current game
    /// When the host ends the game, they move into the lobby with everyone
    @org.junit.jupiter.api.Test
    void testJoinMidGame() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        String late = game.room().join("Late");
        assertNotNull(late);
        assertEquals(3, game.getPlayers().size());
        assertEquals(1, game.getWaiting().size());
        assertNull(game.getPlayer(late));        // not in this game
        assertFalse(game.guess(late, true));     // can't play yet

        game.endGame();
        game.backToLobby(ids[0]);
        assertEquals(4, game.getPlayers().size());
        assertEquals(0, game.getWaiting().size());
        assertNotNull(game.getPlayer(late));
        assertTrue(game.start(ids[0]));
    }

    /// Themed Game: once everyone has a theme, one is picked at random (no voting)
    /// Runs many games to check every suggestion can be picked, and shows who it's from
    @org.junit.jupiter.api.Test
    void testRandomTheme() {
        HashSet<String> picked = new HashSet<>();
        Random random = new Random(7);
        for (int run = 0; run < 60; run++) {
            HeadbandsGame game = newGame(random);
            String a = game.room().join("A");
            String b = game.room().join("B");
            String c = game.room().join("C");
            game.start(a, true);
            game.submitTheme(a, "Animals");
            game.submitTheme(b, "Foods");
            assertEquals(HeadbandsGame.stateTheme, game.getState()); // still waiting on C
            game.submitTheme(c, "Cars");
            assertEquals(HeadbandsGame.stateUpload, game.getState()); // straight to images
            assertValidTargets(game);
            picked.add(game.getWinningTheme());
        }
        assertEquals(3, picked.size()); // every theme came up
    }

    /// No Theme Game: Start goes straight to finding images, with no theme anywhere,
    /// and the next round skips themes too
    @org.junit.jupiter.api.Test
    void testNoThemeGame() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        assertTrue(game.start(a, false));
        assertFalse(game.isThemed());
        assertEquals(HeadbandsGame.stateUpload, game.getState());
        assertNull(game.getWinningTheme());
        assertValidTargets(game);
        assertTrue(game.room().stateJson(a).contains("\"themed\":false"));
        assertFalse(game.canChangeTheme());
        assertFalse(game.newTheme());

        game.upload(a, new byte[]{1}, "image/png");
        game.upload(b, new byte[]{1}, "image/png");
        game.guess(a, true);
        game.guess(b, false);
        game.nextRound(a);
        assertEquals(HeadbandsGame.stateUpload, game.getState()); // still no themes
    }

    /// A second "John" is blocked, including different capitals and extra spaces
    /// Names on the waiting list count too
    @org.junit.jupiter.api.Test
    void testDuplicateNames() {
        HeadbandsGame game = newGame(new Random());
        assertNotNull(game.room().join("John"));
        assertNull(game.room().join("John"));
        assertNull(game.room().join("JOHN"));
        assertNull(game.room().join("  john  "));
        assertTrue(game.room().isNameTaken("john"));
        assertNotNull(game.room().join("John B"));
        assertEquals(2, game.getPlayers().size());

        String c = game.room().join("C");
        game.room().join("D");
        game.start(c);
        game.submitTheme(c, "X");
        game.submitTheme(game.getPlayers().get(0).getId(), "Y");
        game.submitTheme(game.getPlayers().get(1).getId(), "Z");
        game.submitTheme(game.getPlayers().get(3).getId(), "W");
        assertEquals(HeadbandsGame.stateUpload, game.getState());
        assertNotNull(game.room().join("Waiter"));   // goes on the waiting list
        assertNull(game.room().join("waiter"));      // taken by someone waiting
    }

    /// A player's phone goes offline (closed tab). Typing the same name gets their spot back
    /// with their score, once their old connection is offline (5 seconds)
    @org.junit.jupiter.api.Test
    void testRejoin() {
        HeadbandsGame game = newGame(new Random());
        long[] now = {0};
        game.room().setClock(() -> now[0]);
        String[] ids = playToGuess(game);
        game.guess(ids[0], true);
        game.guess(ids[1], false);
        game.guess(ids[2], false);                 // A has 2 points
        assertNull(game.room().join("a"));                // A is still online: name taken
        now[0] = 3000;                             // A's phone asleep for 3 s
        game.room().stateJson(ids[1]);
        game.room().stateJson(ids[2]);                    // B and C are still there
        assertNull(game.room().join("A"));                // A still counts as online: name taken
        now[0] = 10_000;                           // A has been offline for over 5 seconds
        game.room().stateJson(ids[1]);
        game.room().stateJson(ids[2]);
        assertEquals(ids[0], game.room().join("A"));      // A comes back as themselves
        assertEquals(2, game.getPlayer(ids[0]).getTotalScore());
        assertEquals(3, game.getPlayers().size()); // no duplicate
        assertNull(game.room().join("B"));                // B is online: still taken
    }

    /// Rounds limit: after the last round's reveal, the button leads to the final scores
    @org.junit.jupiter.api.Test
    void testRoundsLimit() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        assertTrue(game.start(a, false, -1, "questions", 2)); // No Theme Game, 2 rounds
        for (int round = 1; round <= 2; round++) {
            game.upload(a, new byte[]{1}, "image/png");
            game.upload(b, new byte[]{1}, "image/png");
            game.guess(a, false);
            game.guess(b, false);
            assertEquals(round == 2, game.isGameOver());
            game.nextRound(a);
        }
        assertEquals(HeadbandsGame.stateFinal, game.getState());
        game.backToLobby(a);
        assertEquals(0, game.getMaxRounds());          // limits reset for the next game
    }

    /// The host's End game works at every stage:
    /// mid-game -> final scores, final scores -> lobby, lobby -> fresh lobby
    @org.junit.jupiter.api.Test
    void testHostEndGameAlwaysWorks() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        game.guess(ids[0], true);
        game.guess(ids[1], false);
        game.guess(ids[2], false);
        game.nextRound(ids[0]);                              // round 2, typing themes
        game.hostEndGame();
        assertEquals(HeadbandsGame.stateFinal, game.getState());
        game.hostEndGame();                                  // nobody pressed Back to lobby
        assertEquals(HeadbandsGame.stateLobby, game.getState());
        assertEquals(0, game.getPlayer(ids[0]).getTotalScore());
        game.hostEndGame();                                  // in the lobby: just a reset
        assertEquals(HeadbandsGame.stateLobby, game.getState());
        assertEquals(3, game.getPlayers().size());
        assertTrue(game.start(ids[0]));                      // and a new game can start
    }

    /// Forfeits are remembered in the order they were tapped (for the Got it order list);
    /// a repeated forfeit keeps its place, and switching to Got it! clears it
    @org.junit.jupiter.api.Test
    void testForfeitOrder() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);                  // 3 players
        assertTrue(game.setGuess(ids[1], "forfeit"));
        assertTrue(game.setGuess(ids[0], "got"));            // got it after a forfeit
        long first = game.getPlayer(ids[1]).getForfeitOrder();
        assertTrue(first > 0);
        assertEquals(0, game.getPlayer(ids[0]).getForfeitOrder());
        assertEquals(1, game.getPlayer(ids[0]).getPlace());  // still 1st: forfeits don't take places
        assertTrue(game.setGuess(ids[1], "forfeit"));        // repeated: same place in the list
        assertEquals(first, game.getPlayer(ids[1]).getForfeitOrder());
        assertTrue(game.setGuess(ids[1], "got"));            // switched: no longer a forfeit
        assertEquals(0, game.getPlayer(ids[1]).getForfeitOrder());
        assertEquals(2, game.getPlayer(ids[1]).getPlace());
    }

    /// A message sent twice (bad connection, phone retries) changes nothing the second time:
    /// Got it! keeps its place, and a repeated join returns the same player
    @org.junit.jupiter.api.Test
    void testRepeatedMessagesAreSafe() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        assertTrue(game.setGuess(ids[0], "got"));
        assertTrue(game.setGuess(ids[1], "got"));
        assertTrue(game.setGuess(ids[0], "got"));        // repeated: still 1st, not undone
        assertEquals(1, game.getPlayer(ids[0]).getPlace());
        assertEquals(2, game.getPlayer(ids[1]).getPlace());
        assertTrue(game.setGuess(ids[1], "none"));       // un-select
        assertFalse(game.getPlayer(ids[1]).isGuessDone());
        assertFalse(game.setGuess(ids[1], "maybe"));      // nonsense is refused

        HeadbandsGame lobby = newGame(new Random());
        String first = lobby.room().join("Tyler", "key123");
        String again = lobby.room().join("Tyler", "key123");    // same join, sent again
        assertEquals(first, again);
        assertEquals(1, lobby.getPlayers().size());
        assertNull(lobby.room().join("Tyler", "otherkey"));      // a different phone: name taken
    }

    /// Hidden characters in names and themes become spaces, so a name can't split
    /// across lines of highscores.txt
    @org.junit.jupiter.api.Test
    void testHiddenCharacters() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("Ty\nler = won:9");
        assertEquals("Ty ler = won:9", game.getPlayer(a).getName());
        assertNull(game.room().join("\t\n "));                   // only hidden characters: blank
        String b = game.room().join("Sam");
        game.start(a);
        game.submitTheme(b, "Foods\r\n\r\nCars");
        assertEquals("Foods Cars", game.getPlayer(b).getTheme());
    }

    /// A player leaves on their own mid-round: the game carries on without them,
    /// and their phone isn't told "the host removed you"
    @org.junit.jupiter.api.Test
    void testLeave() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        game.guess(ids[0], true);
        game.guess(ids[1], false);
        assertTrue(game.room().leave(ids[2]));                 // C was the last one guessing
        assertEquals(HeadbandsGame.stateReveal, game.getState());
        assertEquals(2, game.getPlayers().size());
        assertTrue(game.room().stateJson(ids[2]).contains("\"kicked\":false"));
        assertFalse(game.room().leave(ids[2]));                // already gone
    }

    /// Leaving (or being kicked) with 2 players, at every stage, by either player:
    /// never crashes, and does what End game would (final scores, or lobby if already there)
    @org.junit.jupiter.api.Test
    void testDownToOnePlayerEverywhere() {
        String[] stages = {"THEME", "UPLOAD", "UPLOAD_ONE", "GUESS", "REVEAL", "FINAL"};
        for (String stage : stages) {
            for (int who = 0; who < 2; who++) {
                for (boolean kick : new boolean[]{false, true}) {
                    HeadbandsGame g = newGame(new Random(who));
                    String x = g.room().join("A");
                    String y = g.room().join("B");
                    g.start(x, true);
                    if (!stage.equals("THEME")) {
                        g.submitTheme(x, "T1");
                        g.submitTheme(y, "T2");
                    }
                    if (!stage.startsWith("UPLOAD") && !stage.equals("THEME") || stage.equals("UPLOAD_ONE")) {
                        g.upload(x, new byte[]{1}, "image/png");
                    }
                    if (stage.equals("GUESS") || stage.equals("REVEAL") || stage.equals("FINAL")) {
                        g.upload(y, new byte[]{1}, "image/png");
                    }
                    if (stage.equals("REVEAL") || stage.equals("FINAL")) {
                        g.guess(x, true);
                        g.guess(y, false);
                    }
                    if (stage.equals("FINAL")) {
                        g.endGame();
                    }
                    String gone = who == 0 ? x : y;
                    String stays = who == 0 ? y : x;
                    if (kick) {
                        g.room().kick(gone);
                    } else {
                        g.room().leave(gone);
                    }
                    g.room().stateJson(stays);                    // used to crash here
                    g.room().hostList();
                    int expected = stage.equals("FINAL") ? HeadbandsGame.stateLobby : HeadbandsGame.stateFinal;
                    assertEquals(expected, g.getState());
                }
            }
        }
    }

    /// Everyone leaves: the game goes straight to the lobby (from any stage), and anyone
    /// on the waiting list ends up in the lobby, ready for a new game
    @org.junit.jupiter.api.Test
    void testNobodyLeft() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        String late = game.room().join("Late");                   // on the waiting list
        game.room().kick(ids[0]);                                 // 2 left: game carries on
        assertEquals(HeadbandsGame.stateGuess, game.getState());
        game.room().leave(ids[1]);                                // 1 left: final scores
        assertEquals(HeadbandsGame.stateFinal, game.getState());
        game.room().leave(ids[2]);                                // nobody left: lobby
        assertEquals(HeadbandsGame.stateLobby, game.getState());
        assertEquals(1, game.getPlayers().size());         // Late came in from the waiting list
        assertNotNull(game.getPlayer(late));
        game.room().leave(late);                                  // empty lobby is fine
        assertEquals(HeadbandsGame.stateLobby, game.getState());
        assertEquals(0, game.getPlayers().size());
    }

    /// Tied scores remember who got there first: A reaches 2 in round 1, B reaches 2 in
    /// round 2, so A ranks above B. Within one round, whoever pressed Got it! first is first.
    @org.junit.jupiter.api.Test
    void testWhoReachedScoreFirst() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        String c = game.room().join("C");
        game.start(a, false);
        String[] ids = {a, b, c};
        for (String id : ids) {
            game.upload(id, new byte[]{1}, "image/png");
        }
        game.guess(a, true);   // A +2
        game.guess(c, true);   // C +1
        game.guess(b, false);
        game.nextRound(a);
        for (String id : ids) {
            game.upload(id, new byte[]{1}, "image/png");
        }
        game.guess(b, true);   // B +2 -> ties A on 2, but later
        game.guess(c, true);   // C +1 -> 2, also tied, and after B in this round
        game.guess(a, false);
        HeadbandsPlayer pa = game.getPlayer(a);
        HeadbandsPlayer pb = game.getPlayer(b);
        HeadbandsPlayer pc = game.getPlayer(c);
        assertEquals(2, pa.getTotalScore());
        assertEquals(2, pb.getTotalScore());
        assertEquals(2, pc.getTotalScore());
        assertTrue(pa.getReachedAt() < pb.getReachedAt()); // A got to 2 first (round 1)
        assertTrue(pb.getReachedAt() < pc.getReachedAt()); // B pressed Got it! before C in round 2
    }

    /// Lots of players can join (no maximum)
    @org.junit.jupiter.api.Test
    void testNoMaximum() {
        HeadbandsGame game = newGame(new Random());
        for (int i = 0; i < 50; i++) {
            assertNotNull(game.room().join("P" + i));
        }
        assertEquals(50, game.getPlayers().size());
    }

    /// Runs the assignment many times on 5 players
    /// Checks nobody is their own target and everyone gets exactly one image
    @org.junit.jupiter.api.Test
    void testAssignmentNeverSelf() {
        HeadbandsGame game = newGame(new Random(1));
        for (int i = 0; i < 5; i++) {
            game.room().join("P" + i);
        }
        for (int run = 0; run < 200; run++) {
            game.assignTargets();
            ArrayList<HeadbandsPlayer> players = game.getPlayers();
            HashSet<Integer> targets = new HashSet<>();
            for (int i = 0; i < players.size(); i++) {
                assertNotEquals(i, players.get(i).getTarget());
                targets.add(players.get(i).getTarget());
            }
            assertEquals(players.size(), targets.size());
        }
    }

    /// Host's New theme button: picks a different theme, clears uploaded images,
    /// keeps who-finds-for-whom, and isn't available once everyone has the same theme
    @org.junit.jupiter.api.Test
    void testNewTheme() {
        HeadbandsGame game = newGame(new Random(5));
        String[] ids = playToUpload(game, 3);
        String before = game.getWinningTheme();
        int targetA = game.getPlayer(ids[0]).getTarget();
        game.upload(ids[0], new byte[]{1}, "image/png");
        assertTrue(game.canChangeTheme());

        assertTrue(game.newTheme());
        assertNotEquals(before, game.getWinningTheme());
        assertFalse(game.getPlayer(ids[0]).isUploaded());               // upload cleared
        assertNull(game.getPlayers().get(targetA).getImage());
        assertEquals(targetA, game.getPlayer(ids[0]).getTarget());     // same target
        assertTrue(game.room().stateJson(ids[0]).contains("\"themeChanges\":1"));

        // everyone suggested the same theme: nothing to switch to
        HeadbandsGame same = newGame(new Random());
        String x = same.room().join("X");
        String y = same.room().join("Y");
        same.start(x, true);
        same.submitTheme(x, "Animals");
        same.submitTheme(y, "animals");
        assertFalse(same.canChangeTheme());
        assertFalse(same.newTheme());
    }

    /// B guesses first, C second, A gives up
    /// With 3 players: first gets 2, second gets 1, giving up gets 0
    /// Checks the game moves to REVEAL
    @org.junit.jupiter.api.Test
    void testScoring() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        assertEquals(HeadbandsGame.stateGuess, game.getState());

        game.guess(ids[1], true);
        game.guess(ids[2], true);
        game.guess(ids[0], false);

        assertEquals(0, game.getPlayer(ids[0]).getTotalScore());
        assertEquals(2, game.getPlayer(ids[1]).getTotalScore());
        assertEquals(1, game.getPlayer(ids[2]).getTotalScore());
        assertEquals(HeadbandsGame.stateReveal, game.getState());

        assertTrue(game.nextRound(ids[0]));
        assertEquals(HeadbandsGame.stateTheme, game.getState());
        assertEquals(2, game.getPlayer(ids[1]).getTotalScore()); // kept between rounds
    }

    /// Toggles: tapping again un-selects, tapping the other button switches
    /// Who got it first goes by when Got it! was last selected
    /// Points are only added to scores when the round ends
    @org.junit.jupiter.api.Test
    void testToggleButtons() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        HeadbandsPlayer a = game.getPlayer(ids[0]);
        HeadbandsPlayer b = game.getPlayer(ids[1]);
        HeadbandsPlayer c = game.getPlayer(ids[2]);

        game.guess(ids[0], true);           // A got it (1st)
        game.guess(ids[1], true);           // B got it (2nd)
        assertEquals(1, a.getPlace());
        assertEquals(2, b.getPlace());
        assertEquals(0, a.getTotalScore()); // not added until the round ends

        game.guess(ids[0], true);           // A taps again by accident: un-selected
        assertFalse(a.isGuessDone());
        assertEquals(1, b.getPlace());      // B moves up to 1st

        game.guess(ids[0], true);           // A selects again: now behind B
        assertEquals(2, a.getPlace());

        game.guess(ids[2], false);          // C forfeits...
        assertEquals(HeadbandsGame.stateReveal, game.getState()); // everyone has a button selected
        assertEquals(2, b.getTotalScore());
        assertEquals(1, a.getTotalScore());
        assertEquals(0, c.getTotalScore());
    }

    /// Changing your mind: Forfeit -> Got it!, and Got it! -> Forfeit
    /// Round doesn't end while someone has nothing selected
    @org.junit.jupiter.api.Test
    void testToggleSwitching() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        game.guess(ids[0], false);          // A forfeits
        game.guess(ids[0], true);           // ...then switches to Got it!
        assertTrue(game.getPlayer(ids[0]).hasGotIt());
        game.guess(ids[1], true);
        game.guess(ids[1], false);          // B switches to Forfeit
        assertEquals(0, game.getPlayer(ids[1]).getPlace());
        assertEquals(HeadbandsGame.stateGuess, game.getState()); // C hasn't picked yet
        game.guess(ids[2], true);
        assertEquals(HeadbandsGame.stateReveal, game.getState());
        assertEquals(2, game.getPlayer(ids[0]).getTotalScore());
        assertEquals(0, game.getPlayer(ids[1]).getTotalScore());
        assertEquals(1, game.getPlayer(ids[2]).getTotalScore());
    }

    /// With the real 3-second wait: after everyone taps, the round waits
    /// Changing your mind during the wait cancels it; it only ends after 3 quiet seconds
    @org.junit.jupiter.api.Test
    void testCountdown() {
        HeadbandsGame game = newGameWithDelay(new Random());
        long[] now = {0};
        game.room().setClock(() -> now[0]);
        String[] ids = playToGuess(game);
        for (String id : ids) {
            game.guess(id, true);
        }
        assertEquals(HeadbandsGame.stateGuess, game.getState());   // waiting
        assertTrue(game.room().stateJson(ids[0]).contains("\"endsIn\":3000"));

        now[0] = 2000;
        game.guess(ids[2], true);                              // C un-selects: countdown stops
        game.tick();
        assertFalse(game.room().stateJson(ids[0]).contains("endsIn"));
        game.guess(ids[2], false);                             // C forfeits: countdown restarts
        now[0] = 4500;
        game.tick();
        assertEquals(HeadbandsGame.stateGuess, game.getState());   // only 2.5 s since restart
        now[0] = 5000;
        game.tick();
        assertEquals(HeadbandsGame.stateReveal, game.getState());
        assertEquals(2, game.getPlayer(ids[0]).getTotalScore());
    }

    /// All 3 players get it: last place gets 0
    @org.junit.jupiter.api.Test
    void testLastPlaceGetsZero() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        game.guess(ids[0], true);
        game.guess(ids[1], true);
        game.guess(ids[2], true);
        assertEquals(2, game.getPlayer(ids[0]).getTotalScore());
        assertEquals(1, game.getPlayer(ids[1]).getTotalScore());
        assertEquals(0, game.getPlayer(ids[2]).getTotalScore());
    }

    /// 2 players are typing themes when a third joins
    /// The round hasn't really started, so they join straight away and suggest a theme too
    @org.junit.jupiter.api.Test
    void testJoinWhileTypingThemes() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        game.start(a);
        String late = game.room().join("Late");
        assertNotNull(game.getPlayer(late));
        assertEquals(3, game.getPlayers().size());

        game.submitTheme(a, "Animals");
        game.submitTheme(b, "Foods");
        assertEquals(HeadbandsGame.stateTheme, game.getState()); // still waiting on Late's theme
        assertTrue(game.submitTheme(late, "Cars"));
        assertEquals(HeadbandsGame.stateUpload, game.getState());
    }

    /// Your example: someone joins during guessing and goes on the waiting list
    /// The round ends, and when the next round starts they're in from the theme screen:
    /// they suggest a theme like everyone else
    @org.junit.jupiter.api.Test
    void testJoinDuringGuessingWaitsForNextRound() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        String late = game.room().join("Late");
        assertNull(game.getPlayer(late));
        assertEquals(1, game.getWaiting().size());

        for (String id : ids) {
            game.guess(id, true);
        }
        assertNull(game.getPlayer(late)); // still waiting at the reveal

        game.nextRound(ids[0]);
        assertEquals(HeadbandsGame.stateTheme, game.getState());
        assertEquals(4, game.getPlayers().size());
        assertEquals(0, game.getWaiting().size());
        assertTrue(game.submitTheme(late, "Cars"));
        game.submitTheme(ids[0], "X");
        game.submitTheme(ids[1], "Y");
        game.submitTheme(ids[2], "Z");
        assertEquals(HeadbandsGame.stateUpload, game.getState());
        assertEquals(4, game.getPlayers().size());
    }

    /// Host presses End round during guessing after one player got it
    /// That player keeps their points, the two who hadn't pressed anything get 0
    @org.junit.jupiter.api.Test
    void testEndRoundDuringGuessing() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        game.guess(ids[0], true);
        assertTrue(game.endRound());
        assertEquals(HeadbandsGame.stateReveal, game.getState());
        assertEquals(2, game.getPlayer(ids[0]).getTotalScore());
        assertEquals(0, game.getPlayer(ids[1]).getTotalScore());
        assertEquals(0, game.getPlayer(ids[2]).getTotalScore());
        assertFalse(game.endRound());    // nothing to end at the reveal
        assertTrue(game.nextRound(ids[1]));
        assertEquals(2, game.getPlayer(ids[0]).getTotalScore()); // kept
    }

    /// Host presses End round while one player won't type a theme
    /// Round goes to the reveal, nobody scores, and the next round can start
    @org.junit.jupiter.api.Test
    void testEndRoundDuringThemes() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        game.room().join("C");
        game.start(a);
        game.submitTheme(a, "X");
        game.submitTheme(b, "Y"); // C never types one
        assertTrue(game.endRound());
        assertEquals(HeadbandsGame.stateReveal, game.getState());
        for (HeadbandsPlayer p : game.getPlayers()) {
            assertEquals(0, p.getTotalScore());
        }
        assertTrue(game.nextRound(a));
        assertEquals(HeadbandsGame.stateTheme, game.getState());
    }

    /// Checks every player has a target that isn't themselves, and nobody gets two images
    private static void assertValidTargets(HeadbandsGame game) {
        ArrayList<HeadbandsPlayer> players = game.getPlayers();
        HashSet<Integer> targets = new HashSet<>();
        for (int i = 0; i < players.size(); i++) {
            int t = players.get(i).getTarget();
            assertTrue(t >= 0 && t < players.size());
            assertNotEquals(i, t);
            targets.add(t);
        }
        assertEquals(players.size(), targets.size());
    }

    /// Joins n players (named P0, P1...) and plays up to the upload state
    private static String[] playToUpload(HeadbandsGame game, int n) {
        String[] ids = new String[n];
        for (int i = 0; i < n; i++) {
            ids[i] = game.room().join("P" + i);
        }
        game.start(ids[0]);
        for (int i = 0; i < n; i++) {
            game.submitTheme(ids[i], "T" + i);
        }
        return ids;
    }

    /// Host list shows the phase and who's done
    @org.junit.jupiter.api.Test
    void testHostListStatus() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        game.start(a);
        game.submitTheme(a, "X");
        assertEquals("Theme phase - done", game.room().hostList().get(0)[2]);
        assertEquals("Theme phase", game.room().hostList().get(1)[2]);
        game.submitTheme(b, "Y");
        assertEquals("Finding image", game.room().hostList().get(0)[2]);
        game.room().join("Late");
        game.upload(a, new byte[]{1}, "image/png");
        assertEquals("Finding image - done", game.room().hostList().get(0)[2]);
        assertEquals("Wait list", game.room().hostList().get(2)[2]);
    }

    /// 3 players typing themes, C hasn't. Kicking C picks a theme and moves the game on
    @org.junit.jupiter.api.Test
    void testKickDuringThemes() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        String c = game.room().join("C");
        game.start(a);
        game.submitTheme(a, "X");
        game.submitTheme(b, "Y");
        assertTrue(game.room().kick(c));
        assertEquals(HeadbandsGame.stateUpload, game.getState());
        assertTrue(game.getWinningTheme().equals("X") || game.getWinningTheme().equals("Y"));
        assertValidTargets(game);
        assertTrue(game.room().stateJson(c).contains("\"kicked\":true"));
    }

    /// Kicking during uploading, tried many times with different players and targets:
    /// everyone left must still have a valid target, and the round must be finishable
    @org.junit.jupiter.api.Test
    void testKickDuringUpload() {
        Random random = new Random(11);
        for (int run = 0; run < 100; run++) {
            HeadbandsGame game = newGame(random);
            int n = 3 + random.nextInt(4);
            String[] ids = playToUpload(game, n);
            assertEquals(HeadbandsGame.stateUpload, game.getState());
            for (int i = 0; i < n; i++) {
                if (random.nextBoolean()) {
                    game.upload(ids[i], new byte[]{1}, "image/png");
                }
            }
            if (game.getState() != HeadbandsGame.stateUpload) {
                continue; // everyone happened to upload
            }
            int victim = random.nextInt(n);
            game.room().kick(ids[victim]);
            assertValidTargets(game);
            // anyone marked uploaded must have given their target an image
            for (HeadbandsPlayer p : game.getPlayers()) {
                if (p.isUploaded() && game.getState() == HeadbandsGame.stateUpload) {
                    assertNotNull(game.getPlayers().get(p.getTarget()).getImage());
                }
            }
            for (HeadbandsPlayer p : game.getPlayers()) {
                if (!p.isUploaded()) {
                    game.upload(p.getId(), new byte[]{1}, "image/png");
                }
            }
            assertEquals(HeadbandsGame.stateGuess, game.getState());
            for (HeadbandsPlayer p : game.getPlayers()) {
                assertNotNull(p.getImage()); // everyone has something to guess
            }
        }
    }

    /// The awkward case: A and B were finding images for each other, then B is kicked.
    /// A must not end up finding their own image
    @org.junit.jupiter.api.Test
    void testKickBreaksSwap() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToUpload(game, 4);
        ArrayList<HeadbandsPlayer> p = game.getPlayers();
        p.get(0).setTarget(1);
        p.get(1).setTarget(0);
        p.get(2).setTarget(3);
        p.get(3).setTarget(2);
        game.room().kick(ids[1]);
        assertValidTargets(game);
    }

    /// Kicking someone who already pressed Got it! during guessing keeps the game going
    /// Kicking down to 1 player sends everyone back to the lobby
    @org.junit.jupiter.api.Test
    void testKickDuringGuessAndDownToOne() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        game.guess(ids[0], true);
        game.guess(ids[1], true);
        game.room().kick(ids[2]); // last one guessing: round ends
        assertEquals(HeadbandsGame.stateReveal, game.getState());
        game.room().kick(ids[1]); // only 1 left: final scores
        assertEquals(HeadbandsGame.stateFinal, game.getState());
        assertEquals(1, game.getPlayers().size());
    }

    /// Kicking someone on the waiting list
    @org.junit.jupiter.api.Test
    void testKickWaiting() {
        HeadbandsGame game = newGame(new Random());
        playToGuess(game);
        String late = game.room().join("Late");
        assertTrue(game.room().kick(late));
        assertEquals(0, game.getWaiting().size());
        assertFalse(game.room().kick(late)); // already gone
    }

    /// Host ends the game in the middle of guessing after someone scored
    /// Everyone is back in the lobby, still joined, with scores at 0
    /// A new player can join, and a new game can start
    @org.junit.jupiter.api.Test
    void testEndGame() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        game.guess(ids[0], true);
        game.guess(ids[1], false);
        game.guess(ids[2], false);
        assertEquals(2, game.getPlayer(ids[0]).getTotalScore());

        game.endGame();
        assertEquals(HeadbandsGame.stateFinal, game.getState());     // final scores first
        assertEquals(2, game.getPlayer(ids[0]).getTotalScore());  // still there to show
        assertTrue(game.backToLobby(ids[2]));
        assertEquals(HeadbandsGame.stateLobby, game.getState());
        assertEquals(3, game.getPlayers().size());
        assertEquals(0, game.getPlayer(ids[0]).getTotalScore());
        assertNull(game.getPlayer(ids[0]).getTheme());

        assertNotNull(game.room().join("D"));
        assertTrue(game.start(ids[1]));
        assertEquals(HeadbandsGame.stateTheme, game.getState());
        assertEquals(1, game.getRound());
    }

    /// When guessing starts, one of the players is picked to guess first
    /// Starting a new round clears it until the next guessing phase
    @org.junit.jupiter.api.Test
    void testFirstGuesser() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        HeadbandsPlayer first = game.getFirstGuesser();
        assertNotNull(first);
        assertTrue(game.getPlayers().contains(first));
        int index = game.getPlayers().indexOf(first);
        assertTrue(game.room().stateJson(ids[0]).contains("\"firstGuesser\":" + index));

        for (String id : ids) {
            game.guess(id, false);
        }
        game.nextRound(ids[0]);
        assertNull(game.getFirstGuesser());
    }

    /// While uploading, you can see the image you found, but nobody else's
    @org.junit.jupiter.api.Test
    void testUploaderPreview() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToUpload(game, 3);
        HeadbandsPlayer a = game.getPlayer(ids[0]);
        int target = a.getTarget();
        assertNull(game.imageOwner(ids[0], target));   // nothing uploaded yet
        game.upload(ids[0], new byte[]{1}, "image/png");
        assertNotNull(game.imageOwner(ids[0], target));
        for (int i = 0; i < 3; i++) {
            if (i != target) {
                assertNull(game.imageOwner(ids[0], i));
            }
        }
    }

    /// Host list says "(offline)" when a phone stops checking in for 5 seconds
    @org.junit.jupiter.api.Test
    void testOffline() {
        HeadbandsGame game = newGame(new Random());
        long[] now = {1000};
        game.room().setClock(() -> now[0]);
        String a = game.room().join("A");
        game.room().join("B");
        now[0] = 5000;
        game.room().stateJson(a);                 // A's phone checks in, B's doesn't
        now[0] = 8000;
        assertEquals("In lobby", game.room().hostList().get(0)[2]);
        assertEquals("In lobby (offline)", game.room().hostList().get(1)[2]);
    }

    /// The reveal says who found each image (and it's hidden during guessing)
    @org.junit.jupiter.api.Test
    void testFoundBy() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        assertFalse(game.room().stateJson(ids[0]).contains("foundBy"));
        for (String id : ids) {
            game.guess(id, false);
        }
        HeadbandsPlayer a = game.getPlayer(ids[0]);
        String target = game.getPlayers().get(a.getTarget()).getName();
        assertTrue(game.room().stateJson(ids[0]).contains("{\"name\":\"" + target + "\""));
        assertTrue(game.room().stateJson(ids[0]).contains("\"foundBy\":\"A\""));
    }

    /// While guessing, a player can see everyone's image except their own
    /// At the reveal they can see their own
    @org.junit.jupiter.api.Test
    void testImagePrivacy() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);

        assertNull(game.imageOwner(ids[0], 0));
        assertNotNull(game.imageOwner(ids[0], 1));
        assertNotNull(game.imageOwner(ids[0], 2));

        for (String id : ids) {
            game.guess(id, false);
        }
        assertNotNull(game.imageOwner(ids[0], 0));
    }

    /// The TV screen (not a player) sees no images while guessing (everyone can see the TV),
    /// and every image at the reveal
    @org.junit.jupiter.api.Test
    void testTvSeesImagesOnlyAtReveal() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        for (int i = 0; i < 3; i++) {
            assertNull(game.imageOwner("", i));
            assertNull(game.imageOwner(null, i));
        }
        for (String id : ids) {
            game.guess(id, false);
        }
        for (int i = 0; i < 3; i++) {
            assertNotNull(game.imageOwner("", i));
        }
        assertNull(game.imageOwner("", 3)); // nobody there
    }

    /// The host ending the game mid-guess counts that round first (like End round), so
    /// Got it! points aren't lost
    @org.junit.jupiter.api.Test
    void testEndGameMidGuessCountsTheRound() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);                    // 3 players, guessing
        game.guess(ids[0], true);                            // A got it first: 2 points
        game.hostEndGame();
        assertEquals(HeadbandsGame.stateFinal, game.getState());
        assertEquals(2, game.getPlayer(ids[0]).getTotalScore());
    }

    /// When everyone else leaves, the game ends and the player left sees the final scores
    @org.junit.jupiter.api.Test
    void testLastPlayerLeftEndsTheGame() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        game.start(a, false);
        game.upload(a, new byte[]{1}, "image/png");
        game.upload(b, new byte[]{1}, "image/png");
        game.guess(a, true);
        game.guess(b, true);                                 // A 1 point
        game.nextRound(a);
        game.room().leave(b);                                // B leaves: A is alone
        assertEquals(HeadbandsGame.stateFinal, game.getState());
        assertEquals(1, game.getPlayer(a).getTotalScore());
    }

    /// If the first guesser leaves mid-round, someone else becomes first
    @org.junit.jupiter.api.Test
    void testFirstGuesserLeaves() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);
        HeadbandsPlayer first = game.getFirstGuesser();
        String firstId = first.getId();
        game.room().leave(firstId);
        assertNotNull(game.getFirstGuesser());
        assertFalse(first == game.getFirstGuesser());
        assertTrue(game.getPlayers().contains(game.getFirstGuesser()));
    }

    /// Two people pressing the same button at once: the slower one isn't told it failed
    @org.junit.jupiter.api.Test
    void testDoubleTapsAreFine() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        assertTrue(game.start(a, false));
        assertTrue(game.start(b, false));                     // already started: fine
        game.upload(a, new byte[]{1}, "image/png");
        game.upload(b, new byte[]{1}, "image/png");
        game.guess(a, true);
        game.guess(b, true);
        assertTrue(game.nextRound(a));
        assertTrue(game.nextRound(b));                        // already moved on: fine
        assertEquals(2, game.getRound());                     // and only one new round
    }

    /// Every round gets its own image key, even when round numbers repeat in a new game,
    /// so phones never show a saved copy of an old image
    @org.junit.jupiter.api.Test
    void testImageKeyIsNewEveryRound() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        game.start(a, false, -1, "questions", 1);
        String first = game.getImageKey();
        game.hostEndGame();                                   // final scores
        game.hostEndGame();                                   // lobby
        game.start(a, false, -1, "questions", 1);                           // round 1 again
        assertEquals(1, game.getRound());
        assertNotEquals(first, game.getImageKey());
    }

    /// The theme wheel lists the suggestions in the order they were submitted (so two
    /// identical ones submitted one after the other sit next to each other)
    @org.junit.jupiter.api.Test
    void testThemesInSubmitOrder() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        String c = game.room().join("C");
        game.start(a, true);
        game.submitTheme(c, "Sports");
        game.submitTheme(a, "Foods");
        game.submitTheme(b, "Foods");                         // the last one: on to finding images
        assertEquals(HeadbandsGame.stateUpload, game.getState());
        assertTrue(game.room().stateJson(a).contains("\"themes\":[\"Sports\",\"Foods\",\"Foods\"]"));
    }

    /// Each turn: questions (default 5) or a timer, kept within 1-20 questions or 10 s - 9:59;
    /// minutes are turned into seconds
    @org.junit.jupiter.api.Test
    void testTurnRule() {
        assertArrayEquals(new int[]{5, 0}, HeadbandsGame.turnRule(-1, "questions")); // blank
        assertArrayEquals(new int[]{8, 0}, HeadbandsGame.turnRule(8, "questions"));
        assertArrayEquals(new int[]{20, 0}, HeadbandsGame.turnRule(50, "questions"));
        assertArrayEquals(new int[]{0, 45}, HeadbandsGame.turnRule(45, "seconds"));
        assertArrayEquals(new int[]{0, 120}, HeadbandsGame.turnRule(2, "minutes"));
        assertArrayEquals(new int[]{0, 599}, HeadbandsGame.turnRule(15, "minutes")); // max 9:59
        assertArrayEquals(new int[]{0, 10}, HeadbandsGame.turnRule(3, "seconds"));   // min 10 s
        assertArrayEquals(new int[]{0, 60}, HeadbandsGame.turnRule(-1, "seconds"));  // blank
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        game.room().join("B");
        game.start(a, false, 90, "seconds", 3);
        String json = game.room().stateJson(a);
        assertTrue(json.contains("\"turnSeconds\":90"));
        assertTrue(json.contains("\"turnQuestions\":0"));
        assertTrue(json.contains("\"maxRounds\":3"));
        assertFalse(json.contains("maxPoints"));                 // points to win is gone
    }

    /// The shared timer: anyone can start it while guessing in a timed game, every phone
    /// gets the same time left, it shows "0" for 2 seconds when it runs out, anyone can stop
    /// it, and Got it! / Forfeit don't touch it
    @org.junit.jupiter.api.Test
    void testSharedTimer() {
        long[] now = {0};
        HeadbandsGame game = newGame(new Random());
        game.room().setClock(() -> now[0]);
        game.setGuessDelay(0);
        String a = game.room().join("A");
        String b = game.room().join("B");
        String c = game.room().join("C");
        assertTrue(game.start(a, false, 30, "seconds", 0));
        assertFalse(game.startTimer(a));                       // not guessing yet
        for (String id : new String[]{a, b, c}) {
            game.upload(id, new byte[]{1}, "image/png");
        }
        assertEquals(-1, game.getTimerLeft());
        assertTrue(game.startTimer(b));                        // anyone can start it
        now[0] = 12_000;
        assertEquals(18_000, game.getTimerLeft());
        assertTrue(game.room().stateJson(c).contains("\"timerLeft\":18000"));
        game.guess(a, true);                                   // Got it! doesn't touch it
        assertEquals(18_000, game.getTimerLeft());
        now[0] = 30_000;
        game.tick();                                           // time's up
        assertEquals(-1, game.getTimerLeft());
        assertTrue(game.isTimerAtZero());
        assertEquals(1, game.room().getChimes());             // every phone chimes, once
        game.tick();
        assertEquals(1, game.room().getChimes());
        now[0] = 32_500;
        game.tick();                                           // back to the start button
        assertFalse(game.isTimerAtZero());
        assertTrue(game.startTimer(c));
        assertTrue(game.stopTimer(a));                         // anyone can stop it
        assertEquals(-1, game.getTimerLeft());
        assertTrue(game.startTimer(c));
        game.guess(b, false);
        game.guess(c, false);                                  // everyone's done: round ends
        game.tick();
        assertEquals(HeadbandsGame.stateReveal, game.getState());
        assertEquals(-1, game.getTimerLeft());                 // cleared with the round
    }

    /// In a questions game there's no timer
    @org.junit.jupiter.api.Test
    void testNoTimerInQuestionsMode() {
        HeadbandsGame game = newGame(new Random());
        String[] ids = playToGuess(game);                      // default: 5 questions
        assertFalse(game.startTimer(ids[0]));
        assertTrue(game.room().stateJson(ids[0]).contains("\"turnQuestions\":5"));
    }

    /// The host's Sound switch is the room's: on to start with, and phones are told whether
    /// it's on (they decide whether to chime). The room's chime count still goes up.
    @org.junit.jupiter.api.Test
    void testSoundSwitch() {
        long[] now = {0};
        HeadbandsGame game = newGame(new Random());
        game.room().setClock(() -> now[0]);
        String a = game.room().join("A");
        String b = game.room().join("B");
        assertTrue(game.room().isSoundOn());
        assertTrue(game.room().stateJson(a).contains("\"sound\":true"));
        game.room().setSound(false);
        assertTrue(game.room().stateJson(a).contains("\"sound\":false"));
        game.start(a, false, 10, "seconds", 0);
        game.upload(a, new byte[]{1}, "image/png");
        game.upload(b, new byte[]{1}, "image/png");
        game.startTimer(a);
        now[0] = 10_000;
        game.tick();
        assertTrue(game.isTimerAtZero());
        assertEquals(1, game.room().getChimes());
        assertTrue(game.room().stateJson(b).contains("\"chimes\":1"));
        for (platform.HostButton button : game.getHostButtons()) {
            assertFalse(button.getLabel().startsWith("Sound")); // it's the platform's, not the game's
        }
    }

    /// Number of rounds: at most 99 (more is lowered), 0 or less means no limit
    @org.junit.jupiter.api.Test
    void testRoundsLimitIsKeptSensible() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        game.room().join("B");
        game.start(a, false, -1, "questions", 500);
        assertEquals(99, game.getMaxRounds());
        game.hostEndGame();
        game.hostEndGame();                                     // back to the lobby
        game.start(a, false, -1, "questions", 0);
        assertEquals(0, game.getMaxRounds());
    }

    /// The image preview only needs reloading when the image itself changes
    @org.junit.jupiter.api.Test
    void testImageVersionChangesOnlyWithTheImage() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        game.start(a, false);
        HeadbandsPlayer target = game.getPlayers().get(game.getPlayer(a).getTarget());
        int before = target.getImageVersion();
        game.upload(a, new byte[]{1}, "image/png");
        assertEquals(before + 1, target.getImageVersion());
        String json = game.room().stateJson(a);
        game.room().changed();                                  // something else changes
        assertEquals(before + 1, target.getImageVersion());
        assertTrue(json.contains("\"imageV\":" + (before + 1)));
    }

    /// The Sound switch stays as set when the host picks a game again (Change game)
    @org.junit.jupiter.api.Test
    void testSoundRememberedAfterChangeGame() {
        HeadbandsGame first = newGame(new Random());
        platform.Room room = first.room();
        room.setSound(false);
        assertTrue(room.setGame(null));                         // Change game
        assertTrue(room.setGame(new HeadbandsGame()));          // Headbands picked again
        assertFalse(room.isSoundOn());
    }

    /// Uploads carry a small copy for the picture tiles; phones get it with size=small, and
    /// the full image otherwise
    @org.junit.jupiter.api.Test
    void testSmallCopyForTiles() {
        HeadbandsGame game = newGame(new Random());
        String a = game.room().join("A");
        String b = game.room().join("B");
        String c = game.room().join("C");
        game.start(a, false);
        byte[] small = {1, 2};
        byte[] full = {3, 4, 5, 6};
        byte[] both = {1, 2, 3, 4, 5, 6};
        assertTrue(game.upload(a, both, 2, "image/webp"));
        int targetIndex = game.getPlayer(a).getTarget();
        HeadbandsPlayer target = game.getPlayers().get(targetIndex);
        assertArrayEquals(full, target.getImage());
        assertArrayEquals(small, target.getThumb());
        assertFalse(game.upload(b, both, 6, "image/webp"));     // a small copy that's the whole thing
        assertTrue(game.upload(b, full, -1, "image/webp"));     // no small copy: the tiles use the image
        HeadbandsPlayer bTarget = game.getPlayers().get(game.getPlayer(b).getTarget());
        assertArrayEquals(full, bTarget.getThumb());
        game.upload(c, both, 2, "image/webp");                  // everyone's in: guessing
        String viewer = targetIndex == 1 ? c : b;               // someone who isn't that player
        assertArrayEquals(small, game.imageFor(viewer, targetIndex, true).bytes);
        assertArrayEquals(full, game.imageFor(viewer, targetIndex, false).bytes);
    }

    /// THE LOGO (shuffled by platform/LogoColors.java) ==================================

    /// The phone screen for the PARTY GAMES logo (screen.svg): two cards dealt like the logo's
    /// phones and the three Got it! / Forfeit versions, all marked for the logo to shuffle
    @org.junit.jupiter.api.Test
    void testScreenForSiteLogo() throws java.io.IOException {
        String svg = new String(platform.Resources.read("games/headbands/screen.svg"), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(2, svg.split("data-cell=\"phone\">", -1).length - 1);
        assertEquals(3, svg.split("<g data-choose=\"phone\"", -1).length - 1);
        assertTrue(svg.contains("Copyright (c) 2026 Tyler Bignell"));
    }

    /// A phone's "?" card is its own player's: the player icon is that colour, the cards it
    /// shows never include its own colour as a picture, and two phones never share one. The
    /// host is one of six players, so with two phones shown the Host button is only sometimes there
    @org.junit.jupiter.api.Test
    void testLogoTopBars() throws java.io.IOException {
        String svg = new String(platform.Resources.read("games/headbands/logo.svg"), java.nio.charset.StandardCharsets.UTF_8);
        java.util.Random random = new java.util.Random(8);
        int hosts = 0;
        for (int run = 0; run < 600; run++) {
            String out = platform.LogoColors.shuffle(svg, random);
            int host = out.split("<g data-host=\"phone\\d\">", -1).length - 1;
            assertTrue(host <= 1);
            assertEquals(2 - host, out.split("<g data-leave=\"phone\\d\">", -1).length - 1);
            hosts += host;
            java.util.Set<String> icons = new java.util.HashSet<>();
            for (String phone : out.split("<!-- smartphone ")) {
                java.util.regex.Matcher icon = java.util.regex.Pattern
                        .compile("<circle data-profile=\"phone\\d\" [^>]*?fill=\"(#[0-9a-f]{6})\"").matcher(phone);
                if (!icon.find()) {
                    continue;
                }
                assertTrue(icons.add(icon.group(1)));                               // different players
                // its own colour is the "?": never shown as a picture on its own phone
                assertFalse(phone.contains("rx=\"12\" fill=\"" + icon.group(1) + "\"/><use href=\"#person\"/>"));
            }
            assertEquals(2, icons.size());
        }
        assertTrue(hosts > 150 && hosts < 250);                                  // about 2 in 6
    }

    /// The real Headbands logo has its six cards marked, and two little cards on each phone
    @org.junit.jupiter.api.Test
    void testHeadbandsLogoMarked() throws Exception {
        String svg = new String(platform.Resources.read("games/headbands/logo.svg"), java.nio.charset.StandardCharsets.UTF_8);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("data-shuffle=\"(card|screen)\" fill=").matcher(svg);
        int cards = 0;
        int screens = 0;
        while (m.find()) {
            if (m.group(1).equals("card")) {
                cards++;
            } else {
                screens++;
            }
        }
        assertEquals(6, cards);
        assertEquals(0, screens);
        java.util.regex.Matcher c = java.util.regex.Pattern.compile("data-cell=\"(phone[12])\">").matcher(svg);
        int phone1 = 0;
        int phone2 = 0;
        while (c.find()) {
            if (c.group(1).equals("phone1")) {
                phone1++;
            } else {
                phone2++;
            }
        }
        assertEquals(2, phone1);
        assertEquals(2, phone2);
        assertTrue(svg.contains("<g id=\"hidden\">"));     // the little "?" card
    }

    /// The phones' little cards: one shared 3 x 2 grid of the six colours, each phone shows one
    /// row of it, and each phone's own card is a "?", never the same one as the other phone's
    @org.junit.jupiter.api.Test
    void testLogoPhoneGrid() throws Exception {
        String svg = new String(platform.Resources.read("games/headbands/logo.svg"), java.nio.charset.StandardCharsets.UTF_8);
        java.util.regex.Pattern cell = java.util.regex.Pattern.compile(
                "data-cell=\"(phone[12])\">(?:<rect[^>]*fill=\"(#[0-9a-f]{6})\"/><use href=\"#person\"/>|(<use href=\"#hidden\"/>))</g>");
        java.util.Random random = new java.util.Random(11);
        int questionMarks = 0;
        int sameRow = 0;
        java.util.Set<String> phone1Looks = new java.util.HashSet<>();
        for (int run = 0; run < 600; run++) {
            String out = platform.LogoColors.shuffle(svg, random);
            java.util.List<String> p1 = new java.util.ArrayList<>();
            java.util.List<String> p2 = new java.util.ArrayList<>();
            java.util.regex.Matcher m = cell.matcher(out);
            while (m.find()) {
                (m.group(1).equals("phone1") ? p1 : p2).add(m.group(2) != null ? m.group(2) : "?");
            }
            assertEquals(2, p1.size());
            assertEquals(2, p2.size());
            for (java.util.List<String> phone : java.util.List.of(p1, p2)) {
                assertFalse(phone.get(0).equals(phone.get(1)));   // two different cards
                questionMarks += phone.contains("?") ? 1 : 0;
            }
            // a phone's colours are all theme colours, and if both phones show the same row,
            // they match except for their own "?"s, which are never in the same spot
            java.util.Set<String> p1Colours = new java.util.HashSet<>(p1);
            p1Colours.remove("?");
            java.util.Set<String> shared = new java.util.HashSet<>(p2);
            shared.retainAll(p1Colours);
            boolean overlap = !shared.isEmpty();
            if (overlap) {
                sameRow++;
                for (int i = 0; i < 2; i++) {
                    assertFalse(p1.get(i).equals("?") && p2.get(i).equals("?"));
                    if (!p1.get(i).equals("?") && !p2.get(i).equals("?")) {
                        assertEquals(p1.get(i), p2.get(i));
                    }
                }
            }
            phone1Looks.add(p1.toString());
        }
        // fully random rows: a "?" shows about 1 time in 3 per phone
        assertTrue(questionMarks > 250 && questionMarks < 550);
        assertTrue(sameRow > 50);              // both phones on the same row now and then
        assertTrue(phone1Looks.size() > 30);   // lots of different looks
    }

    /// Each phone's buttons: one of the three versions is kept (shown), on its own,
    /// and the two phones are picked separately
    @org.junit.jupiter.api.Test
    void testLogoChoices() throws Exception {
        String svg = new String(platform.Resources.read("games/headbands/logo.svg"), java.nio.charset.StandardCharsets.UTF_8);
        java.util.Set<String> combos = new java.util.HashSet<>();
        java.util.Random random = new java.util.Random(5);
        for (int run = 0; run < 100; run++) {
            String out = platform.LogoColors.shuffle(svg, random);
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("<g data-choose=\"(phone[12])\"( display=\"none\")?><!-- (\\w+) -->").matcher(out);
            java.util.Map<String, String> kept = new java.util.HashMap<>();
            while (m.find()) {
                assertNull(m.group(2));                               // the kept one is shown
                assertNull(kept.put(m.group(1), m.group(3)));         // only one per phone
            }
            assertEquals(2, kept.size());
            combos.add(kept.get("phone1") + "/" + kept.get("phone2"));
        }
        assertEquals(9, combos.size()); // every mix: each phone neither / got / forfeit, separately
    }

    /// The ? card swaps places with the coloured cards: each time, the seven card spots have
    /// the six colours and the ? card once each, and the ? card turns up in every spot
    @org.junit.jupiter.api.Test
    void testLogoMysteryCard() throws Exception {
        String svg = new String(platform.Resources.read("games/headbands/logo.svg"), java.nio.charset.StandardCharsets.UTF_8);
        java.util.Set<Integer> mysterySpots = new java.util.HashSet<>();
        java.util.Random random = new java.util.Random(9);
        java.util.regex.Pattern face = java.util.regex.Pattern.compile("<g data-face=\"card\"[^>]*>(.*?)</g>",
                java.util.regex.Pattern.DOTALL);
        for (int run = 0; run < 200; run++) {
            String out = platform.LogoColors.shuffle(svg, random);
            java.util.regex.Matcher m = face.matcher(out);
            java.util.Set<String> colours = new java.util.HashSet<>();
            int spot = 0;
            int mysteries = 0;
            while (m.find()) {
                if (m.group(1).contains("#0c0d10")) {
                    mysteries++;
                    mysterySpots.add(spot);
                } else {
                    java.util.regex.Matcher c = java.util.regex.Pattern.compile("fill=\"(#[0-9a-f]{6})\"").matcher(m.group(1));
                    assertTrue(c.find());
                    colours.add(c.group(1));
                }
                spot++;
            }
            assertEquals(7, spot);
            assertEquals(1, mysteries);       // exactly one ? card
            assertEquals(6, colours.size());  // and all six colours
        }
        assertEquals(7, mysterySpots.size()); // the ? card has been in every spot
    }
}
