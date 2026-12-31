// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the platform on its own, using a tiny made-up game (TinyGame below), so they
 * don't depend on any real game.
 */
class PlatformTest {

    /// A made-up game: a lobby, then "playing" once someone sends /start, then /stop.
    private static class TinyGame implements Game {
        Room room;
        boolean playing;
        int ended; // how many times the host pressed End game
        String title = "TINY"; // (two games with different titles: two game types in the session scores)

        @Override public String getName() {return "Tiny";}
        @Override public String getTitle() {return this.title;}
        @Override public String getDescription() {return "A test game";}
        @Override public String getFolder() {return "games/tiny";}
        @Override public boolean hasLogo() {return false;}
        @Override public Player newPlayer(String id, String name) {return new TinyPlayer(id, name);}
        @Override public void attach(Room room) {this.room = room;}
        @Override public boolean canJoinNow() {return !this.playing;}
        @Override public boolean isInLobby() {return !this.playing;}
        @Override public void beforeRemoving(int index) {}
        @Override public void afterRemoving(int index) {}
        @Override public int getMaxUploadBytes() {return 100;}
        @Override public void tick() {}
        @Override public void writePlayer(StringBuilder json, Player p, int index, Player viewer) {
            json.append(",\"tiny\":true");
        }
        @Override public void writeState(StringBuilder json, Player viewer) {
            json.append(",\"state\":").append(Json.text(this.playing ? "PLAYING" : "LOBBY"));
        }
        @Override public PlayerStatus getStatus(Player p) {return new PlayerStatus("Here", PlayerStatus.GREEN);}
        @Override public String getHostStatus() {return this.playing ? "Playing" : "";}
        @Override public List<HostButton> getHostButtons() {return List.of();}
        @Override public String getEndGameQuestion() {return "End?";}
        @Override public String getEndGameLabel() {return "End game";}
        @Override public void hostEndGame() {this.ended++; this.playing = false;}
        @Override public Response handle(Request r, Player p) {
            if (p == null) {
                return Response.result(false);
            }
            this.playing = "/start".equals(r.getPath()) || (!"/stop".equals(r.getPath()) && this.playing);
            this.room.changed();
            return Response.result(true);
        }
    }

    private static class TinyPlayer extends Player {
        TinyPlayer(String id, String name) {
            super(id, name);
        }
    }

    private static Request request(String path) {
        return new Request(path, java.util.Map.of(), new byte[0], "", false);
    }

    /// Before the host picks a game, people can join and wait; phones are told no game yet
    @org.junit.jupiter.api.Test
    void testJoinWhileChoosing() {
        Room room = new Room("PARTY");
        String a = room.join("A");
        assertNotNull(a);
        assertNull(room.join("a"));                      // name taken (capitals ignored)
        String json = room.stateJson(a);
        assertTrue(json.contains("\"game\":null"));
        assertTrue(json.contains("\"state\":\"CHOOSING\""));
        assertTrue(json.contains("\"site\":\"PARTY\""));
        assertEquals(409, room.handle(request("/start"), a).getCode()); // no game to send it to
        assertEquals("Waiting for the host", room.hostList().get(0)[2]);
    }

    /// Picking a game keeps everyone joined (same ids), as that game's kind of player
    @org.junit.jupiter.api.Test
    void testPickGameKeepsPlayers() {
        Room room = new Room("PARTY");
        String a = room.join("A");
        String b = room.join("B");
        TinyGame tiny = new TinyGame();
        assertTrue(room.setGame(tiny));
        assertSame(room, tiny.room);
        assertEquals(2, room.getPlayers().size());
        assertTrue(room.find(a) instanceof TinyPlayer);
        assertTrue(room.find(b) instanceof TinyPlayer);
        String json = room.stateJson(a);
        assertTrue(json.contains("\"game\":{\"name\":\"Tiny\",\"title\":\"TINY\",\"logo\":false}"));
        assertTrue(json.contains("\"me\":0"));
        assertTrue(json.contains("{\"name\":\"A\",\"total\":0,\"reached\":0,\"party\":{\"points\":0,\"results\":[]},\"color\":"));
        assertTrue(json.contains("\"initials\":\"A\",\"tiny\":true}"));
        assertTrue(json.contains("\"state\":\"LOBBY\""));
        assertEquals("Here", room.hostList().get(0)[2]);
    }

    /// The host can only switch games from the lobby, never in the middle of a game.
    /// Switching back to the picker keeps everyone, with scores reset.
    @org.junit.jupiter.api.Test
    void testSwitchOnlyFromLobby() {
        Room room = new Room("PARTY");
        TinyGame tiny = new TinyGame();
        room.setGame(tiny);
        String a = room.join("A");
        room.find(a).addPoints(5, 1);
        assertEquals(200, room.handle(request("/start"), a).getCode());
        assertFalse(room.setGame(null));                 // mid-game: not allowed
        assertFalse(room.setGame(new TinyGame()));
        assertSame(tiny, room.getGame());

        String late = room.join("Late");                 // mid-game joiners wait
        assertEquals(1, room.getWaiting().size());
        room.handle(request("/stop"), a);
        assertTrue(room.setGame(null));                  // back in the lobby: allowed
        assertNull(room.getGame());
        assertEquals(2, room.getPlayers().size());       // the waiting player came in too
        assertEquals(0, room.getWaiting().size());
        assertEquals(0, room.find(a).getTotalScore());   // scores start over
        assertNotNull(room.find(late));
        assertFalse(room.find(a) instanceof TinyPlayer); // plain players while choosing
    }

