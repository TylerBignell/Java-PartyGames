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

        @Override public String getName() {return "Tiny";}
        @Override public String getTitle() {return "TINY";}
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
        @Override public String getHostStatus() {return this.playing ? "Playing" : "Lobby";}
        @Override public PlayerStatus getStatus(Player p) {return new PlayerStatus("Here", PlayerStatus.GREEN);}
        @Override public List<HostButton> getHostButtons() {return List.of();}
        @Override public String getEndGameQuestion() {return "End?";}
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
        assertTrue(json.contains("{\"name\":\"A\",\"total\":0,\"reached\":0,\"color\":"));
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

    /// The first 6 colours are used first; the next 6 only unlock once those are all taken
    @org.junit.jupiter.api.Test
    void testColourStages() {
        Room room = new Room("PARTY");
        java.util.HashSet<Integer> used = new java.util.HashSet<>();
        for (int i = 0; i < 6; i++) {
            String id = room.join("P" + i);                  // random colours
            int c = room.find(id).getColor();
            assertTrue(c >= 0 && c < 6);                     // always from stage 1
            assertTrue(used.add(c));                         // never a repeat
        }
        assertEquals(List.of(6, 7, 8, 9, 10, 11), PlayerColors.open(room.getPlayers())); // stage 2 open
        String seventh = room.join("P6");
        assertTrue(room.find(seventh).getColor() >= 6);

        // someone leaves: their stage 1 colour is the only one offered again
        Player first = room.getPlayers().get(0);
        int freed = first.getColor();
        room.leave(first.getId());
        assertEquals(List.of(freed), PlayerColors.open(room.getPlayers()));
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
        assertNull(room.joinPlayer("B", null, 7).getId());  // stage 2 isn't open yet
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
        assertTrue(room.stateJson(a).contains("\"openColors\":[0,1,3,4,5]".replace("1,", "")));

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

    /// The palette: 30 colours, all different, each stage chosen in order
    @org.junit.jupiter.api.Test
    void testPalette() {
        assertEquals(30, PlayerColors.count());
        java.util.HashSet<String> hexes = new java.util.HashSet<>();
        for (int i = 0; i < PlayerColors.count(); i++) {
            assertTrue(hexes.add(PlayerColors.hex(i)));
            assertTrue(PlayerColors.hex(i).matches("#[0-9a-f]{6}"));
        }
        assertEquals("Red", PlayerColors.name(0));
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

    /// The real Headbands logo has its six cards marked, and two little cards on each phone
    @org.junit.jupiter.api.Test
    void testHeadbandsLogoMarked() throws Exception {
        String svg = new String(Resources.read("games/headbands/logo.svg"), java.nio.charset.StandardCharsets.UTF_8);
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
        String svg = new String(Resources.read("games/headbands/logo.svg"), java.nio.charset.StandardCharsets.UTF_8);
        java.util.regex.Pattern cell = java.util.regex.Pattern.compile(
                "data-cell=\"(phone[12])\">(?:<rect[^>]*fill=\"(#[0-9a-f]{6})\"/><use href=\"#person\"/>|(<use href=\"#hidden\"/>))</g>");
        java.util.Random random = new java.util.Random(11);
        int questionMarks = 0;
        int sameRow = 0;
        java.util.Set<String> phone1Looks = new java.util.HashSet<>();
        for (int run = 0; run < 600; run++) {
            String out = LogoColors.shuffle(svg, random);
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
        String svg = new String(Resources.read("games/headbands/logo.svg"), java.nio.charset.StandardCharsets.UTF_8);
        java.util.Set<String> combos = new java.util.HashSet<>();
        java.util.Random random = new java.util.Random(5);
        for (int run = 0; run < 100; run++) {
            String out = LogoColors.shuffle(svg, random);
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
        String svg = new String(Resources.read("games/headbands/logo.svg"), java.nio.charset.StandardCharsets.UTF_8);
        java.util.Set<Integer> mysterySpots = new java.util.HashSet<>();
        java.util.Random random = new java.util.Random(9);
        java.util.regex.Pattern face = java.util.regex.Pattern.compile("<g data-face=\"card\"[^>]*>(.*?)</g>",
                java.util.regex.Pattern.DOTALL);
        for (int run = 0; run < 200; run++) {
            String out = LogoColors.shuffle(svg, random);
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
        for (int i = 0; i < 40; i++) {
            assertTrue(only.join("P" + i) != null);           // no player limit on a laptop
        }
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
