// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package games.headbands;

import platform.Player;

/**
 * A Headbands player: the shared Player (id, name, score, connection) plus what they're
 * doing this round.
 */
public class HeadbandsPlayer extends Player {
    /// CLASS ATTRIBUTES ===================================================================
    // reset every round
    private String theme;       // theme this player suggested
    private int themeOrder;     // when they submitted it this round (1 = first), 0 if not yet
    private int target;         // index of the player they find an image for
    private boolean uploaded;   // has uploaded an image for their target
    private byte[] image;       // the image THIS player has to guess
    private String imageType;   // e.g. image/webp
    private byte[] thumb;       // a small copy of it, for the picture tiles (saves data)
    private int imageVersion;   // goes up each time the image changes (so phones reload it only then)
    private boolean guessDone;  // has "Got it!" or "Forfeit" selected (they can be un-selected)
    private long gotItOrder;    // when they selected "Got it!" (bigger = later), 0 if not selected
    private long forfeitOrder;  // when they selected "Forfeit" (bigger = later), 0 if not selected
    private int place;          // 1 = first to guess, 2 = second... 0 = forfeited
    private int roundPoints;

    ///CONSTRUCTORS ===================================================================
    public HeadbandsPlayer(String id, String name) {
        super(id, name);
        this.resetRound();
    }

    /// METHODS ===================================================================
    /**
     * Clears everything from the last round (the score is kept).
     */
    final void resetRound() {
        this.theme = null;
        this.themeOrder = 0;
        this.target = -1;
        this.uploaded = false;
        this.image = null;
        this.imageType = null;
        this.thumb = null;
        this.guessDone = false;
        this.gotItOrder = 0;
        this.forfeitOrder = 0;
        this.place = 0;
        this.roundPoints = 0;
    }

    /**
     * Whether "Got it!" is selected.
     * @return true if it is.
     */
    boolean hasGotIt() {
        return this.guessDone && this.gotItOrder > 0;
    }

    /**
     * Sets the image this player has to guess.
     * @param image the bytes (null to clear it).
     * @param imageType e.g. image/jpeg.
     */
    void setImage(byte[] image, String imageType) {
        this.setImage(image, null, imageType);
    }

    /**
     * Sets the image this player has to guess, with a small copy for the tiles.
     * @param image the bytes (null to clear it).
     * @param thumb a small copy (null = use the image itself).
     * @param imageType e.g. image/webp (both are the same format).
     */
    void setImage(byte[] image, byte[] thumb, String imageType) {
        this.image = image;
        this.thumb = thumb;
        this.imageType = imageType;
        this.imageVersion++;
    }

    /// SETTERS & GETTERS ===================================================================
    public String getTheme() {return this.theme;}
    public void setTheme(String theme) {this.theme = theme;}
    public int getThemeOrder() {return this.themeOrder;}
    public void setThemeOrder(int themeOrder) {this.themeOrder = themeOrder;}
    public int getTarget() {return this.target;}
    public void setTarget(int target) {this.target = target;}
    public boolean isUploaded() {return this.uploaded;}
    public void setUploaded(boolean uploaded) {this.uploaded = uploaded;}
    public byte[] getImage() {return this.image;}
    public byte[] getThumb() {return this.thumb != null ? this.thumb : this.image;}
    public String getImageType() {return this.imageType;}
    int getImageVersion() {return this.imageVersion;}
    public boolean isGuessDone() {return this.guessDone;}
    public void setGuessDone(boolean guessDone) {this.guessDone = guessDone;}
    public int getPlace() {return this.place;}
    public void setPlace(int place) {this.place = place;}
    public int getRoundPoints() {return this.roundPoints;}
    public void setRoundPoints(int roundPoints) {this.roundPoints = roundPoints;}
    public long getGotItOrder() {return this.gotItOrder;}
    public void setGotItOrder(long gotItOrder) {this.gotItOrder = gotItOrder;}
    public long getForfeitOrder() {return this.forfeitOrder;}
    public void setForfeitOrder(long forfeitOrder) {this.forfeitOrder = forfeitOrder;}
}