    /// Kicking and leaving work the same in every game, and End game goes to the game
    @org.junit.jupiter.api.Test
    void testKickLeaveAndEndGame() {
        Room room = new Room("PARTY");
        TinyGame tiny = new TinyGame();
        room.setGame(tiny);
        String a = room.join("A");
        String b = room.join("B");
        assertTrue(room.kick(b));
        assertTrue(room.stateJson(b).contains("\"kicked\":true"));
        assertFalse(room.kick(b));                       // already gone
        assertTrue(room.leave(a));
        assertTrue(room.stateJson(a).contains("\"kicked\":false")); // left, not kicked
        assertEquals(0, room.getPlayers().size());
        room.hostEndGame();
        assertEquals(1, tiny.ended);
    }

    /// Typed text is tidied the same way everywhere: hidden characters and long text
    @org.junit.jupiter.api.Test
    void testTextClean() {
        assertEquals("a b", Text.clean(" a\n\tb ", 20));
        assertEquals("abc", Text.clean("abcdef", 3));
        assertEquals("", Text.clean(null, 5));
    }

    /// Initials: first letter of the first word, plus the first letter of the last word
    @org.junit.jupiter.api.Test
    void testInitials() {
        assertEquals("J", Text.initials("John"));
        assertEquals("JS", Text.initials("John Smith"));
        assertEquals("JC", Text.initials("John Smith Clark"));
        assertEquals("JS", Text.initials("john smith"));
        assertEquals("M", Text.initials("Mary-Jane"));      // one word
        assertEquals("S", Text.initials("@sam"));           // symbols skipped
        assertEquals("P2", Text.initials("Player 2"));      // numbers count
        assertEquals("?", Text.initials("???"));            // nothing else to show
        assertEquals("\uD83D\uDE00", Text.initials("\uD83D\uDE00"));   // an emoji name shows the emoji
    }

    /// The picker always offers 6 colours: the free main colours first, then the extras that
    /// look most different from everyone's; a freed main colour comes back first
    @org.junit.jupiter.api.Test
    void testColourPicker() {
        Room room = new Room("PARTY");
        assertEquals(List.of(0, 1, 2, 3, 4, 5), PlayerColors.open(room.getPlayers())); // the main six
        java.util.HashSet<Integer> used = new java.util.HashSet<>();
        for (int i = 0; i < 6; i++) {
            List<Integer> before = PlayerColors.open(room.getPlayers());
            assertEquals(6, before.size());
            String id = room.join("P" + i);                  // random colours
            int c = room.find(id).getColor();
            assertTrue(c >= 0 && c < 6);                     // random picks a main colour first
            assertTrue(used.add(c));                         // never a repeat
            List<Integer> after = PlayerColors.open(room.getPlayers());
            assertEquals(6, after.size());                   // still 6 on offer
            assertFalse(after.contains(c));
            // the extras already on offer stay, in order, and one more is added at the end
            List<Integer> extrasBefore = before.stream().filter(x -> x >= 6).toList();
            List<Integer> extrasAfter = after.stream().filter(x -> x >= 6).toList();
            assertEquals(extrasBefore, extrasAfter.subList(0, extrasBefore.size()));
        }
        assertTrue(PlayerColors.open(room.getPlayers()).stream().allMatch(x -> x >= 6)); // only extras now
        String seventh = room.join("P6");
        assertTrue(room.find(seventh).getColor() >= 6);

        // each extra offered is the one farthest from everything in use or already offered
        List<Integer> offer = PlayerColors.open(room.getPlayers());
        java.util.HashSet<Integer> inPlay = new java.util.HashSet<>();
        room.getPlayers().forEach(p -> inPlay.add(p.getColor()));
        int first = offer.get(0);
        double gap = inPlay.stream().mapToDouble(x -> PlayerColors.difference(first, x)).min().orElse(0);
        for (int i = 6; i < PlayerColors.count(); i++) {
            final int k = i;
            if (!inPlay.contains(k)) {
                double g = inPlay.stream().mapToDouble(x -> PlayerColors.difference(k, x)).min().orElse(0);
                assertTrue(g <= gap + 1e-9);
            }
        }

        // someone takes an extra on offer: the other colours on offer stay (their order can
        // shift), and one more is added at the end: the one most different from everything in
        // use and on offer
        for (int i = 0; i < 5; i++) {
            List<Integer> before = PlayerColors.open(room.getPlayers());
            int pick = before.get(2);
            room.joinPlayer("X" + i, null, pick);
            List<Integer> after = PlayerColors.open(room.getPlayers());
            List<Integer> kept = new java.util.ArrayList<>(before);
            kept.remove(Integer.valueOf(pick));
            assertEquals(new java.util.HashSet<>(kept), new java.util.HashSet<>(after.subList(0, 5)));
            java.util.HashSet<Integer> taken = new java.util.HashSet<>(kept);
            room.getPlayers().forEach(p -> taken.add(p.getColor()));
            int added = after.get(5);
            double addedGap = taken.stream().mapToDouble(x -> PlayerColors.difference(added, x)).min().orElse(0);
            for (int k = 6; k < PlayerColors.count(); k++) {
                final int c = k;
                if (!taken.contains(c)) {
                    assertTrue(taken.stream().mapToDouble(x -> PlayerColors.difference(c, x)).min().orElse(0) <= addedGap + 1e-9);
                }
            }
        }

        // someone with a main colour leaves: it's offered again, first, and the newest extra drops
        Player p0 = room.getPlayers().get(0);
        int freed = p0.getColor();
        List<Integer> extras = PlayerColors.open(room.getPlayers());
        room.leave(p0.getId());
        List<Integer> now = PlayerColors.open(room.getPlayers());
        assertEquals(freed, (int) now.get(0));
        assertEquals(6, now.size());
        assertEquals(extras.subList(0, 5), now.subList(1, 6));
        int random = PlayerColors.random(room.getPlayers(), new java.util.Random(3));
        assertEquals(freed, random);                         // random takes the main colour
    }

