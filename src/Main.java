// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

import games.headbands.HeadbandsGame;
import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.function.Supplier;
import platform.Game;
import platform.GameServer;
import platform.InternetLink;
import platform.Room;
import platform.Rooms;
import platform.StayAwake;

/**
 * Starts Party Games, in one of two ways:
 * <ul>
 *   <li><b>Laptop</b> (pressing Run, or double-clicking the program): starts the server and a
 *       free Cloudflare internet link, keeps the laptop awake, and opens the host page in
 *       the laptop's browser. One room, made straight away.</li>
 *   <li><b>Online</b> ("online" after the program's name, which the Dockerfile does on
 *       Render): a website where anyone can tap Host a game and get a room with a code.</li>
 * </ul>
 * The code is in two tiers:
 * <ul>
 *   <li>platform: everything games share (server, rooms, joining, host page, phone page)</li>
 *   <li>games: one folder per game, with only that game's rules and screens</li>
 * </ul>
 */
class Main {
    /// CLASS ATTRIBUTES ===================================================================
    // reassign these to fit your specifications
    static final String TITLE = "PARTY GAMES"; // shown on the game picker (each game has its own title)
    static final int PORT = 80;                // laptop: 80 means the address has no port number
    static final int BACKUP_PORT = 7070;       // laptop: used if port 80 is taken or not allowed
    static final boolean USE_INTERNET = true;  // laptop: share over the internet with Cloudflare
    static final String CLOUDFLARED = "";      // laptop: leave blank to find it, or the full path to cloudflared
    static final boolean OPEN_BROWSER = true;  // laptop: open the host page by itself

    // every game the host can pick, in the order they show on the game picker.
    // To add a game: make its folder in src/games, then add it here.
    static final List<Supplier<Game>> GAMES = List.of(
            HeadbandsGame::new
    );

    /// METHODS ===================================================================
    /**
     * The laptop version: one room, the Cloudflare link, and the host page in the browser.
     * @throws IOException if the server can't start.
     */
    static void startLaptop() throws IOException {
        Rooms rooms = new Rooms(TITLE, false, GAMES);
        Room room = rooms.create(null);
        GameServer server = new GameServer(rooms, PORT, BACKUP_PORT);
        server.start();
        String here = "http://localhost" + (server.getPort() == 80 ? "" : ":" + server.getPort());

        InternetLink link = null;
        if (USE_INTERNET) {
            link = new InternetLink(CLOUDFLARED, server.getPort());
            server.setLink(link);
            link.start();
        }
        final InternetLink running = link;
        server.setOnEndSession(() -> {
            System.out.println("The host ended the session.");
            if (running != null) {
                running.stop();
            }
            System.exit(0);
        });

        // no sleeping (laptop or screen) while the game is running; back to normal on close
        System.out.println(StayAwake.start()
                ? "Keeping this laptop and its screen awake while the game is running."
                : "Couldn't stop this laptop from sleeping: check its sleep settings for long games.");

        // the host page, with the secret host key after the # (the # part never leaves the laptop)
        String hostPage = here + "/" + room.getCode() + "/host#key=" + room.getHostKey();
        System.out.println("Host page: " + hostPage);
        System.out.println("Testing on this laptop: open " + here + "/" + room.getCode()
                + "/ in 2 or more browser tabs (one per player).");
        if (OPEN_BROWSER) {
            openBrowser(hostPage);
        }
    }

    /**
     * The online version (e.g. on Render): a website where anyone can host a room.
     * @throws IOException if the server can't start.
     */
    static void startOnline() throws IOException {
        int port = 10000; // Render's usual port, if it doesn't say
        try {
            port = Integer.parseInt(System.getenv().getOrDefault("PORT", "10000"));
        } catch (NumberFormatException ignored) {
            // keep the usual port
        }
        GameServer server = new GameServer(new Rooms(TITLE, true, GAMES), port, -1);
        server.start();
    }

    /**
     * Opens an address in the laptop's default browser (Chrome, Safari, Edge...).
     * If it can't, the address is in the Run window to open by hand.
     * @param address the address.
     */
    static void openBrowser(String address) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(address));
                return;
            }
        } catch (Exception e) {
            // try the system's own command below
        }
        String os = System.getProperty("os.name", "").toLowerCase();
        try {
            if (os.contains("win")) {
                new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", address).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", address).start();
            } else {
                new ProcessBuilder("xdg-open", address).start();
            }
        } catch (IOException e) {
            System.out.println("Open the host page in a browser: " + address);
        }
    }

    /// RUN ===================================================================
    public static void main(String[] args) throws IOException {
        if (args.length > 0 && args[0].equalsIgnoreCase("online")) {
            startOnline();
        } else {
            startLaptop();
        }
    }
}
