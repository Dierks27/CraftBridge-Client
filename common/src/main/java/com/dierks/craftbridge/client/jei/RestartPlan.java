package com.dierks.craftbridge.client.jei;

/**
 * Decides when JEI is restarted, and nothing else. It knows no game and no JEI: it is told what
 * arrives, asked once a client tick, and answers "restart now" at most once for a whole burst of
 * arrivals. {@link JeiRestart} feeds it and carries its answers out.
 *
 * <p>What it guarantees, however many messages arrive and in whatever order:
 * <ul>
 *   <li><b>One restart for a burst.</b> Every arrival only notes what came and pushes a timer
 *       out; the decision is made once nothing has arrived for a moment. Two hundred recipe
 *       updates in a row cost one restart, or none.</li>
 *   <li><b>None when nothing changed.</b> At that moment it asks what JEI has loaded. A catalog
 *       or a recipe set JEI already has, and recipe updates that no recipe sync came with, are
 *       not a reason.</li>
 *   <li><b>Never twice for the same data.</b> If a restart did not make JEI load what it was
 *       for, the same data arriving again does not ask again.</li>
 *   <li><b>Never from inside one.</b> While a restart is being carried out nothing is decided,
 *       and no recipe update is let through to JEI.</li>
 *   <li><b>Not put off for ever.</b> Arrivals that never pause get their decision anyway after
 *       {@link #LONGEST_WAIT_TICKS}, and two restarts are at least {@link #RESTART_GAP_TICKS}
 *       apart.</li>
 * </ul>
 *
 * <p>Recipe updates are held only while that is safe: the server has answered the hello (so it
 * is a CraftBridge server), JEI is up, and there is a way to restart it later. At any other time
 * {@link #recipeUpdate} answers false and JEI's own handler runs at once, exactly as without the
 * mod: that is how JEI starts on joining, and what happens on every other server.
 *
 * <p>Not thread safe; everything here happens on the client thread.
 */
final class RestartPlan {

    /** How long the recipe updates must have stopped before they are acted on. */
    static final int UPDATE_QUIET_TICKS = 20;
    /** A catalog or a recipe set waits longer: the server sends them in pairs, a moment apart. */
    static final int DATA_QUIET_TICKS = 40;
    /** Arrivals that never pause are decided on after this long all the same. */
    static final int LONGEST_WAIT_TICKS = 200;
    /** The least time between two restarts: five seconds. */
    static final int RESTART_GAP_TICKS = 100;

    /** What the plan asks about the running JEI at the moment it decides. */
    interface Jei {

        /** Whether JEI loaded every item of this catalog, under its rules. */
        boolean hasCatalog(Object catalog);

        /** Whether JEI loaded this set of exact recipes. */
        boolean hasRecipes(Object recipes);

        /**
         * The synced recipes the loader still holds while JEI has dropped them and shows the
         * client's built-in ones instead; null when JEI has them, or there are none to have.
         */
        Object lostSyncedRecipes();

        /** Whether a restart now would close JEI's recipe screen under the player. */
        boolean recipeScreenOpen();
    }

    enum Verdict {
        /** Nothing to decide yet, or the time is not right. */
        WAIT,
        /** Decided: JEI has everything, and no recipe update was held. */
        NOTHING,
        /** Decided: recipe updates were held, and nothing JEI shows changed with them. */
        UNCHANGED,
        /** Restart JEI now, then call {@link RestartPlan#restartDone}. */
        RESTART
    }

    /**
     * @param updates  how many recipe updates were held since the last decision
     * @param sync     a recipe sync came with them: JEI must read the synced recipes again
     * @param catalog  a catalog arrived that JEI has not loaded
     * @param recipes  a set of exact recipes arrived that JEI has not loaded
     * @param giveBack the synced recipes JEI dropped, to be announced again before the restart;
     *                 null when it dropped none
     */
    record Decision(Verdict verdict, int updates, boolean sync, boolean catalog, boolean recipes, Object giveBack) {

        private static final Decision WAIT = new Decision(Verdict.WAIT, 0, false, false, false, null);
        private static final Decision NOTHING = new Decision(Verdict.NOTHING, 0, false, false, false, null);
    }

    enum Want {
        /** JEI has it already. */
        LOADED,
        /** JEI was restarted for exactly this and still does not have it; not asked for again. */
        TRIED,
        /** JEI will be restarted for it once things are quiet. */
        WANTED
    }

    private boolean linked;
    private boolean jeiUp;
    private boolean restarting;

    private int held;
    private boolean syncSinceStart;
    private Object wantedCatalog;
    private Object wantedRecipes;

    private Object triedCatalog;
    private Object triedRecipes;
    /** How often JEI has started; tells a restart of ours from one that came after it. */
    private long starts;
    /** The synced recipes last handed back to JEI, until it is seen to have kept them. */
    private Object handedBack;
    /** The value of {@link #starts} once the restart that handed them back is done. */
    private long handedBackAt;
    /** Synced recipes JEI did not keep even when handed back; not handed back again. */
    private Object notKept;

    private long now;
    /** Ticks until the decision; -1 when there is nothing to decide. */
    private int quiet = -1;
    private long deadline;
    private long restartedAt = Long.MIN_VALUE / 2;

    // ---- what happened ---------------------------------------------------------------

    /** The server answered the hello: this is a CraftBridge server. */
    void serverAnswered() {
        if (linked) {
            return;
        }
        linked = true;
        if (jeiUp) {
            arm(UPDATE_QUIET_TICKS); // look once: does JEI have the server's synced recipes?
        }
    }