    /// Picking a colour that's taken (or not unlocked yet) doesn't join; picking an open one does
    @org.junit.jupiter.api.Test
    void testPickColourOnJoin() {
        Room room = new Room("PARTY");
        Room.JoinResult a = room.joinPlayer("A", null, 4);   // blue
        assertNotNull(a.getId());
        assertEquals(4, room.find(a.getId()).getColor());
        Room.JoinResult b = room.joinPlayer("B", null, 4);   // blue again
        assertNull(b.getId());
        assertEquals("That colour was just taken. Pick another one.", b.getError());
        int notOffered = 6;
        while (PlayerColors.open(room.getPlayers()).contains(notOffered)) {
            notOffered++;
        }
        assertNull(room.joinPlayer("B", null, notOffered).getId()); // an extra that isn't on offer
        assertNotNull(room.joinPlayer("B", null, 0).getId());
        assertEquals("Type your name first.", room.joinPlayer(" ", null, -1).getError());
    }

    /// Colours can change at any point (to an open colour);
    /// rejoining and switching games keep your colour
    @org.junit.jupiter.api.Test
    void testChangeColour() {
        Room room = new Room("PARTY");
        long[] now = {0};
        room.setClock(() -> now[0]);
        String a = room.joinPlayer("A", null, 0).getId();
        String b = room.joinPlayer("B", null, 1).getId();
        assertFalse(room.setColor(a, 1));                    // B has it
        assertTrue(room.setColor(a, 2));
        assertEquals(2, room.find(a).getColor());
        assertTrue(room.stateJson(a).contains("\"openColors\":[0,3,4,5,"));

        TinyGame tiny = new TinyGame();
        room.setGame(tiny);
        assertEquals(2, room.find(a).getColor());            // kept when the game changed
        room.handle(request("/start"), a);
        assertTrue(room.setColor(a, 3));                     // during a round too
        assertTrue(room.stateJson(a).contains("palette"));   // the picker is always available

        now[0] = 25_000;                                     // B's phone has been gone 20+ seconds...
        room.stateJson(a);
        String again = room.joinPlayer("B", null, 5).getId(); // ...and B comes back
        assertEquals(b, again);
        assertEquals(1, room.find(b).getColor());            // same colour as before
    }

    /// Renaming: the new name can't be taken by someone here; initials change with it
    @org.junit.jupiter.api.Test
    void testRename() {
        Room room = new Room("PARTY");
        room.setGame(new TinyGame());
        String a = room.join("Ann");
        room.join("Ben");
        assertEquals("That name is already taken, pick another.", room.rename(a, "ben"));
        assertEquals("Type your name first.", room.rename(a, "   "));
        assertNull(room.rename(a, "Ann Lee"));
        assertEquals("Ann Lee", room.find(a).getName());
        assertEquals("AL", room.find(a).getInitials());
        assertTrue(room.stateJson(a).contains("\"name\":\"Ann Lee\""));
        assertNull(room.join("Ann lee"));                    // the new name is taken now
        assertNotNull(room.join("Ann"));                     // and the old one is free
        assertNull(room.rename(a, "ann lee"));               // capitals only: fine
        assertEquals("ann lee", room.find(a).getName());
    }

