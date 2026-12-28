// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

/**
 * Keeps the laptop (and its screen) awake while the game is running, so the server
 * doesn't stop mid-game and latecomers can still scan the QR code.
 * <p>
 * Java can't do this by itself, so it asks the operating system, using what's built in:
 * <ul>
 *   <li>Mac: the caffeinate command.</li>
 *   <li>Windows: a hidden PowerShell that turns on the same "keep awake" setting video
 *       players use.</li>
 *   <li>Linux: the systemd-inhibit command.</li>
 * </ul>
 * Each one watches this program and lets the laptop sleep again as soon as it closes (even if
 * it crashes). Closing the lid still sleeps most laptops; that's the laptop's own setting.
 * If none of this works (e.g. a locked-down school laptop), the game carries on as normal.
 */
public final class StayAwake {
    /// CLASS ATTRIBUTES ===================================================================
    private static Process helper; // the operating system command keeping the laptop awake

    private StayAwake() {
        // only static methods
    }

    /// METHODS ===================================================================
    /**
     * Starts keeping the laptop and screen awake until this program closes.
     * @return true if it started (false if this laptop's system isn't supported or it failed).
     */
    public static synchronized boolean start() {
        if (helper != null && helper.isAlive()) {
            return true;
        }
        List<String> command = commandFor(System.getProperty("os.name", ""), ProcessHandle.current().pid());
        if (command == null) {
            return false;
        }
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            helper = pb.start();
            Process p = helper;
            Runtime.getRuntime().addShutdownHook(new Thread(p::destroy)); // let it sleep again right away
            Thread.sleep(400);       // a command that couldn't do it stops straight away
            return p.isAlive();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * The command that keeps the laptop awake until a program closes.
     * @param os the operating system's name (System.getProperty("os.name")).
     * @param pid the program to watch (this one).
     * @return the command, or null if this system isn't supported.
     */
    static List<String> commandFor(String os, long pid) {
        String name = os.toLowerCase();
        if (name.contains("mac")) {
            // -d: screen stays on, -i: no sleeping when idle, -w: until this program closes
            return List.of("caffeinate", "-d", "-i", "-w", String.valueOf(pid));
        }
        if (name.contains("win")) {
            // 2147483651 (0x80000003) = keep going (ES_CONTINUOUS) + laptop awake + screen on.
            // Written in decimal: Windows PowerShell reads 0x80000003 as a negative number,
            // which can't be turned into the unsigned number Windows wants. Then wait
            // for this program to close (which ends it, letting the laptop sleep again)
            String script = "$s = '[DllImport(\"kernel32.dll\")] public static extern uint SetThreadExecutionState(uint f);';"
                    + "$k = Add-Type -MemberDefinition $s -Name Awake -Namespace PartyGames -PassThru;"
                    + "[void]$k::SetThreadExecutionState([uint32]2147483651);"
                    + "Wait-Process -Id " + pid;
            String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
            return List.of("powershell", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
                    "-EncodedCommand", encoded);
        }
        if (name.contains("linux")) {
            return List.of("systemd-inhibit", "--what=idle:sleep", "--who=Party Games",
                    "--why=Hosting a game", "--mode=block",
                    "tail", "--pid=" + pid, "-f", "/dev/null");
        }
        return null;
    }

    /** @return true while the laptop is being kept awake. */
    public static synchronized boolean isOn() {
        return helper != null && helper.isAlive();
    }
}
