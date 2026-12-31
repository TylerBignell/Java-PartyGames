// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The laptop version's internet link: a free Cloudflare Quick Tunnel, so phones anywhere can
 * join. Keeps track of how it's going, so the host page can show it:
 * <ul>
 *   <li>"starting": cloudflared is starting up</li>
 *   <li>"checking": it has an address, and the laptop is making sure it really works</li>
 *   <li>"online": players can scan the QR code</li>
 *   <li>"unsure": it has an address but couldn't confirm it works yet; it keeps checking, and
 *       becomes "online" as soon as it does</li>
 *   <li>"failed": it didn't start (reason says why); the host page offers Try again</li>
 * </ul>
 */
public class InternetLink {
    /// CLASS ATTRIBUTES ===================================================================
    private static final long CONNECT_WAIT_MS = 30_000;     // the longest to wait for cloudflared to connect
    private static final long FIRST_CHECK_MS = 45_000;      // then "checking" this long...
    private static final long KEEP_CHECKING_MS = 10 * 60_000; // ...then "couldn't confirm", checking this long more
    private final int port;   // the game server's port on this laptop
    private CloudflareTunnel tunnel;
    private String status = "starting";
    private String url = null;
    private String reason = null;
    private int attempt = 0;  // so an old attempt that answers late is ignored

    ///CONSTRUCTORS ===================================================================
    /**
     * @param port the port the game server is running on.
     */
    public InternetLink(int port) {
        this.port = port;
    }

    /// METHODS ===================================================================
    /** Starts the link (or starts it again after it failed: the host page's Try again). */
    public synchronized void start() {
        if (this.tunnel != null) {
            this.tunnel.stop();
        }
        int mine = ++this.attempt;
        this.status = "starting";
        this.url = null;
        this.reason = null;
        System.out.println("Starting the internet link (Cloudflare)...");
        this.tunnel = new CloudflareTunnel();
        CountDownLatch ready = new CountDownLatch(1); // opens once cloudflared says it's connected
        this.tunnel.start(this.port,
                publicUrl -> new Thread(() -> this.check(mine, publicUrl, ready), "tunnel-check").start(),
                ready::countDown,
                why -> this.failed(mine, why));
    }

    /**
     * Only puts the address in the QR code once it really works from the internet.
     * The check waits until cloudflared says the tunnel is connected: asking any earlier,
     * before the address exists, can make the laptop remember "no such address" for several
     * minutes (Windows does this), and every check after that fails even once it works.
     * If it can't confirm the link at first, it keeps checking in the background, and the
     * host page's "couldn't confirm" note goes away as soon as it works.
     */
    private void check(int mine, String publicUrl, CountDownLatch ready) {
        synchronized (this) {
            if (mine != this.attempt) {
                return;
            }
            this.status = "checking";
            this.url = publicUrl;
        }
        System.out.println("Checking the internet link works: " + publicUrl);
        try {
            ready.await(CONNECT_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            return;
        }
        boolean works = CloudflareTunnel.waitUntilReachable(publicUrl, FIRST_CHECK_MS);
        if (!works) {
            synchronized (this) {
                if (mine != this.attempt) {
                    return;
                }
                this.status = "unsure";
            }
            System.out.println("Couldn't confirm the link yet; it may take a minute: " + publicUrl);
            works = CloudflareTunnel.waitUntilReachable(publicUrl, KEEP_CHECKING_MS);
        }
        synchronized (this) {
            if (mine != this.attempt || !works) {
                return;
            }
            this.status = "online";
        }
        System.out.println("Players anywhere can join at: " + publicUrl);
    }

    private synchronized void failed(int mine, String why) {
        if (mine != this.attempt) {
            return;
        }
        this.status = "failed";
        this.reason = friendlyReason(why);
        System.out.println("Internet link didn't start: " + why);
    }

    /** Stops the link (when the host ends the session). */
    public synchronized void stop() {
        this.attempt++;
        if (this.tunnel != null) {
            this.tunnel.stop();
        }
    }

    /**
     * The link's part of the host page's JSON, starting with a comma.
     * @return e.g. ,"link":{"status":"online","url":"https://...","reason":null}
     */
    public synchronized String json() {
        return ",\"link\":{\"status\":" + Json.text(this.status)
                + ",\"url\":" + Json.text(this.url)
                + ",\"reason\":" + Json.text(this.reason) + "}";
    }

    /**
     * Turns cloudflared's error into something the host can act on.
     * @param reason what went wrong.
     * @return a short, friendly version.
     */
    static String friendlyReason(String reason) {
        if (reason == null) {
            return "it didn't start.";
        }
        if (reason.contains("429")) {
            return "Cloudflare is limiting new links. Wait 10-15 minutes, then try again.";
        }
        java.util.regex.Matcher code = java.util.regex.Pattern
                .compile("status code (\\d{3})").matcher(reason);
        if (code.find()) {
            return "Cloudflare refused (code " + code.group(1) + "). Try again later.";
        }
        if (reason.contains("no such host") || reason.contains("dial tcp")) {
            return "can't reach Cloudflare. Check the laptop's internet.";
        }
        if (reason.length() > 90) {
            return reason.substring(0, 87) + "... (full message in the Run window)";
        }
        return reason;
    }
}
