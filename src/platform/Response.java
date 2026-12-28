// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package platform;

import java.nio.charset.StandardCharsets;

/**
 * What the server sends back to a phone. Games make these with the helpers below.
 */
public class Response {
    /// CLASS ATTRIBUTES ===================================================================
    private final int code;           // 200 = OK, 404 = not found, 409 = didn't work...
    private final byte[] body;
    private final String type;        // e.g. "text/plain; charset=utf-8"
    private final String cacheControl; // how long the phone may keep a copy (null = don't)

    ///CONSTRUCTORS ===================================================================
    public Response(int code, byte[] body, String type, String cacheControl) {
        this.code = code;
        this.body = body;
        this.type = type;
        this.cacheControl = cacheControl;
    }

    /// METHODS ===================================================================
    /**
     * A short text answer.
     * @param code e.g. 200 or 409.
     * @param text the message (phones show error messages to the player).
     * @return the response.
     */
    public static Response text(int code, String text) {
        return new Response(code, text.getBytes(StandardCharsets.UTF_8), "text/plain; charset=utf-8", null);
    }

    /**
     * A JSON answer.
     * @param json the JSON text.
     * @return the response.
     */
    public static Response json(String json) {
        return new Response(200, json.getBytes(StandardCharsets.UTF_8), "application/json; charset=utf-8", null);
    }

    /**
     * OK if the game accepted the action, or a "didn't work" message if not.
     * @param ok what the game returned.
     * @return the response.
     */
    public static Response result(boolean ok) {
        return ok ? text(200, "OK") : text(409, "That didn't work. The game may have moved on.");
    }

    /**
     * Nothing here (or not allowed to see it).
     * @return the response.
     */
    public static Response notFound() {
        return text(404, "Not found");
    }

    /// SETTERS & GETTERS ===================================================================
    public int getCode() {return this.code;}
    public byte[] getBody() {return this.body;}
    public String getType() {return this.type;}
    public String getCacheControl() {return this.cacheControl;}
}
