// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Puts the game on the internet with a free Cloudflare Quick Tunnel, so players can join from
 * any connection (mobile data, school Wi-Fi...) without being on the same network as the host.
 * Runs the cloudflared program in the background and reads the public address it prints,
 * e.g. https://seasonal-deck-organisms-sf.trycloudflare.com
 * The address is random and changes every time the server starts (the QR code handles that).
 */
public class CloudflareTunnel {
    /// CLASS ATTRIBUTES ===================================================================
    public static final long TIMEOUT_MS = 30_000; // give up if no address after 30 seconds

    // the address cloudflared prints for the game (but not its own api.trycloudflare.com)
    private static final Pattern ADDRESS = Pattern.compile("https://[a-z0-9-]+\\.trycloudflare\\.com");

    private volatile Process process;
    private volatile boolean finished = false; // true once we've reported success or failure

    /// METHODS ===================================================================
    /**
     * Starts cloudflared in the background. Exactly one of the two callbacks is called.
     * @param port the port the game server is running on.
     * @param onReady called with the public address as soon as cloudflared prints it.
     * @param onConnected called once cloudflared says the tunnel is connected to Cloudflare.
     * @param onFailed called with a short reason if it can't start.
     */
    public void start(int port, Consumer<String> onReady, Runnable onConnected, Consumer<String> onFailed) {
        Thread reader = new Thread(() -> this.run(port, onReady, onConnected, onFailed), "cloudflared");
        reader.setDaemon(true);
        reader.start();

        // if nothing happens in 30 seconds, give up (the host page offers Try again)
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(TIMEOUT_MS);
            } catch (InterruptedException e) {
                return;
            }
            if (this.report()) {
                this.stop();
                onFailed.accept("Cloudflare didn't respond in time.");
            }
        }, "cloudflared-timeout");
        watchdog.setDaemon(true);
        watchdog.start();

        // close cloudflared when the game closes
        Runtime.getRuntime().addShutdownHook(new Thread(this::stop));
    }

    /**
     * Launches cloudflared and watches its output for the public address.
     */
    private void run(int port, Consumer<String> onReady, Runnable onConnected, Consumer<String> onFailed) {
        for (String candidate : candidates()) {
            try {
                ProcessBuilder pb = new ProcessBuilder(candidate, "tunnel", "--no-autoupdate",
                        "--url", "http://127.0.0.1:" + port); // the server only listens on this laptop
                pb.redirectErrorStream(true); // cloudflared prints to the error stream
                this.process = pb.start();
                break;
            } catch (IOException e) {
                // not found here, try the next place
            }
        }
        if (this.process == null) {
            if (this.report()) {
                onFailed.accept("cloudflared isn't installed (see README).");
            }
            return;
        }

        String lastLine = "";
        boolean connected = false;
        try (BufferedReader out = new BufferedReader(new InputStreamReader(this.process.getInputStream()))) {
            String line;
            // keep reading until cloudflared closes, otherwise its output backs up and it freezes
            while ((line = out.readLine()) != null) {
                lastLine = line;
                if (!connected && line.contains("Registered tunnel connection")) {
                    connected = true;
                    onConnected.run();
                }
                Matcher m = ADDRESS.matcher(line);
                while (m.find()) {
                    String found = m.group();
                    if (!found.equals("https://api.trycloudflare.com") && this.report()) {
                        onReady.accept(found);
                    }
                }
            }
        } catch (IOException e) {
            // cloudflared was stopped
        }
        if (this.report()) {
            onFailed.accept("cloudflared stopped: " + lastLine);
        }
    }

    /**
     * Makes sure only the first result (success, failure, or timeout) gets reported.
     * @return true the first time it's called.
     */
    private synchronized boolean report() {
        if (this.finished) {
            return false;
        }
        this.finished = true;
        return true;
    }

    /**
     * Waits until the new address actually works from the internet. Cloudflare prints the
     * address before it's ready, and a phone that scans too early gets an error page (and
     * may remember that failure for a while). So this keeps asking the game's /ping page
     * through the public address until it answers twice in a row.
     * @param publicUrl the trycloudflare.com address.
     * @param maxWaitMs give up after this long.
     * @return true if it answered, false if it never did in time.
     */
    public static boolean waitUntilReachable(String publicUrl, long maxWaitMs) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        HttpRequest ping = HttpRequest.newBuilder(URI.create(publicUrl + "/ping"))
                .timeout(Duration.ofSeconds(5)).GET().build();
        long giveUp = System.currentTimeMillis() + maxWaitMs;
        int inARow = 0;
        while (System.currentTimeMillis() < giveUp) {
            try {
                HttpResponse<String> r = client.send(ping, HttpResponse.BodyHandlers.ofString());
                inARow = (r.statusCode() == 200 && r.body().startsWith("ok")) ? inARow + 1 : 0;
            } catch (Exception e) {
                inARow = 0; // not reachable yet
            }
            if (inARow >= 2) {
                return true;
            }
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                return false;
            }
        }
        return false;
    }

    /** Closes cloudflared. */
    public void stop() {
        Process p = this.process;
        if (p != null) {
            p.destroy();
        }
    }

    /**
     * Where to look for cloudflared: next to the program (the laptop apps have it built in),
     * the PATH, then where the Windows installer and Homebrew (Mac) usually put it.
     * @return places to try, in order.
     */
    private static ArrayList<String> candidates() {
        ArrayList<String> list = new ArrayList<>();
        String inside = bundled();
        if (inside != null) {
            list.add(inside);
        }
        list.add("cloudflared");
        String[] usual = {
            "C:\\Program Files (x86)\\cloudflared\\cloudflared.exe",
            "C:\\Program Files\\cloudflared\\cloudflared.exe",
            System.getProperty("user.home") + "\\cloudflared.exe",
            System.getProperty("user.home") + "\\Downloads\\cloudflared-windows-amd64.exe",
            "/opt/homebrew/bin/cloudflared",
            "/usr/local/bin/cloudflared",
        };
        for (String path : usual) {
            if (new File(path).isFile()) {
                list.add(path);
            }
        }
        return list;
    }

    /**
     * Finds the cloudflared that comes inside the downloadable app. It sits in the same
     * folder as PartyGames.jar, so when running from IntelliJ there isn't one.
     *
     * @return the path to the app's own cloudflared, or null if there isn't one.
     */
    private static String bundled() {
        try {
            File jar = new File(CloudflareTunnel.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
            File exe = new File(jar.getParentFile(), windows ? "cloudflared.exe" : "cloudflared");
            if (!exe.isFile()) {
                return null;
            }
            if (exe.canExecute() || exe.setExecutable(true)) {
                return exe.getPath();
            }
            // the app's folder can't be changed, so run a copy from the temporary folder instead
            File copy = new File(System.getProperty("java.io.tmpdir"), "partygames-" + exe.getName());
            Files.copy(exe.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return copy.setExecutable(true) ? copy.getPath() : null;
        } catch (Exception e) {
            return null;
        }
    }
}
