// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Reads the program's own files (web pages, logos) that sit in src next to the code.
 */
public final class Resources {
    private Resources() {
        // only static methods
    }

    /**
     * Reads one of the program's own files. Looks next to the compiled classes first
     * (IntelliJ copies them there, like the pngs in Space Invaders), then in src.
     * @param path the file's path inside src, e.g. "games/headbands/logo.svg".
     * @return the file's bytes.
     * @throws IOException if the file can't be found.
     */
    public static byte[] read(String path) throws IOException {
        try (InputStream in = Resources.class.getResourceAsStream("/" + path)) {
            if (in != null) {
                return in.readAllBytes();
            }
        }
        return Files.readAllBytes(Path.of("src", path));
    }
}
