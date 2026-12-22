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
 *       or a recipe set JEI already has, recipe updates that no recipe sync came with, and a
 *       recipe sync that brought the recipes JEI already read, are not a reason.</li>
 *   <li><b>Never twice for the same data.</b> If a restart did not make JEI load what it was
 *       for, the same data arriving again does not ask again. Once JEI is seen to have loaded
 *       it that is over: data JEI had, lost and is sent again is a reason like any other.</li>
 *   <li><b>Never from inside one.</b> While a restart is being carried out nothing is decided,
 *       and no recipe update is let through to JEI.</li>
 *   <li><b>Not put off for ever.</b> Arrivals that never pause get their decision anyway after
 *       {@link #LONGEST_WAIT_TICKS}, and two restarts are at least {@link #RESTART_GAP_TICKS}
 *       apart.</li>
 * </ul>
 *
 * <p><b>Whose answer.</b> What a recipe update that arrives while JEI is up is answered with
 * depends on the server:
 * <ul>
 *   <li>On a CraftBridge server (it answered the hello) every update is held, the plan decides
 *       as above, and JEI's own handler never runs for one.</li>
 *   <li>On any other server, or one whose hello attempts all went unanswered, the first update
 *       of a burst is JEI's at once, exactly as without the mod: a server that sends one update
 *       at a time never notices the mod. Only updates that follow within
 *       {@link #UPDATE_QUIET_TICKS} of the one before, which without the mod would each restart
 *       JEI again, are held, and that rest of the burst is answered with one run of JEI's own
 *       handler ({@link Verdict#PASS_ON}).</li>
 *   <li>While the hello is still out ({@link #connecting}) the same goes for an update a recipe
 *       sync came with (the pair a server sends right after a join, which JEI's handler takes
 *       without dropping anything). An update without one waits for the answer, so a plugin
 *       reload in the first seconds after joining is decided as on a CraftBridge server and not
 *       handed to JEI's handler a moment too early.</li>
 * </ul>
 * While JEI is not up (the update it starts on when joining), or when nothing could answer a
 * held update later, {@link #recipeUpdate} answers false and JEI's own handler runs at once.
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
         * The synced recipes the loader holds now, as something to compare with {@code equals},
         * when they are not the ones JEI read when it last started (or that cannot be told);
         * null when they are.
         */
        Object newSyncedRecipes();

        /**
         * What is in which tag now, as something to compare with {@code equals}, when it is not
         * what JEI read when it last started; null when it is, or when that cannot be told.
         */
        Object newTags();

        /**
         * The synced recipes the loader still holds while JEI has dropped them and shows the
         * client's built-in ones instead; null when JEI has them, or there are none to have.
         */
        Object lostSyncedRecipes();

        /** Whether a restart now would close JEI's recipe screen under the player. */
        boolean recipeScreenOpen();

        /** Whether JEI can be restarted in a way that cannot cost it the synced recipes. */
        boolean canRestart();

        /** Whether JEI's own answer to a recipe update can be run later, from the client tick. */
        boolean canPassOn();
    }

    enum Verdict {
        /** Nothing to decide yet, or the time is not right. */
        WAIT,
        /** Decided: JEI has everything, and no recipe update was held. */
        NOTHING,
        /** Decided: recipe updates were held, and nothing JEI shows changed with them. */
        UNCHANGED,
        /** Restart JEI now, then call {@link RestartPlan#restartDone}. */
        RESTART,
        /**
         * Not a CraftBridge server's business: run JEI's own answer to a recipe update now, once
         * for all the updates held, then call {@link RestartPlan#restartDone}.
         */
        PASS_ON
    }

    /**
     * @param updates  how many recipe updates were held since the last decision
     * @param sync     a recipe sync came with them. With {@link Verdict#RESTART}: it brought
     *                 other recipes than JEI read, and JEI must read them. With
     *                 {@link Verdict#UNCHANGED}: it brought the recipes JEI already has.
     * @param catalog  a catalog arrived that JEI has not loaded
     * @param recipes  a set of exact recipes arrived that JEI has not loaded
     * @param tags     the server changed what is in a tag, and JEI must read that again
     * @param giveBack the synced recipes JEI dropped, to be announced again before the restart;
     *                 null when it dropped none
     */
    record Decision(Verdict verdict, int updates, boolean sync, boolean catalog, boolean recipes, boolean tags,
                    Object giveBack) {

        private static final Decision WAIT = new Decision(Verdict.WAIT, 0, false, false, false, false, null);
        private static final Decision NOTHING = new Decision(Verdict.NOTHING, 0, false, false, false, false, null);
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
    /** The hello is out and may still be answered: whose server this is will be known shortly. */
    private boolean awaited;
    private boolean jeiUp;
    private boolean restarting;

    private int held;
    /** When the last recipe update came with JEI up: tells the first of a burst from the rest. */
    private long lastUpdateAt = Long.MIN_VALUE / 2;
    private boolean syncSinceStart;
    private Object wantedCatalog;
    private Object wantedRecipes;

    /** What JEI was restarted for; each until JEI is seen to have loaded it. */
    private Object triedCatalog;
    private Object triedRecipes;
    private Object triedSynced;
    private Object triedTags;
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

    /** A connection was made and the hello is on its way: the answer decides whose server this is. */
    void connecting() {
        awaited = true;
    }

    /** Every hello went unanswered: there is no CraftBridge on this server. */
    void serverSilent() {
        awaited = false;
    }

    /** The server answered the hello: this is a CraftBridge server. */
    void serverAnswered() {
        awaited = false;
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
        awaited = false;
        held = 0;
        lastUpdateAt = Long.MIN_VALUE / 2;
        syncSinceStart = false;
        wantedCatalog = null;
        wantedRecipes = null;
        triedCatalog = null;
        triedRecipes = null;
        triedSynced = null;
        triedTags = null;
        handedBack = null;
        notKept = null;
        quiet = -1;
        restartedAt = Long.MIN_VALUE / 2;
    }

    /** JEI finished loading its plugins: it has just read everything there is to read. */
    void jeiStarted(Jei jei) {
        jeiUp = true;
        starts++;
        held = 0;
        syncSinceStart = false;
        // What it was restarted for and has now is no longer something it could not load.
        if (triedCatalog != null && jei.hasCatalog(triedCatalog)) {
            triedCatalog = null;
        }
        if (triedRecipes != null && jei.hasRecipes(triedRecipes)) {
            triedRecipes = null;
        }
        if (triedSynced != null && jei.newSyncedRecipes() == null) {
            triedSynced = null;
        }
        if (triedTags != null && jei.newTags() == null) {
            triedTags = null;
        }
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
     * @return true when the update is held here and JEI's own handler must not run now; false
     *         when it must, as without the mod
     */
    boolean recipeUpdate(Jei jei) {
        if (restarting) {
            return true; // never into JEI while it is being restarted
        }
        if (!jeiUp) {
            return false; // the update JEI starts on
        }
        if (!jei.canPassOn() && !(linked && jei.canRestart())) {
            return false; // nothing could answer it later: holding it would lose it
        }
        boolean first = held == 0 && now - lastUpdateAt >= UPDATE_QUIET_TICKS;
        lastUpdateAt = now;
        if (!linked && first && (!awaited || syncSinceStart)) {
            // Not a CraftBridge server as far as anyone knows, and no update came just before
            // this one: JEI's, at once, as without the mod. While the hello is still out that
            // goes only for an update a sync came with, which JEI's handler cannot answer by
            // dropping the synced recipes.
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
        if (held > 0 && !linked && awaited && now < deadline) {
            // The hello is out. In a moment it is known whether this is a CraftBridge server,
            // and so whether these updates are JEI's to answer or the plan's.
            return Decision.WAIT;
        }
        if (held > 0 && !(linked && jei.canRestart()) && jei.canPassOn()) {
            // Not a CraftBridge server, or one whose JEI cannot be restarted safely: JEI's own
            // answer, as without the mod, but once for all that were held and not from inside
            // the packet handler.
            if (jei.recipeScreenOpen() || now - restartedAt < RESTART_GAP_TICKS) {
                return Decision.WAIT;
            }
            Decision decision = new Decision(Verdict.PASS_ON, held, syncSinceStart, false, false, false, null);
            wantedCatalog = null; // JEI's stop and start reads whatever is there to read
            wantedRecipes = null;
            held = 0;
            syncSinceStart = false;
            quiet = -1;
            restartedAt = now;
            restarting = true;
            return decision;
        }
        boolean catalog = wantedCatalog != null && !jei.hasCatalog(wantedCatalog);
        boolean recipes = wantedRecipes != null && !jei.hasRecipes(wantedRecipes);
        if (!catalog) {
            wantedCatalog = null; // JEI restarted on its own since, and read it then
        }
        if (!recipes) {
            wantedRecipes = null;
        }
        // A sync is a reason only with a recipe update (JEI itself waits for one), only when it
        // brought other recipes than JEI read, and only once for the same ones.
        boolean synced = held > 0 && syncSinceStart;
        Object newSynced = synced ? jei.newSyncedRecipes() : null;
        boolean sync = newSynced != null && !newSynced.equals(triedSynced);
        // Other tag contents come with an update too, but on their own: no recipe need change.
        Object newTags = held > 0 ? jei.newTags() : null;
        boolean tags = newTags != null && !newTags.equals(triedTags);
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

        if (!catalog && !recipes && !sync && !tags && giveBack == null) {
            int updates = held;
            held = 0;
            quiet = -1;
            if (updates == 0) {
                return Decision.NOTHING;
            }
            syncSinceStart = false; // looked at: it is not news for the next burst
            return new Decision(Verdict.UNCHANGED, updates, synced && newSynced == null, false, false, false, null);
        }
        if (jei.recipeScreenOpen() || now - restartedAt < RESTART_GAP_TICKS) {
            return Decision.WAIT; // asked again every tick until the time is right
        }
        Decision decision = new Decision(Verdict.RESTART, held, sync, catalog, recipes, tags, giveBack);
        if (catalog) {
            triedCatalog = wantedCatalog;
        }
        if (recipes) {
            triedRecipes = wantedRecipes;
        }
        if (sync) {
            triedSynced = newSynced;
        }
        if (tags) {
            triedTags = newTags;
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

    /** The restart or the passing on {@link #tick} asked for has been carried out, or has failed. */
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