    /// The palette: 30 colours, all different, with no white, black or grey
    @org.junit.jupiter.api.Test
    void testPalette() {
        assertEquals(30, PlayerColors.count());
        java.util.HashSet<String> hexes = new java.util.HashSet<>();
        for (int i = 0; i < PlayerColors.count(); i++) {
            assertTrue(hexes.add(PlayerColors.hex(i)));
            assertTrue(PlayerColors.hex(i).matches("#[0-9a-f]{6}"));
        }
        assertEquals("Red", PlayerColors.name(0));
        for (int i = 0; i < PlayerColors.count(); i++) {
            int r = Integer.parseInt(PlayerColors.hex(i).substring(1, 3), 16);
            int g = Integer.parseInt(PlayerColors.hex(i).substring(3, 5), 16);
            int b = Integer.parseInt(PlayerColors.hex(i).substring(5, 7), 16);
            assertTrue(Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 60); // a real colour
            for (int j = 0; j < i; j++) {
                // clearly different from each other, and the extras clearly different from the main six
                assertTrue(PlayerColors.difference(i, j) > (j < PlayerColors.MAIN && i >= PlayerColors.MAIN ? 0.1 : 0.095));
            }
        }
        assertEquals(PlayerColors.LIGHT_INK, PlayerColors.ink(0));   // white on red
        assertEquals(PlayerColors.DARK_INK, PlayerColors.ink(2));    // dark on yellow
        // with every colour taken, colours repeat (least used first)
        Room room = new Room("PARTY");
        for (int i = 0; i < 31; i++) {
            room.join("P" + i);
        }
        java.util.HashMap<Integer, Integer> uses = new java.util.HashMap<>();
        for (Player p : room.getPlayers()) {
            uses.merge(p.getColor(), 1, Integer::sum);
        }
        assertEquals(30, uses.size());                       // the first 30 were all different
    }

    /// Session scores: every point goes to the player's total for that game type, kept across
    /// games; places in each game type give 3/2/1 party points; a type doesn't count with one
    /// player or when everyone's tied
    @org.junit.jupiter.api.Test
    void testSessionScores() {
        Room room = new Room("PARTY");
        TinyGame first = new TinyGame();
        first.title = "GAME A";
        room.setGame(first);
        String a = room.join("Ann");
        String b = room.join("Ben");
        String c = room.join("Cal");
        assertTrue(room.stateJson(a).contains("\"party\":{\"points\":0,\"results\":[]}"));
        room.find(a).addPoints(2, 1);
        room.find(b).addPoints(1, 2);
        room.find(c).joinSession();                                         // played, no points
        assertTrue(room.stateJson(a).contains("{\"points\":3,\"results\":[[\"GAME A\",1,2]]}"));
        assertTrue(room.stateJson(a).contains("{\"points\":1,\"results\":[[\"GAME A\",3,0]]}"));
        TinyGame second = new TinyGame();
        second.title = "GAME B";
        assertTrue(room.setGame(second));                                   // kept across games
        room.find(b).addPoints(500, 3, 1);                                  // a different number for the session
        room.find(c).addPoints(900, 4, 2);
        String json = room.stateJson(b);
        assertTrue(json.contains("{\"points\":4,\"results\":[[\"GAME A\",2,1],[\"GAME B\",2,1]]}"));
        assertTrue(json.contains("{\"points\":4,\"results\":[[\"GAME A\",3,0],[\"GAME B\",1,2]]}"));
        assertTrue(json.contains("{\"points\":3,\"results\":[[\"GAME A\",1,2]]}")); // Ann: no GAME B yet
        assertTrue(room.hostJson("").contains("\"party\":{\"points\":4"));
    }

    /// Leaving: you're remembered for the session (no icon, colour free, not counted in the
    /// limit), stay on the game's scoreboard until it's over, and come back by typing your name,
    /// with your scores; renaming frees your old name
    @org.junit.jupiter.api.Test
    void testLeavingIsRemembered() {
        Room room = new Room("PARTY");
        room.setMaxPlayers(2);
        String a = room.join("Ann");
        String b = room.join("Ben");
        int bensColour = room.find(b).getColor();
        assertTrue(room.leave(b));
        String host = room.hostJson("");
        assertTrue(host.contains("\"name\":\"Ben\",\"status\":\"Left the game\""));
        assertTrue(host.contains("\"color\":\"\",\"initials\":\"B\",\"ink\":\"\""));     // no icon
        assertTrue(host.endsWith("\"left\":true}]}"));                         // at the bottom
        assertTrue(room.stateJson(a).contains("\"away\":[{\"name\":\"Ben\""));  // in the session scores
        assertTrue(room.isNameTaken("ben"));                                 // still his name
        assertEquals("rejoin:Ben", room.checkName(null, "BEN"));
        String c = room.join("Cal");                                         // Ben doesn't count: room for Cal
        assertNotNull(c);
        assertNull(room.joinPlayer("Ben", null, -1).getId());                   // full now: Ben has to wait
        assertTrue(room.kick(c));                                            // kicking = leaving
        String back = room.joinPlayer("Ben", null, -1).getId();
        assertEquals(b, back);                                               // the same Ben
        assertEquals(bensColour, room.find(back).getColor());                // his colour was still free
        assertFalse(room.stateJson(back).contains("\"kicked\":true"));
        assertNull(room.rename(a, "Annie"));
        assertFalse(room.isNameTaken("Ann"));                                 // "Ann" is free again
    }

