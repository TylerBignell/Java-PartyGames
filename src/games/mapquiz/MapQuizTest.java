// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package games.mapquiz;

import java.util.HashSet;
import java.util.Set;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import platform.Room;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for MAP QUIZ: matching typed names, both modes, teams, ending the game, and the logo.
 */
class MapQuizTest {
    private long[] now = {0};

    private MapQuizGame newGame(long seed) {
        MapQuizGame game = new MapQuizGame(new Random(seed));
        Room room = new Room("TEST");
        room.setClock(() -> this.now[0]);
        room.setGame(game);
        return game;
    }

    /** Skips the "Get ready" screen. */
    private void skipIntro(MapQuizGame game) {
        this.now[0] = game.getPlayStartsAt();
        game.tick();
    }

    private static String kind(String reply) {
        Matcher m = Pattern.compile("\"k\":\"(\\w+)\"").matcher(reply);
        return m.find() ? m.group(1) : "";
    }

    /// The places: 198 countries, 50 states, regions, and clues for all of them
    @org.junit.jupiter.api.Test
    void testPlaces() {
        assertEquals(198, Places.world().on("world").size());
        assertEquals(50, Places.states().on("us").size());
        assertEquals(55, Places.world().on("africa").size());
        assertTrue(Places.world().get("RU").maps.contains("europe"));     // in two regions
        assertTrue(Places.world().get("RU").maps.contains("asia"));
        assertEquals("Vatican City", Places.world().get("VA").name);
        for (Places.Place p : Places.world().on("world")) {
            assertTrue(p.clues.size() >= 6 && p.clues.size() <= 30);
            assertEquals("FLAG", p.clues.get(0));                        // the flag is first in the list
        }
        for (Places.Place p : Places.states().on("us")) {
            assertTrue(p.clues.size() >= 6);
        }
    }

    /// Typed names: capitals, accents, punctuation and small typos don't matter
    @org.junit.jupiter.api.Test
    void testMatching() {
        Places w = Places.world();
        assertEquals("CI", w.match("cote d'ivoire").place.code);
        assertEquals("CI", w.match("Ivory Coast").place.code);
        assertEquals("CI", w.match("CÔTE D’IVOIRE").place.code);
        assertEquals("KN", w.match("St. Kitts & Nevis").place.code);
        assertEquals("BS", w.match("the bahamas").place.code);
        assertEquals("US", w.match("USA").place.code);
        assertEquals("GB", w.match("Great Britain").place.code);
        assertEquals("CZ", w.match("Czech Republic").place.code);
        assertEquals("PH", w.match("Phillipines").place.code);          // a small typo
        assertEquals("NG", w.match("Nigera").place.code);               // Nigeria, not Niger
        assertEquals("NE", w.match("niger").place.code);
        assertNull(w.match("Nigr").place);                              // short names: no missing letters
        assertNull(w.match("Japn").place);
        assertNull(w.match("Jepan").place);                             // nor changed ones
        assertEquals("JP", w.match("Japna").place.code);                // but two swapped letters are fine
        assertEquals("TD", w.match("Cahd").place.code);
        assertEquals("PE", w.match("Peur").place.code);
        assertTrue(Places.swapped("japna", "japan"));
        assertFalse(Places.swapped("japan", "japan"));                  // no swap at all
        assertFalse(Places.swapped("jpana", "japan"));                  // a letter moved further
        assertTrue(w.match("England").reply.contains("United Kingdom"));
        assertTrue(w.match("Greenland").reply.contains("Denmark"));
        assertTrue(w.match("Korea").reply.contains("North Korea"));
        assertNull(w.match("Atlantis").place);
        assertNull(w.match("Atlantis").reply);
        Places s = Places.states();
        assertEquals("us-06", s.match("california").place.code);
        assertTrue(s.match("Washington DC").reply.contains("isn't a state"));
        assertTrue(Places.distance("abcdef", "abdcef", 2) == 1);       // two letters swapped
        assertEquals("BA", w.match("Bosnia Herzegovina").place.code);   // "and" doesn't matter
        assertEquals("CD", w.match("Democratic Republic Congo").place.code); // nor "of the"
        assertEquals("CG", w.match("Republic of the Congo").place.code);
        assertEquals("ES", w.match("Kingdom of Spain").place.code);     // official names
        assertEquals("MM", w.match("Burma").place.code);                // recent former names
        assertEquals("IE", w.match("Éire").place.code);                 // used in English
        assertEquals("UA", w.match("the Ukraine").place.code);
        assertNull(w.match("Persia").place);                            // historic names aren't
        assertNull(w.match("Deutschland").place);                       // nor other languages
        assertEquals("us-15", s.match("Hawaiʻi").place.code);           // punctuation never matters
        assertEquals("us-38", s.match("N. Dakota").place.code);
        assertEquals("us-53", s.match("Washington State").place.code);
        assertNull(s.match("TX").place);                                 // no postal codes
    }

