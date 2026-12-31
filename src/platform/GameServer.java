// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.nayuki.qrcodegen.QrCode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

/**
 * The web server phones (and the host page) talk to. Uses Java's built-in web server, so no
 * libraries are needed.
 * <p>
 * Addresses start with the room's code, e.g. /KQXT/state. The server handles what every
 * game shares itself: the page, the game's own phone files, checking the state, joining and
 * leaving, and the host page's buttons (only with the room's secret host key). Every other
 * action (like /KQXT/guess) is passed to that room's game.
 * <p>
 * To use as little data as possible (and feel quicker): phones wait for news instead of
 * asking every second (see Room.awaitState), text is sent compressed, and the page's files
 * are kept on the phone until they change.
 */
public class GameServer {
    /// CLASS ATTRIBUTES ===================================================================
    private static final int MAX_TEXT_BYTES = 1000; // a typed name
    private static final String PAGE = "platform/web/index.html";
    private static final String SITE_LOGO = "platform/web/logo.svg"; // the PARTY GAMES logo (see SiteLogo)
    // the only files phones can ask for from a game's folder (see Game.getFolder)
    private static final Set<String> GAME_FILES = Set.of("phone.js", "phone.css", "logo.svg");
    // a game's own data and pictures: e.g. map-world.json or flags/fr.svg (letters, digits and
    // dashes only, so nothing outside the game's folder can be asked for)
    private static final Pattern GAME_DATA = Pattern.compile("^(flags/)?[a-z0-9-]+\\.(json|svg)$");
    // a room code at the start of the address, e.g. /KQXT/state (codes have no vowels, so
    // they never clash with other addresses like /ping)
    private static final Pattern ROOM_PATH = Pattern.compile(
            "^/([" + Room.CODE_LETTERS + Room.CODE_LETTERS.toLowerCase() + "]{" + Room.CODE_LENGTH + "})(/.*)?$");
    private static final long NEWS_WAIT_MS = 8000; // phones wait this long for news, then ask again
    private static final int REQUESTS_PER_MINUTE = 1500; // online: per address (a whole Wi-Fi shares one)

    private final Rooms rooms;
    private final int preferredPort;
    private final int backupPort;
    private int port;
    private InternetLink link;      // laptop only: the Cloudflare link (null online)
    private Runnable onEndSession;  // laptop only: the host page's End session button
    private final java.util.Random random = new java.util.Random(); // for the logo's colours
    private final Map<String, int[]> requestCounts = new HashMap<>(); // online: per address, this minute
    private long countsMinute = 0;

    ///CONSTRUCTORS ===================================================================
    /**
     * @param rooms every room on this server.
     * @param port the port to use.
     * @param backupPort used if that port is taken or not allowed (laptop; -1 for none).
     */
    public GameServer(Rooms rooms, int port, int backupPort) {
        this.rooms = rooms;
        this.preferredPort = port;
        this.backupPort = backupPort;
    }