    /// Someone who leaves mid-game stays on its scoreboards with their score until the game is
    /// over, and gets their score back if they return before then
    @org.junit.jupiter.api.Test
    void testLeavingMidGame() {
        Room room = new Room("PARTY");
        TinyGame tiny = new TinyGame();
        room.setGame(tiny);
        String a = room.join("A");
        String b = room.join("B");
        tiny.playing = true;
        room.find(b).addPoints(7, 1);
        assertTrue(room.leave(b));
        assertTrue(room.stateJson(a).contains("\"gone\":[{\"name\":\"B\",\"total\":7"));
        assertEquals(b, room.joinPlayer("B", null, -1).getId());
        assertEquals(7, room.getWaiting().get(0).getTotalScore());           // back (waiting for the next round) with their score
        assertTrue(room.leave(b));
        tiny.playing = false;                                                // back in the lobby
        assertTrue(room.stateJson(a).contains("\"gone\":[]"));             // off the lists
        assertTrue(room.stateJson(a).contains("\"away\":[{\"name\":\"B\""));
    }

    /// The PARTY GAMES logo: six phones, each showing one of the games' screens (picked at
    /// random, so a game can be on more than one), the six main colours on the player icons once
    /// each, exactly one phone with the Host button instead of Leave, every phone's "?" card (a
    /// screen with data-cell cards) in its own player's colour, and 3 to 6 differently coloured
    /// data-piece shapes on every screen that has them (a map). The screens here are made up, in
    /// the same shape as the games' own screen.svg files (each game's tests check those).
    @org.junit.jupiter.api.Test
    void testSiteLogo() throws java.io.IOException {
        String svg = new String(Resources.read("platform/web/logo.svg"), java.nio.charset.StandardCharsets.UTF_8);
        String cards = "<svg viewBox=\"0 0 96 180\"><!-- cards -->"
                + "<g transform=\"translate(11 46)\" data-cell=\"phone\"><use href=\"#hidden\"/></g>"
                + "<g transform=\"translate(51 46)\" data-cell=\"phone\"><use href=\"#hidden\"/></g>"
                + "<g data-choose=\"phone\"><rect/></g><g data-choose=\"phone\" display=\"none\"><rect/></g>"
                + "<g data-choose=\"phone\" display=\"none\"><rect/></g></svg>";
        String map = "<svg viewBox=\"0 0 96 180\"><rect fill=\"#0f1116\"/>"
                + "<path d=\"M0 0\" fill=\"#3a4150\" data-piece=\"\"/>".repeat(8) + "</svg>";
        List<String> screens = List.of(cards, map);
        java.util.Set<String> main = new java.util.HashSet<>();
        for (int i = 0; i < PlayerColors.MAIN; i++) {
            main.add(PlayerColors.hex(i));
        }
        java.util.Random random = new java.util.Random(5);
        java.util.HashSet<String> mixes = new java.util.HashSet<>();
        java.util.HashSet<Integer> pieceCounts = new java.util.HashSet<>();
        for (int run = 0; run < 80; run++) {
            String out = SiteLogo.draw(svg, screens, random);
            assertFalse(out.contains("data-screen"));                               // every phone filled
            assertEquals(1, out.split("<g data-host=\"p\\d\">", -1).length - 1);   // one host phone
            assertEquals(5, out.split("<g data-leave=\"p\\d\">", -1).length - 1);
            assertEquals(6, out.split("data-initial=\"p\\d\" href=\"#ini-", -1).length - 1);
            StringBuilder mix = new StringBuilder();
            java.util.Set<String> colours = new java.util.HashSet<>();
            for (String phone : out.split("<!-- phone ")) {
                java.util.regex.Matcher icon = java.util.regex.Pattern
                        .compile("<circle data-profile=\"p\\d\" [^>]*?fill=\"(#[0-9a-f]{6})\"").matcher(phone);
                if (!icon.find()) {
                    continue;
                }
                colours.add(icon.group(1));
                if (phone.contains("data-cell=")) {
                    mix.append('H');
                    assertEquals(1, phone.split("data-choose=", -1).length - 1);      // one set of buttons kept
                    assertFalse(phone.contains("<use href=\"#hidden\"/>") && phone.contains("fill=\"" + icon.group(1) + "\"/><use href=\"#person\"/>"));
                } else {
                    mix.append('M');
                    java.util.regex.Matcher piece = java.util.regex.Pattern
                            .compile("fill=\"(#[0-9a-f]{6})\" data-piece").matcher(phone);
                    java.util.List<String> filled = new java.util.ArrayList<>();
                    while (piece.find()) {
                        if (!piece.group(1).equals("#3a4150")) {
                            filled.add(piece.group(1));
                        }
                    }
                    assertTrue(filled.size() >= 3 && filled.size() <= 6);
                    assertEquals(filled.size(), new java.util.HashSet<>(filled).size()); // all different
                    assertTrue(main.containsAll(filled));
                    pieceCounts.add(filled.size());
                }
            }
            assertEquals(main, colours);                                           // the six, once each
            assertEquals(6, mix.length());
            mixes.add(mix.toString());
        }
        assertTrue(mixes.size() > 20);                                             // really random
        assertEquals(java.util.Set.of(3, 4, 5, 6), pieceCounts);
    }