    /// Classic Game: first to name a place gets it; replies say what happened
    @org.junit.jupiter.api.Test
    void testClassic() {
        MapQuizGame game = newGame(1);
        String a = game.room().join("Ann");
        String b = game.room().join("Ben");
        assertTrue(game.start(a, false, "europe", 5, 0, false, false));
        assertEquals("wait", kind(game.guess(a, "France")));           // still on "Get ready"
        skipIntro(game);
        assertEquals("new", kind(game.guess(a, "France")));
        assertEquals("taken", kind(game.guess(b, "france")));
        assertEquals("mine", kind(game.guess(a, "FRANCE")));
        assertEquals("info", kind(game.guess(b, "Brazil")));           // not in Europe
        assertEquals("info", kind(game.guess(b, "Scotland")));
        assertEquals("wrong", kind(game.guess(b, "Narnia")));
        assertEquals("new", kind(game.guess(b, "Russia")));            // counts in Europe too
        assertEquals(1, game.find(a).getTotalScore());
        assertEquals(1, game.find(b).getTotalScore());
        String json = game.room().stateJson(a);
        assertTrue(json.contains("[\"FR\",\"p:" + a + "\""));
        assertTrue(json.contains("\"mySide\":\"p:" + a + "\""));
    }

    /// Neighbours with the same owner get different shades
    @org.junit.jupiter.api.Test
    void testShades() {
        MapQuizGame game = newGame(2);
        String a = game.room().join("Ann");
        game.start(a, false, "europe", 5, 0, false, false);
        skipIntro(game);
        game.guess(a, "France");
        game.guess(a, "Spain");
        game.guess(a, "Germany");
        int fr = game.getClaims().get("FR").shade;
        assertNotEquals(fr, game.getClaims().get("ES").shade);
        assertNotEquals(fr, game.getClaims().get("DE").shade);
        String light = Shades.shade("#3b82f6", 2, 0.1);
        String dark = Shades.shade("#3b82f6", -2, 0.1);
        assertTrue(Shades.oklab(light)[0] > Shades.oklab("#3b82f6")[0]);
        assertTrue(Shades.oklab(dark)[0] < Shades.oklab("#3b82f6")[0]);
        // close colours (Red and Salmon) spread less than far-apart ones
        assertTrue(Shades.spread("#e5484d", java.util.List.of("#ffa09b"))
                < Shades.spread("#e5484d", java.util.List.of("#3b82f6")));
    }

    /// Land-area scoring
    @org.junit.jupiter.api.Test
    void testArea() {
        MapQuizGame game = newGame(3);
        String a = game.room().join("Ann");
        game.start(a, false, "world", 5, 0, true, false);
        skipIntro(game);
        game.guess(a, "Russia");
        assertTrue(game.find(a).getTotalScore() > 15_000_000);
    }

