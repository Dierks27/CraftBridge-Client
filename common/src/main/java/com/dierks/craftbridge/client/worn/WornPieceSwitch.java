package com.dierks.craftbridge.client.worn;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Whether a {@link WornPiece} is drawn by this client. On until something it needs fails; then
 * off for the rest of the game, with one line in the log, and what the server shows is left as
 * it is.
 */
public final class WornPieceSwitch {

    private static final Logger LOGGER = LoggerFactory.getLogger("craftbridge-client");

    private final String name;
    private volatile boolean off;
    private volatile boolean drawn;

    public WornPieceSwitch(String name) {
        this.name = name;
    }

    public boolean isOn() {
        return !off;
    }

    /**
     * Whether the server's own display of the piece may be left out: only once this client has
     * drawn one itself, with the renderers and the resource pack as they are now.
     */
    public boolean replacesDisplays() {
        return drawn && !off;
    }

    /** The renderers were made again (a resource pack came or went): show that it still works first. */
    void renderersMade() {
        drawn = false;
    }

    void drew() {
        drawn = true;
    }

    public void fail(String doing, Throwable why) {
        if (off) {
            return;
        }
        off = true;
        LOGGER.warn("CraftBridge Client no longer draws {} itself; the server's own is shown instead ({}: {})",
                name, doing, why.toString());
    }
}