    /// The logo's cards always get all six theme colours once each; the two phone screens
    /// get different colours; anything not marked keeps its colour
    @org.junit.jupiter.api.Test
    void testLogoColours() {
        String svg = "<rect data-shuffle=\"card\" fill=\"#000000\"/>".repeat(6)
                + "<rect data-shuffle=\"screen\" fill=\"#000000\"/>".repeat(2)
                + "<rect fill=\"#0c0d10\"/>";
        java.util.HashSet<String> arrangements = new java.util.HashSet<>();
        java.util.Random random = new java.util.Random(3);
        for (int run = 0; run < 50; run++) {
            String out = LogoColors.shuffle(svg, random);
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("data-shuffle=\"(card|screen)\" fill=\"(#[0-9a-f]{6})\"").matcher(out);
            java.util.List<String> cards = new java.util.ArrayList<>();
            java.util.List<String> screens = new java.util.ArrayList<>();
            while (m.find()) {
                (m.group(1).equals("card") ? cards : screens).add(m.group(2));
            }
            java.util.Set<String> theme = new java.util.HashSet<>();
            for (int i = 0; i < 6; i++) {
                theme.add(PlayerColors.hex(i));
            }
            assertEquals(theme, new java.util.HashSet<>(cards));       // all six, once each
            assertEquals(6, cards.size());
            assertEquals(2, new java.util.HashSet<>(screens).size());  // the two screens differ
            assertTrue(theme.containsAll(screens));
            assertTrue(out.endsWith("<rect fill=\"#0c0d10\"/>"));     // not marked: unchanged
            arrangements.add(String.join(",", cards) + "|" + String.join(",", screens));
        }
        assertTrue(arrangements.size() > 40);                           // really shuffled
    }

    /// A name belonging to an online player is taken; once they're offline (5 seconds), the
    /// phone shows the orange "is in this game" popup and joining takes their spot
    @org.junit.jupiter.api.Test
    void testSameNameDoesntTakeOver() {
        Room room = new Room("PARTY");
        long[] now = {0};
        room.setClock(() -> now[0]);
        String sam = room.join("Sam");
        now[0] = 3000;                                         // Sam's phone asleep for 3 s
        assertNull(room.join("Sam"));                          // still online: name taken
        assertEquals("none", room.checkName(null, "sam"));     // no popup (it's "taken")
        now[0] = 6000;                                         // offline (over 5 seconds)
        assertEquals("rejoin:Sam", room.checkName(null, "SAM")); // orange "Sam is in this game" popup
        assertEquals(sam, room.join("Sam"));                   // that's a real rejoin
    }

    /// Keeping the laptop awake: the right built-in command for each system, always tied to
    /// this program (so the laptop can sleep again once it closes)
    @org.junit.jupiter.api.Test
    void testStayAwakeCommands() {
        java.util.List<String> mac = StayAwake.commandFor("Mac OS X", 123);
        assertEquals(java.util.List.of("caffeinate", "-d", "-i", "-w", "123"), mac);
        java.util.List<String> linux = StayAwake.commandFor("Linux", 123);
        assertEquals("systemd-inhibit", linux.get(0));
        assertTrue(linux.contains("--pid=123"));
        java.util.List<String> win = StayAwake.commandFor("Windows 11", 123);
        assertEquals("powershell", win.get(0));
        String script = new String(java.util.Base64.getDecoder().decode(win.get(win.size() - 1)),
                java.nio.charset.StandardCharsets.UTF_16LE);
        assertTrue(script.contains("SetThreadExecutionState([uint32]2147483651)")); // decimal, not 0x...
        assertTrue(script.endsWith("Wait-Process -Id 123"));
        assertNull(StayAwake.commandFor("Solaris", 123));       // not supported: just skipped
    }

    /// ROOMS ===================================================================
    /// Room codes are 4 letters with no vowels (so they never spell words or clash with
    /// addresses like /ping), and the host key is long and only matches itself
    @org.junit.jupiter.api.Test
    void testRoomCodesAndHostKey() {
        for (int i = 0; i < 200; i++) {
            String code = Room.newCode();
            assertTrue(code.matches("[" + Room.CODE_LETTERS + "]{4}"));
        }
        Room room = new Room("PARTY", "KQXT", "abc123def456abc123def456");
        assertEquals("KQXT", room.getCode());
        assertTrue(room.isHost("abc123def456abc123def456"));
        assertFalse(room.isHost("abc123def456abc123def457"));
        assertFalse(room.isHost(null));
        assertFalse(room.isHost(""));
        assertTrue(room.stateJson("").contains("\"code\":\"KQXT\""));
        assertEquals(24, Room.newSecret().length());
    }

