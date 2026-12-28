// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

/**
 * The laptop version's internet link: a free Cloudflare Quick Tunnel, so phones anywhere can
 * join. Keeps track of how it's going, so the host page can show it:
 * <ul>
 *   <li>"starting": cloudflared is starting up</li>
 *   <li>"checking": it has an address, and the laptop is making sure it really works</li>
 *   <li>"online": players can scan the QR code</li>
 *   <li>"unsure": it has an address but couldn't confirm it works yet (it usually does soon)</li>
 *   <li>"failed": it didn't start (reason says why); the host page offers Try again</li>
 * </ul>
 */
public class InternetLink {
    /// CLASS ATTRIBUTES ===================================================================
    private final String exe; // the cloudflared program ("" = search the usual places)
    private final int port;   // the game server's port on this laptop
    private CloudflareTunnel tunnel;
    private String status = "starting";
    private String url = null;
    private String reason = null;
    private int attempt = 0;  // so an old attempt that answers late is ignored

    ///CONSTRUCTORS ===================================================================
    /**
     * @param exe the cloudflared program set by the user ("" to search the usual places).
     * @param port the port the game server is running on.
     */
    public InternetLink(String exe, int port) {
        this.exe = exe;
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
        this.tunnel.start(this.exe, this.port,
                publicUrl -> new Thread(() -> this.check(mine, publicUrl), "tunnel-check").start(),
                why -> this.failed(mine, why));
    }

    /**
     * Only puts the address in the QR code once it really works from the internet.
     */
    private void check(int mine, String publicUrl) {
        synchronized (this) {
            if (mine != this.attempt) {
                return;
            }
            this.status = "checking";
            this.url = publicUrl;
        }
        System.out.println("Checking the internet link works: " + publicUrl);
        boolean works = CloudflareTunnel.waitUntilReachable(publicUrl, 45_000);
        synchronized (this) {
            if (mine != this.attempt) {
                return;
            }
            this.status = works ? "online" : "unsure";
        }
        System.out.println(works ? "Players anywhere can join at: " + publicUrl
                : "Couldn't confirm the link yet; it may take a minute: " + publicUrl);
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

    /** @return the public address once it's working (or probably working), else null. */
    public synchronized String getUrl() {
        return "online".equals(this.status) || "unsure".equals(this.status) ? this.url : null;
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