    /** The connection is gone, or the mod went dormant: nothing that was asked for matters now. */
    void forget() {
        linked = false;
        held = 0;
        syncSinceStart = false;
        wantedCatalog = null;
        wantedRecipes = null;
        triedCatalog = null;
        triedRecipes = null;
        handedBack = null;
        notKept = null;
        quiet = -1;
        restartedAt = Long.MIN_VALUE / 2;
    }

    /** JEI finished loading its plugins: it has just read everything there is to read. */
    void jeiStarted() {
        jeiUp = true;
        starts++;
        held = 0;
        syncSinceStart = false;
        if (linked) {
            arm(UPDATE_QUIET_TICKS); // look once it is quiet: is everything the server sent in it?
        }
    }

    void jeiStopped() {
        jeiUp = false;
    }

    /**
     * The server sent a recipe update, which JEI answers by restarting.
     *
     * @param canRestart whether JEI can be restarted later; when not, nothing may be held
     * @return true when the update is held here and JEI's own handler must not run now; false
     *         when it must, as without the mod
     */
    boolean recipeUpdate(boolean canRestart) {
        if (restarting) {
            return true; // never into JEI while it is being restarted
        }
        if (!linked || !jeiUp || !canRestart) {
            return false;
        }
        held++;
        arm(UPDATE_QUIET_TICKS);
        return true;
    }

    /** The server synced its recipes: JEI has the new ones in hand and reads them when it next starts. */
    void recipeSync() {
        syncSinceStart = true;
        if (quiet >= 0) {
            arm(UPDATE_QUIET_TICKS);
        }
    }

    /**
     * A catalog arrived.
     *
     * @param catalog  what it lists, comparable with {@code equals}
     * @param jeiHasIt whether JEI has loaded all of it already
     */
    Want wantCatalog(Object catalog, boolean jeiHasIt) {
        if (jeiHasIt || catalog.equals(triedCatalog)) {
            wantedCatalog = null;
            return jeiHasIt ? Want.LOADED : Want.TRIED;
        }
        wantedCatalog = catalog;
        arm(DATA_QUIET_TICKS);
        return Want.WANTED;
    }

    /** A complete set of exact recipes arrived; as {@link #wantCatalog}. */
    Want wantRecipes(Object recipes, boolean jeiHasIt) {
        if (jeiHasIt || recipes.equals(triedRecipes)) {
            wantedRecipes = null;
            return jeiHasIt ? Want.LOADED : Want.TRIED;
        }
        wantedRecipes = recipes;
        arm(DATA_QUIET_TICKS);
        return Want.WANTED;
    }

    // ---- deciding --------------------------------------------------------------------

    /** Called once every client tick. */
    Decision tick(Jei jei) {
        now++;
        if (quiet < 0 || restarting) {
            return Decision.WAIT;
        }
        if (quiet > 0 && now < deadline) {
            quiet--;
            return Decision.WAIT;
        }
        if (!jeiUp) {
            // Stopped, or not started yet. When it starts it reads everything; decide then.
            return Decision.WAIT;
        }
        boolean catalog = wantedCatalog != null && !jei.hasCatalog(wantedCatalog);
        boolean recipes = wantedRecipes != null && !jei.hasRecipes(wantedRecipes);
        if (!catalog) {
            wantedCatalog = null; // JEI restarted on its own since, and read it then
        }
        if (!recipes) {
            wantedRecipes = null;
        }
        boolean sync = held > 0 && syncSinceStart;
        Object lost = linked ? jei.lostSyncedRecipes() : null;
        if (lost == null) {
            handedBack = null;
        } else if (lost == handedBack && starts <= handedBackAt) {
            // Handed back, restarted (or the restart failed), nothing else has started JEI
            // since, and they are still gone: JEI does not keep these. Lost again after a later
            // start of its own is a new loss, and is mended again.
            notKept = lost;
        }
        Object giveBack = lost != null && lost != notKept ? lost : null;

        if (!catalog && !recipes && !sync && giveBack == null) {
            int updates = held;
            held = 0;
            quiet = -1;
            return updates > 0 ? new Decision(Verdict.UNCHANGED, updates, false, false, false, null)
                    : Decision.NOTHING;
        }
        if (jei.recipeScreenOpen() || now - restartedAt < RESTART_GAP_TICKS) {
            return Decision.WAIT; // asked again every tick until the time is right
        }
        Decision decision = new Decision(Verdict.RESTART, held, sync, catalog, recipes, giveBack);
        if (catalog) {
            triedCatalog = wantedCatalog;
        }
        if (recipes) {
            triedRecipes = wantedRecipes;
        }
        if (giveBack != null) {
            handedBack = giveBack;
            handedBackAt = starts + 1; // the restart about to happen is one start
        }
        wantedCatalog = null;
        wantedRecipes = null;
        held = 0;
        syncSinceStart = false;
        quiet = -1;
        restartedAt = now;
        restarting = true;
        return decision;
    }

    /** The restart {@link #tick} asked for has been carried out, or has failed. */
    void restartDone() {
        restarting = false;
    }

    /** Whether a decision is still to come. */
    boolean pending() {
        return quiet >= 0;
    }

    private void arm(int ticks) {
        if (quiet < 0) {
            deadline = now + LONGEST_WAIT_TICKS;
        }
        quiet = Math.max(quiet, ticks);
    }
}