    /// Online: rooms are found by code (any capitals), there's a limit on rooms at once and
    /// on new rooms per person, and rooms have a player limit. On a laptop there's no limit.
    @org.junit.jupiter.api.Test
    void testRoomList() {
        Rooms online = new Rooms("PARTY", true, List.of(TinyGame::new));
        Room a = online.create("1.2.3.4");
        assertSame(a, online.find(a.getCode().toLowerCase()));
        assertNull(online.find("ZZZZ".equals(a.getCode()) ? "ZZZY" : "ZZZZ"));
        for (int i = 1; i < Rooms.NEW_ROOMS_PER_PERSON; i++) {
            assertTrue(online.create("1.2.3.4") != null);
        }
        assertNull(online.create("1.2.3.4"));                // too many from one person
        assertTrue(online.create("5.6.7.8") != null);          // someone else is fine
        while (online.count() < Rooms.MAX_ROOMS) {
            online.create("other-" + online.count());
        }
        assertNull(online.create("9.9.9.9"));                // the server is full
        for (int i = 0; i < Rooms.MAX_PLAYERS; i++) {
            assertTrue(a.join("P" + i) != null);
        }
        Room.JoinResult full = a.joinPlayer("One more", null, -1);
        assertNull(full.getId());
        assertTrue(full.getError().contains("full"));
        Rooms laptop = new Rooms("PARTY", false, List.of(TinyGame::new));
        Room only = laptop.create(null);
        for (int i = 0; i < Rooms.MAX_PLAYERS_LAPTOP; i++) {
            assertTrue(only.join("P" + i) != null);           // 30 players on a laptop...
        }
        assertTrue(only.joinPlayer("One more", null, -1).getError().contains("30")); // ...and no more
        assertTrue(laptop.newGame(0) instanceof TinyGame);
        assertNull(laptop.newGame(1));
        assertTrue(laptop.gamesJson().contains("\"name\":\"Tiny\""));
    }

    /// Waiting for news: answers straight away if the phone is behind, waits while it's up
    /// to date, wakes the moment something changes, and gives up after the wait
    @org.junit.jupiter.api.Test
    void testWaitingForNews() throws Exception {
        Room room = new Room("PARTY");
        String a = room.join("Ann");
        int version = currentVersion(room, a);
        long t0 = System.currentTimeMillis();
        room.awaitState(a, version, 300);                      // nothing changes: waits it out
        assertTrue(System.currentTimeMillis() - t0 >= 250);
        String[] answer = new String[1];
        Thread phone = new Thread(() -> answer[0] = room.awaitState(a, version, 5000));
        phone.start();
        Thread.sleep(200);
        long t1 = System.currentTimeMillis();
        room.join("Ben");                                      // something changes
        phone.join(3000);
        assertTrue(System.currentTimeMillis() - t1 < 1500);    // woke straight away
        assertTrue(answer[0].contains("\"name\":\"Ben\""));
    }

    /// A phone waiting for news counts as online, even long after its last question
    @org.junit.jupiter.api.Test
    void testWaitingPhoneIsOnline() throws Exception {
        long[] now = {0};
        Room room = new Room("PARTY");
        room.setClock(() -> now[0]);
        String a = room.join("Ann");
        int version = currentVersion(room, a);
        Thread phone = new Thread(() -> room.awaitState(a, version, 800));
        phone.start();
        Thread.sleep(150);
        now[0] = 60_000;                                       // a minute later, still waiting
        assertEquals("false", room.hostList().get(0)[4]);
        assertEquals("none", room.checkName("someone", "Ann"));  // so nobody can take Ann's spot
        phone.join(3000);                                      // it just checked in...
        assertEquals("false", room.hostList().get(0)[4]);
        now[0] = 70_000;                                       // ...then went quiet: offline
        assertEquals("true", room.hostList().get(0)[4]);
    }

    /// Online, a room nobody uses closes; phones on it hear straight away (null = closed)
    @org.junit.jupiter.api.Test
    void testAbandonedRoomsClose() throws Exception {
        long[] now = {0};
        Room room = new Room("PARTY");
        room.setClock(() -> now[0]);
        room.touch();
        assertFalse(room.isAbandoned(1000, 10_000));
        now[0] = 2000;
        assertTrue(room.isAbandoned(1000, 10_000));            // empty and quiet
        String a = room.join("Ann");
        now[0] = 5000;
        assertFalse(room.isAbandoned(1000, 10_000));           // someone's in it
        now[0] = 20_000;
        assertTrue(room.isAbandoned(1000, 10_000));            // nobody has asked anything for ages
        String[] answer = {"waiting"};
        int version = currentVersion(room, a);
        Thread phone = new Thread(() -> answer[0] = room.awaitState(a, version, 5000));
        phone.start();
        Thread.sleep(150);
        room.close();
        phone.join(3000);
        assertNull(answer[0]);
        assertTrue(room.isClosed());
    }

