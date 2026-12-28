// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * What a phone sent: the action (like "/guess"), the bits after the ? in the address,
 * and anything it uploaded. The server reads it all before handing it to a game, so a
 * game never has to deal with the network.
 */
public class Request {
    /// CLASS ATTRIBUTES ===================================================================
    private final String path;
    private final Map<String, String> query;
    private final byte[] body;
    private final String contentType;
    private final boolean tooBig;

    ///CONSTRUCTORS ===================================================================
    /**
     * @param path e.g. "/guess".
     * @param query e.g. {id=..., choice=got}.
     * @param body what was uploaded (never null).
     * @param contentType e.g. "image/jpeg" ("" if none).
     * @param tooBig true if the phone sent more than the game allows.
     */
    public Request(String path, Map<String, String> query, byte[] body, String contentType, boolean tooBig) {
        this.path = path;
        this.query = query;
        this.body = body;
        this.contentType = contentType;
        this.tooBig = tooBig;
    }

    /// METHODS ===================================================================
    /**
     * One value from the address, e.g. param("choice") for /guess?choice=got.
     * @param name the name before the =.
     * @return the value, or null if it isn't there.
     */
    public String param(String name) {
        return this.query.get(name);
    }

    /**
     * A number from the address.
     * @param name the name before the =.
     * @return the number, or -1 if it's missing or not a number.
     */
    public int number(String name) {
        try {
            return Integer.parseInt(this.query.get(name));
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * What was sent, as text (e.g. a typed theme).
     * @param max the most characters to read.
     * @return the text.
     */
    public String text(int max) {
        String s = new String(this.body, StandardCharsets.UTF_8);
        return s.length() > max ? s.substring(0, max) : s;
    }

    /// SETTERS & GETTERS ===================================================================
    public String getPath() {return this.path;}
    public byte[] getBody() {return this.body;}
    public String getContentType() {return this.contentType;}
    public boolean isTooBig() {return this.tooBig;}
}