    /// The phone screen for the PARTY GAMES logo (screen.svg): a little map whose biggest
    /// countries are marked for the logo to colour (3 to 6 of them each time)
    @org.junit.jupiter.api.Test
    void testScreenForSiteLogo() throws java.io.IOException {
        String svg = new String(platform.Resources.read("games/mapquiz/screen.svg"), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(svg.split("fill=\"#3a4150\" data-piece=\"\"", -1).length - 1 >= 6);
        assertTrue(svg.contains("Copyright (c) 2026 Tyler Bignell"));
    }

    /// "Same teams as last game" (the final scores of a team game): back to the team screen with
    /// the same settings and teams; newcomers have no team, and uneven teams lose their last
    /// players until they're within 1
    @org.junit.jupiter.api.Test
    void testSameTeams() {
        MapQuizGame game = newGame(4);
        String[] ids = new String[6];
        for (int i = 0; i < 6; i++) {
            ids[i] = game.room().join("P" + i);
        }
        assertTrue(game.start(ids[0], true, "europe", 7, 2, true, true));
        assertFalse(game.sameTeams(ids[0]));                           // only from the final scores
        for (int i = 0; i < 6; i++) {
            assertTrue(game.pickTeam(ids[i], i < 3 ? 0 : 1));          // 0: P0 P1 P2, 1: P3 P4 P5
        }
        assertTrue(game.go(ids[0]));
        skipIntro(game);
        game.hostEndGame();                                            // final scores
        assertTrue(game.room().stateJson(ids[0]).contains("\"sameTeams\":true"));
        assertTrue(game.room().leave(ids[4]));                         // team 1 is down to 2...
        assertTrue(game.room().leave(ids[5]));                         // ...then 1
        String newcomer = game.room().join("P6");
        assertTrue(game.sameTeams(ids[3]));
        assertEquals(MapQuizGame.stateTeams, game.getState());
        String json = game.room().stateJson(ids[0]);
        assertTrue(json.contains("\"mode\":\"clue\",\"map\":\"europe\""));   // the same settings
        assertEquals(0, game.find(ids[0]).getTeam());
        assertEquals(0, game.find(ids[1]).getTeam());
        assertEquals(-1, game.find(ids[2]).getTeam());                 // the last of the bigger team: no team (2 vs 1)
        assertEquals(1, game.find(ids[3]).getTeam());
        assertEquals(-1, game.find(newcomer).getTeam());               // wasn't in the last game
        assertEquals("Everyone needs a team.", game.teamProblem());
    }

    /// Teams: shuffled evenly, or picked; the team's colour is its first member's
    @org.junit.jupiter.api.Test
    void testTeams() {
        MapQuizGame game = newGame(4);
        String[] ids = new String[5];
        for (int i = 0; i < 5; i++) {
            ids[i] = game.room().join("P" + i);
        }
        assertFalse(game.start(ids[0], false, "world", 5, 3, false, true)); // 3 teams need 6 players
        assertTrue(game.start(ids[0], false, "world", 5, 2, false, true));  // choose teams
        assertEquals(MapQuizGame.stateTeams, game.getState());
        assertEquals("Everyone needs a team.", game.teamProblem());
        assertFalse(game.go(ids[0]));
        assertTrue(game.pickTeam(ids[0], 0));
        assertTrue(game.pickTeam(ids[1], 0));
        assertTrue(game.pickTeam(ids[2], 0));
        assertFalse(game.pickTeam(ids[3], 0));                         // full: 3 is the most for 5 players
        assertTrue(game.pickTeam(ids[3], 1));
        assertTrue(game.pickTeam(ids[4], 1));
        assertNull(game.teamProblem());
        assertEquals(ids[0], game.leader(0).getId());
        assertTrue(game.pickTeam(ids[0], -1));                         // back to teamless
        assertEquals(ids[1], game.leader(0).getId());                  // the next member leads now
        assertTrue(game.pickTeam(ids[0], 0));
        assertTrue(game.shuffle(ids[0]));
        assertNull(game.teamProblem());                                // shuffles are always even
        assertTrue(game.go(ids[0]));
        skipIntro(game);
        MapQuizPlayer p0 = game.find(ids[0]);
        String teammate = null;
        for (String id : ids) {
            if (!id.equals(ids[0]) && game.find(id).getTeam() == p0.getTeam()) {
                teammate = id;
            }
        }
        assertEquals("new", kind(game.guess(ids[0], "Japan")));
        assertEquals("mine", kind(game.guess(teammate, "Japan")));    // the team already has it
        assertTrue(game.room().stateJson(ids[0]).contains("\"team\":\"#"));  // icons get a team ring
        // someone joins mid-game: straight into the smallest team
        String late = game.room().join("Late");
        game.tick();
        assertTrue(game.find(late).getTeam() >= 0);
    }

    /// Ready to end: once every team (or player) is ready, a 3-second countdown, then the end
    @org.junit.jupiter.api.Test
    void testReadyToEnd() {
        MapQuizGame game = newGame(5);
        String a = game.room().join("Ann");
        String b = game.room().join("Ben");
        game.start(a, false, "africa", 5, 0, false, false);
        skipIntro(game);
        assertTrue(game.setReady(a, true));
        game.tick();
        assertEquals(MapQuizGame.statePlay, game.getState());
        assertTrue(game.setReady(b, true));
        assertEquals("new", kind(game.guess(a, "Kenya")));              // still guessing while ready
        this.now[0] += 2_000;
        game.tick();
        assertEquals(MapQuizGame.statePlay, game.getState());
        assertTrue(game.setReady(b, false));                           // changed their mind
        assertTrue(game.setReady(b, true));
        this.now[0] += 3_100;
        game.tick();
        assertEquals(MapQuizGame.stateFinal, game.getState());
        assertEquals("ended", game.getEndReason());
        assertEquals(1, game.find(a).getTotalScore());                 // points still count
    }

    /// The timer ends the game, with a chime
    @org.junit.jupiter.api.Test
    void testTimeUp() {
        MapQuizGame game = newGame(6);
        String a = game.room().join("Ann");
        game.start(a, false, "us", 1, 0, false, false);
        skipIntro(game);
        assertEquals("new", kind(game.guess(a, "Texas")));
        int chimes = game.room().getChimes();
        this.now[0] += 60_000;
        game.tick();
        assertEquals(MapQuizGame.stateFinal, game.getState());
        assertEquals("time", game.getEndReason());
        assertEquals(chimes + 1, game.room().getChimes());
    }

    /// Clue Game: one place at a time, with three clues 10 seconds apart (the flag last); Skip
    /// brings the next clue; nobody getting it (time or skip) takes it out
    @org.junit.jupiter.api.Test
    void testClue() {
        MapQuizGame game = newGame(7);
        String a = game.room().join("Ann");
        String b = game.room().join("Ben");
        game.start(a, true, "europe", 15, 0, false, false);
        skipIntro(game);
        String answer = game.getClueCode();
        assertNotNull(answer);
        String name = Places.world().get(answer).name;
        assertFalse(game.room().stateJson(a).contains("\"" + answer + "\"")); // the answer isn't sent
        String other = answer.equals("FR") ? "Germany" : "France";
        assertEquals("wrong", kind(game.guess(b, other)));
        assertEquals("new", kind(game.guess(a, name)));
        assertNull(game.getClueCode());                                // the answer shows for a moment
        assertEquals("wait", kind(game.guess(b, name)));
        this.now[0] += MapQuizGame.REVEAL_MS;
        game.tick();
        String second = game.getClueCode();
        assertNotNull(second);
        assertTrue(game.room().stateJson(a).matches(".*\"clue\":\\{\"clues\":\\[\"[^\"]+\"\\],\"total\":3.*")); // 1 clue of 3
        this.now[0] += MapQuizGame.CLUE_MS;                            // 10 seconds: the second clue
        game.tick();
        assertTrue(game.room().stateJson(a).matches(".*\"clues\":\\[\"[^\"]+\",\"[^\"]+\"\\].*"));
        this.now[0] += MapQuizGame.CLUE_MS;                            // 10 more: the flag, last
        game.tick();
        assertEquals(second, game.getClueCode());
        assertTrue(game.room().stateJson(a).matches(".*\"clues\":\\[\"[^\"]+\",\"[^\"]+\",null\\].*"));
        this.now[0] += MapQuizGame.CLUE_MS;                            // 10 more and nobody got it
        game.tick();
        assertTrue(game.room().stateJson(a).contains("\"missed\":[\"" + second + "\"]"));
        this.now[0] += MapQuizGame.REVEAL_MS;
        game.tick();
        String third = game.getClueCode();
        assertNotEquals(second, third);                                // missed ones don't come back
        assertTrue(game.setSkip(a, true));
        assertEquals(third, game.getClueCode());                       // everyone has to skip
        assertTrue(game.setSkip(b, true));                             // everyone skipped: the whole country
        assertNull(game.getClueCode());
    }

    /// Someone joining a team game partway through goes to the team with the fewest players
    /// still here (not counting those who left)
    @org.junit.jupiter.api.Test
    void testLatecomerTeam() {
        MapQuizGame game = newGame(9);
        String[] ids = new String[5];
        for (int i = 0; i < 5; i++) {
            ids[i] = game.room().join("P" + i);
        }
        game.start(ids[0], false, "europe", 5, 2, false, true);
        for (int i = 0; i < 5; i++) {
            game.pickTeam(ids[i], i < 3 ? 0 : 1);                    // 3 and 2
        }
        assertTrue(game.go(ids[0]));
        game.room().leave(ids[1]);
        game.room().leave(ids[2]);                                   // now 1 and 2
        String late = game.room().join("Late");
        game.tick();
        assertEquals(0, game.find(late).getTeam());
    }

    /// Everyone leaving goes back to the lobby
    @org.junit.jupiter.api.Test
    void testEveryoneLeaves() {
        MapQuizGame game = newGame(8);
        String a = game.room().join("Ann");
        game.start(a, false, "world", 5, 0, false, false);
        game.room().leave(a);
        assertEquals(MapQuizGame.stateLobby, game.getState());
    }

    /// The logo: one faded piece coloured in each continent (each a different main colour, none
    /// hidden behind the title), and six pins
    @org.junit.jupiter.api.Test
    void testLogo() throws Exception {
        String svg = MapQuizGame.readFile("logo.svg");
        Pattern p = Pattern.compile("data-k=\"([a-z]*)\" data-v=\"(\\d+)\" fill=\"(#[0-9a-f]{6}|none)\"");
        for (long seed = 0; seed < 20; seed++) {
            String drawn = MapQuizLogo.draw(svg, new Random(seed));
            Matcher m = p.matcher(drawn);
            HashSet<String> continents = new HashSet<>(), fills = new HashSet<>();
            int coloured = 0;
            while (m.find()) {
                if (!m.group(3).equals(MapQuizLogo.LAND)) {
                    coloured++;
                    continents.add(m.group(1));
                    fills.add(m.group(3));
                    assertTrue(Integer.parseInt(m.group(2)) >= MapQuizLogo.MIN_VISIBLE); // not hidden behind the title
                }
            }
            assertEquals(6, coloured);                                    // one piece in each continent
            assertEquals(Set.of(MapQuizLogo.CONTINENTS), continents);
            assertEquals(6, fills.size());                                // each a different colour
            for (int k = 0; k < 6; k++) {                                 // a faded version of each main colour
                assertTrue(fills.contains(MapQuizLogo.fade(platform.PlayerColors.hex(k), MapQuizLogo.SOFTEN)));
            }
            assertFalse(drawn.contains("data-pin-slot"));                // every pin got a colour
            for (int k = 0; k < 6; k++) {                                 // six pins, one per main colour
                assertEquals(1, drawn.split("fill=\"" + platform.PlayerColors.hex(k) + "\" stroke=\"#ffffff\"").length - 1);
            }
        }
    }
}