    /// The host page's data: the game, its buttons, the players (with their ids, only for
    /// the host), the Sound switch; and the game's buttons can be pressed by their place
    @org.junit.jupiter.api.Test
    void testHostPageData() {
        Room room = new Room("PARTY");
        int[] pressed = {0};
        TinyGame game = new TinyGame() {
            @Override public List<HostButton> getHostButtons() {
                return List.of(new HostButton("Shown", HostButton.ORANGE, () -> true, () -> "Sure?", () -> pressed[0]++),
                               new HostButton("Hidden", HostButton.PURPLE, () -> false, null, () -> pressed[0] += 10));
            }
        };
        room.setGame(game);
        String a = room.join("Ann");
        String json = room.hostJson(",\"extra\":1");
        assertTrue(json.contains("\"label\":\"Shown\",\"colour\":\"orange\",\"visible\":true,\"question\":\"Sure?\""));
        assertTrue(json.contains("\"id\":" + Json.text(a)));
        assertTrue(json.contains("\"sound\":true"));
        assertTrue(json.contains("\"extra\":1"));
        assertFalse(room.stateJson(a).contains(a));            // phones never see ids
        assertTrue(room.pressButton(0));
        assertFalse(room.pressButton(1));                      // hidden: can't be pressed
        assertFalse(room.pressButton(5));
        assertEquals(1, pressed[0]);
        room.setSound(false);
        assertTrue(room.hostJson("").contains("\"sound\":false"));
    }

    /// The real web server: addresses with room codes, the start page, compressed answers,
    /// "not changed" for files the phone has, and host actions only with the key
    @org.junit.jupiter.api.Test
    void testServer() throws Exception {
        Rooms rooms = new Rooms("PARTY", true, List.of(TinyGame::new));
        Room room = rooms.create(null);
        GameServer server = new GameServer(rooms, 0, -1);
        server.start();
        String base = "http://127.0.0.1:" + server.getPort();
        java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient();
        java.util.function.BiFunction<String, String, java.net.http.HttpResponse<byte[]>> get = (path, header) -> {
            try {
                var b = java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + path));
                if (header != null) {
                    String[] kv = header.split(": ", 2);
                    b.header(kv[0], kv[1]);
                }
                return http.send(b.build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
        String code = room.getCode();
        // the page, for the start page, a room and its host page
        assertEquals(200, get.apply("/", null).statusCode());
        assertEquals(200, get.apply("/" + code + "/", null).statusCode());
        assertEquals(200, get.apply("/" + code + "/host", null).statusCode());
        assertEquals(302, get.apply("/" + code.toLowerCase() + "/", null).statusCode()); // to capitals
        // the page is kept by the phone: the same copy again is just "not changed"
        var page = get.apply("/" + code + "/", null);
        String tag = page.headers().firstValue("ETag").orElseThrow();
        assertEquals(304, get.apply("/" + code + "/", "If-None-Match: " + tag).statusCode());
        // compressed for phones that accept it
        var packed = get.apply("/" + code + "/", "Accept-Encoding: gzip");
        assertEquals("gzip", packed.headers().firstValue("Content-Encoding").orElse(""));
        assertTrue(packed.body().length < page.body().length / 2);
        // state, and a room that doesn't exist
        String state = new String(get.apply("/" + code + "/state?since=-1", null).body());
        assertTrue(state.contains("\"code\":\"" + code + "\""));
        assertTrue(new String(get.apply("/BBBB/state", null).body()).contains("noroom")
                || code.equals("BBBB"));
        // host actions need the key
        assertEquals(403, get.apply("/" + code + "/host/state", null).statusCode());
        var host = get.apply("/" + code + "/host/state?key=" + room.getHostKey(), null);
        assertEquals(200, host.statusCode());
        assertTrue(new String(host.body()).contains("\"games\":[{\"name\":\"Tiny\""));
        assertEquals(403, get.apply("/" + code + "/host/pick?game=0&key=wrong", null).statusCode());
        assertEquals(200, get.apply("/" + code + "/host/pick?game=0&key=" + room.getHostKey(), null).statusCode());
        assertEquals("Tiny", room.getGame().getName());
        // a QR code picture, and making a new room (online)
        assertTrue(new String(get.apply("/qr.svg?t=hello", null).body()).startsWith("<svg"));
        var made = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/new"))
                .POST(java.net.http.HttpRequest.BodyPublishers.noBody()).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertTrue(made.body().matches("\\{\"code\":\"[A-Z]{4}\",\"key\":\"[0-9a-f]{24}\"\\}"));
        assertEquals(2, rooms.count());
    }

    /** @return the room's version right now (what an up-to-date phone has). */
    private static int currentVersion(Room room, String id) {
        String json = room.stateJson(id);
        return Integer.parseInt(json.replaceAll("^\\{\"version\":(\\d+).*$", "$1"));
    }
}