    /// METHODS ===================================================================
    /**
     * Starts the web server and the games' timer.
     * Online it listens to everyone; on a laptop, only to this laptop (Cloudflare's link
     * connects from here), so nobody else on the laptop's Wi-Fi can get in around it.
     * @throws IOException if neither port can be used.
     */
    public void start() throws IOException {
        InetAddress where = this.rooms.isOnline() ? null : InetAddress.getLoopbackAddress();
        HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress(where, this.preferredPort), 0);
            this.port = this.preferredPort;
        } catch (IOException e) {
            if (this.backupPort < 0) {
                throw e;
            }
            System.out.println("Port " + this.preferredPort + " is busy or needs admin rights, using "
                    + this.backupPort + " instead.");
            server = HttpServer.create(new InetSocketAddress(where, this.backupPort), 0);
            this.port = this.backupPort;
        }
        this.port = server.getAddress().getPort(); // the real port (if 0 was asked for: any free one)
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newCachedThreadPool()); // one thread per request
        server.start();
        final HttpServer running = server;
        Runtime.getRuntime().addShutdownHook(new Thread(() -> running.stop(0)));

        // for anything on a timer, like a "round ends in 3 seconds" countdown
        ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "game-tick");
            t.setDaemon(true);
            return t;
        });
        ticker.scheduleAtFixedRate(() -> this.rooms.all().forEach(Room::tick), 200, 200, TimeUnit.MILLISECONDS);
        ticker.scheduleAtFixedRate(this.rooms::closeAbandoned, 60, 60, TimeUnit.SECONDS);
        System.out.println(this.rooms.getSiteTitle() + " server is running on port " + this.port + ".");
    }

    /**
     * Handles every request. The address says which room and what to do.
     * @param ex the request and its response.
     */
    private void handle(HttpExchange ex) {
        try {
            String path = ex.getRequestURI().getPath();
            Map<String, String> query = parseQuery(ex.getRequestURI().getRawQuery());
            if (this.rooms.isOnline() && this.tooMany(clientAddress(ex))) {
                this.send(ex, Response.text(429, "Too many requests. Wait a moment and try again."));
                return;
            }
            Matcher m = ROOM_PATH.matcher(path);
            if (m.matches()) {
                String code = m.group(1).toUpperCase();
                String rest = m.group(2) == null ? "" : m.group(2);
                if (!code.equals(m.group(1)) || rest.isEmpty()) {
                    this.redirect(ex, "/" + code + "/" + (rest.isEmpty() ? "" : rest.substring(1)));
                    return;
                }
                this.handleRoom(ex, this.rooms.find(code), rest, query);
            } else {
                this.handleSite(ex, path, query);
            }
        } catch (Exception e) {
            e.printStackTrace();
            try {
                this.send(ex, Response.text(500, "Server error"));
            } catch (IOException ignored) {
                // phone already disconnected
            }
        } finally {
            ex.close();
        }
    }

    /**
     * Addresses without a room code: the start page, making a room, QR codes.
     */
    private void handleSite(HttpExchange ex, String path, Map<String, String> query) throws IOException {
        switch (path) {
            case "/", "/index.html" -> {
                if (!this.rooms.isOnline() && !this.rooms.all().isEmpty()) {
                    // laptop: the one room (players who open the link without the code)
                    this.redirect(ex, "/" + this.rooms.all().get(0).getCode() + "/");
                } else {
                    this.sendPage(ex); // online: the start page (Host a game, or type a code)
                }
            }
            case "/info" -> this.send(ex, Response.json("{\"online\":" + this.rooms.isOnline()
                    + ",\"site\":" + Json.text(this.rooms.getSiteTitle()) + "}"));
            case "/ping" -> this.send(ex, Response.text(200, "ok")); // the tunnel check uses this
            case "/new" -> {
                if (!this.rooms.isOnline() || !"POST".equals(ex.getRequestMethod())) {
                    this.send(ex, Response.notFound());
                    return;
                }
                Room room = this.rooms.create(clientAddress(ex));
                if (room == null) {
                    this.send(ex, Response.text(503, "Too many games are running right now. Try again in a few minutes."));
                } else {
                    this.send(ex, Response.json("{\"code\":" + Json.text(room.getCode())
                            + ",\"key\":" + Json.text(room.getHostKey()) + "}"));
                }
            }
            case "/qr.svg" -> this.sendQr(ex, query.getOrDefault("t", ""));
            case "/logo.svg" -> this.sendSiteLogo(ex);
            default -> {
                // a game's logo for the host page's game picker, e.g. /logo/0.svg
                if (path.startsWith("/logo/") && path.endsWith(".svg")) {
                    this.sendPickerLogo(ex, toInt(path.substring(6, path.length() - 4)));
                } else {
                    this.send(ex, Response.notFound());
                }
            }
        }
    }

    /**
     * Addresses in a room, e.g. /KQXT/state. rest is the part after the code.
     */
    private void handleRoom(HttpExchange ex, Room room, String rest, Map<String, String> query) throws IOException {
        if (rest.equals("/") || rest.equals("/host") || rest.equals("/screen")) {
            this.sendPage(ex); // the page shows "no game with that code" if the room is gone
            return;
        }
        if (room == null || room.isClosed()) {
            this.send(ex, Response.json("{\"noroom\":true}"));
            return;
        }
        room.touch();
        String id = query.getOrDefault("id", "");
        if (rest.startsWith("/host/")) {
            this.handleHost(ex, room, rest.substring("/host".length()), query);
            return;
        }
        switch (rest) {
            case "/state" -> {
                String json = room.awaitState(id, toInt(query.get("since")), NEWS_WAIT_MS);
                if (json != null && "1".equals(query.get("screen"))) {
                    // the TV screen shows a QR code to join, so it needs the join link too, and
                    // the games (shown while the host picks one)
                    json = json.substring(0, json.length() - 1) + ",\"online\":" + this.rooms.isOnline()
                            + ",\"games\":" + this.rooms.gamesJson()
                            + (this.link == null ? "" : this.link.json()) + "}";
                }
                this.send(ex, Response.json(json == null ? "{\"noroom\":true}" : json));
            }
            case "/join" -> this.join(ex, room, query);
            case "/leave" -> this.send(ex, Response.result(room.leave(id)));
            case "/rename" -> {
                String error = room.rename(id, this.readText(ex));
                this.send(ex, error == null ? Response.result(true) : Response.text(409, error));
            }
            case "/checkname" -> this.send(ex, Response.text(200, room.checkName(id, this.readText(ex))));
            case "/color" -> this.send(ex, room.setColor(id, toInt(query.get("c")))
                    ? Response.result(true)
                    : Response.text(409, "That colour isn't available any more. Pick another one."));
            default -> {
                if (rest.startsWith("/game/")) {
                    this.sendGameFile(ex, room, rest.substring("/game/".length()));
                } else {
                    this.send(ex, room.handle(this.readRequest(ex, room, rest, query), id));
                }
            }
        }
    }

    /**
     * The host page's buttons. Every one needs the room's secret host key.
     */
    private void handleHost(HttpExchange ex, Room room, String action, Map<String, String> query) throws IOException {
        if (!room.isHost(query.get("key"))) {
            this.send(ex, Response.text(403, "Only the host can do that."));
            return;
        }
        switch (action) {
            case "/state" -> {
                String extra = ",\"online\":" + this.rooms.isOnline()
                        + ",\"games\":" + this.rooms.gamesJson()
                        + (this.link == null ? "" : this.link.json());
                this.send(ex, Response.json(room.hostJson(extra)));
            }
            case "/pick" -> {
                Game game = this.rooms.newGame(toInt(query.get("game")));
                this.send(ex, Response.result(game != null && room.setGame(game)));
            }
            case "/change" -> this.send(ex, Response.result(room.setGame(null)));
            case "/kick" -> this.send(ex, Response.result(room.kick(query.get("player"))));
            case "/end" -> {
                room.hostEndGame();
                this.send(ex, Response.result(true));
            }
            case "/button" -> this.send(ex, Response.result(room.pressButton(toInt(query.get("i")))));
            case "/sound" -> {
                room.setSound("on".equals(query.get("to")));
                this.send(ex, Response.result(true));
            }
            case "/retrylink" -> {
                if (this.link != null) {
                    this.link.start();
                }
                this.send(ex, Response.result(this.link != null));
            }
            case "/endsession" -> {
                this.send(ex, Response.result(this.onEndSession != null));
                if (this.onEndSession != null) {
                    // after the answer has gone, so the host page can say "Session ended"
                    new Thread(() -> {
                        try {
                            Thread.sleep(500);
                        } catch (InterruptedException ignored) {
                            // end anyway
                        }
                        this.onEndSession.run();
                    }, "end-session").start();
                }
            }
            default -> this.send(ex, Response.notFound());
        }
    }

    /**
     * Adds a player with the name and colour they picked.
     * @param query the address's values (key = the phone's one-time join code,
     *              color = the colour they picked, or -1 for random).
     */
    private void join(HttpExchange ex, Room room, Map<String, String> query) throws IOException {
        String name = this.readText(ex);
        int color = -1; // random
        try {
            color = Integer.parseInt(query.getOrDefault("color", "-1"));
        } catch (NumberFormatException ignored) {
            // not a number: random colour
        }
        Room.JoinResult result = room.joinPlayer(name, query.get("key"), color);
        if (result.getId() == null) {
            this.send(ex, Response.text(409, result.getError()));
        } else {
            this.send(ex, Response.json("{\"id\":" + Json.text(result.getId()) + "}"));
        }
    }

    private String readText(HttpExchange ex) throws IOException {
        return new String(ex.getRequestBody().readNBytes(MAX_TEXT_BYTES), StandardCharsets.UTF_8);
    }

    /**
     * Reads everything the phone sent, before the game is asked (and before the room's
     * lock is taken), so a slow upload never holds up the other phones.
     */
    private Request readRequest(HttpExchange ex, Room room, String path, Map<String, String> query) throws IOException {
        Game game = room.getGame();
        int max = game == null ? MAX_TEXT_BYTES : Math.max(MAX_TEXT_BYTES, room.read(game::getMaxUploadBytes));
        byte[] body = ex.getRequestBody().readNBytes(max + 1);
        boolean tooBig = body.length > max;
        String type = ex.getRequestHeaders().getFirst("Content-Type");
        type = type == null ? "" : type.split(";")[0].trim().toLowerCase();
        return new Request(path, query, tooBig ? new byte[0] : body, type, tooBig);
    }

    /// FILES ===================================================================
    /** Sends the page (the start page, the player screens and the host page are all one page). */
    private void sendPage(HttpExchange ex) throws IOException {
        this.send(ex, new Response(200, Resources.read(PAGE), "text/html; charset=utf-8", "no-cache"));
    }

    /**
     * Sends one of a room's game's phone files (its screens, styles or logo).
     * @param name e.g. "phone.js".
     */
    private void sendGameFile(HttpExchange ex, Room room, String name) throws IOException {
        Game game = room.getGame();
        if (game == null || !(GAME_FILES.contains(name) || GAME_DATA.matcher(name).matches())) {
            this.send(ex, Response.notFound());
            return;
        }
        this.sendFolderFile(ex, game, game.getFolder(), name);
    }

    /**
     * The PARTY GAMES logo: six phones, each showing one of the games at random (each game's
     * screen.svg), filled in fresh every time it loads (see SiteLogo).
     */
    private void sendSiteLogo(HttpExchange ex) throws IOException {
        java.util.ArrayList<String> screens = new java.util.ArrayList<>();
        for (String folder : this.rooms.gameFolders()) {
            try {
                screens.add(new String(Resources.read(folder + "/screen.svg"), StandardCharsets.UTF_8));
            } catch (IOException e) {
                // a game without a phone screen picture just doesn't show up in the logo
            }
        }
        String svg = new String(Resources.read(SITE_LOGO), StandardCharsets.UTF_8);
        String logo = SiteLogo.draw(svg, screens, this.random);
        this.send(ex, new Response(200, logo.getBytes(StandardCharsets.UTF_8), "image/svg+xml", null));
    }

    /** A game's logo for the host page's game picker (by its place in the list). */
    private void sendPickerLogo(HttpExchange ex, int index) throws IOException {
        java.util.List<String> folders = this.rooms.gameFolders();
        if (index < 0 || index >= folders.size()) {
            this.send(ex, Response.notFound());
            return;
        }
        this.sendFolderFile(ex, this.rooms.sampleGame(index), folders.get(index), "logo.svg");
    }

    private void sendFolderFile(HttpExchange ex, Game game, String folder, String name) throws IOException {
        byte[] data;
        try {
            data = Resources.read(folder + "/" + name);
        } catch (IOException e) {
            this.send(ex, Response.notFound()); // e.g. no logo: the title text shows instead
            return;
        }
        String type = name.endsWith(".js") ? "text/javascript; charset=utf-8"
                    : name.endsWith(".css") ? "text/css; charset=utf-8"
                    : name.endsWith(".json") ? "application/json; charset=utf-8" : "image/svg+xml";
        if (name.equals("logo.svg")) {
            // a fresh shuffle every time the logo loads (see LogoColors), so it isn't kept
            String svg = new String(data, StandardCharsets.UTF_8);
            String logo = game != null ? game.drawLogo(svg, this.random) : LogoColors.shuffle(svg, this.random);
            this.send(ex, new Response(200, logo.getBytes(StandardCharsets.UTF_8), type, null));
            return;
        }
        this.send(ex, new Response(200, data, type, "no-cache")); // kept, but checked for changes
    }

    /**
     * A QR code as a picture (SVG), for the host page.
     * @param text what the QR code says (the join link).
     */
    private void sendQr(HttpExchange ex, String text) throws IOException {
        if (text.isEmpty() || text.length() > 300) {
            this.send(ex, Response.notFound());
            return;
        }
        QrCode qr = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
        int border = 2;
        int size = qr.size + border * 2;
        StringBuilder path = new StringBuilder();
        for (int y = 0; y < qr.size; y++) {
            for (int x = 0; x < qr.size; x++) {
                if (qr.getModule(x, y)) {
                    path.append('M').append(x + border).append(',').append(y + border).append("h1v1h-1z");
                }
            }
        }
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + size + " " + size
                + "\" shape-rendering=\"crispEdges\"><rect width=\"100%\" height=\"100%\" fill=\"#fff\"/>"
                + "<path d=\"" + path + "\" fill=\"#000\"/></svg>";
        this.send(ex, new Response(200, svg.getBytes(StandardCharsets.UTF_8), "image/svg+xml", "public, max-age=86400"));
    }

    /// SENDING ===================================================================
    /**
     * Sends a response. Text is compressed (gzip) for phones that accept it, and files the
     * phone may keep ("no-cache") get a fingerprint (ETag): if the phone already has this
     * exact copy, only a tiny "not changed" (304) is sent.
     * @param r what to send.
     */
    private void send(HttpExchange ex, Response r) throws IOException {
        byte[] body = r.getBody();
        var headers = ex.getResponseHeaders();
        headers.set("Content-Type", r.getType());
        headers.set("X-Content-Type-Options", "nosniff"); // browsers trust the type
        headers.set("Cache-Control", r.getCacheControl() == null ? "no-store" : r.getCacheControl());
        if ("no-cache".equals(r.getCacheControl()) && r.getCode() == 200) {
            String tag = "\"" + fingerprint(body) + "\"";
            headers.set("ETag", tag);
            String has = ex.getRequestHeaders().getFirst("If-None-Match");
            if (tag.equals(has)) {
                ex.sendResponseHeaders(304, -1);
                return;
            }
        }
        String accepts = ex.getRequestHeaders().getFirst("Accept-Encoding");
        boolean text = r.getType().startsWith("text/") || r.getType().startsWith("application/json")
                || r.getType().startsWith("image/svg");
        if (text && body.length > 600 && accepts != null && accepts.contains("gzip")) {
            ByteArrayOutputStream packed = new ByteArrayOutputStream();
            try (GZIPOutputStream gz = new GZIPOutputStream(packed)) {
                gz.write(body);
            }
            body = packed.toByteArray();
            headers.set("Content-Encoding", "gzip");
            headers.set("Vary", "Accept-Encoding");
        }
        ex.sendResponseHeaders(r.getCode(), body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            try (OutputStream out = ex.getResponseBody()) {
                out.write(body);
            }
        }
    }

    private void redirect(HttpExchange ex, String to) throws IOException {
        ex.getResponseHeaders().set("Location", to);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(302, -1);
    }

    private static String fingerprint(byte[] body) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(body);
            return HexFormat.of().formatHex(hash, 0, 12);
        } catch (Exception e) {
            return Integer.toHexString(java.util.Arrays.hashCode(body));
        }
    }

    /// LIMITS (online) ===================================================================
    /**
     * Counts requests per address each minute; too many and it's refused for the rest of
     * the minute. A whole Wi-Fi (e.g. a school's) can share one address, so it's generous.
     * @param who the address.
     * @return true if this address has asked too much this minute.
     */
    private synchronized boolean tooMany(String who) {
        long minute = System.currentTimeMillis() / 60_000;
        if (minute != this.countsMinute) {
            this.countsMinute = minute;
            this.requestCounts.clear();
        }
        return ++this.requestCounts.computeIfAbsent(who, k -> new int[1])[0] > REQUESTS_PER_MINUTE;
    }

    /**
     * Who's asking. Online, the hosting service passes the phone's real address along in
     * X-Forwarded-For (the first one is the phone's).
     */
    private static String clientAddress(HttpExchange ex) {
        String forwarded = ex.getRequestHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return ex.getRemoteAddress().getAddress().getHostAddress();
    }

    /// HELPERS ===================================================================
    /**
     * Splits "id=abc&choice=2" into a map.
     * @param raw the query part of the address.
     * @return the keys and values.
     */
    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> map = new HashMap<>();
        if (raw == null) {
            return map;
        }
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String key = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
                String value = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                map.put(key, value);
            }
        }
        return map;
    }

    private static int toInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return -1;
        }
    }

    /// SETTERS & GETTERS ===================================================================
    /** @return the port the server is using. */
    public int getPort() {return this.port;}

    /** Laptop: the internet link, so the host page can show how it's going (and Try again). */
    public void setLink(InternetLink link) {this.link = link;}

    /** Laptop: what the host page's End session button does. */
    public void setOnEndSession(Runnable onEndSession) {this.onEndSession = onEndSession;}
}
