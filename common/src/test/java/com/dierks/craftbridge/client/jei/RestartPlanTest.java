package com.dierks.craftbridge.client.jei;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * When JEI restarts, with time counted in ticks the test hands out: a storm of recipe updates
 * (a plugin reload re-registering a hundred recipes sends about two hundred) costs one restart or
 * none, never one each, and nothing that arrives twice restarts JEI twice.
 *
 * <p>The world around the plan is played here: a JEI that, when restarted, reads whatever the
 * server last sent, and that restarts itself for every recipe update the plan does not hold. A
 * recipe update the plan holds reaches JEI's own handler only when the plan passes the burst on.
 */
class RestartPlanTest {

    /** Long enough for any timer in the plan to run out several times over. */
    private static final int A_LONG_TIME = 5 * RestartPlan.LONGEST_WAIT_TICKS;

    private final RestartPlan plan = new RestartPlan();

    /** What the server last sent, on disk for JEI's next start. */
    private Object sentCatalog = "catalog 1";
    private Object sentRecipes = "recipes 1";
    /** The synced recipes the loader holds: what the server last synced. */
    private Object sentSynced = "synced 1";
    /** What is in which tag, as the server last said. */
    private Object sentTags = "tags 1";
    /** What JEI read when it last started. */
    private Object loadedCatalog = "catalog 1";
    private Object loadedRecipes = "recipes 1";
    private Object loadedSynced = "synced 1";
    private Object loadedTags = "tags 1";
    /** A stored set JEI cannot read: a restart for it loads nothing new. */
    private boolean unreadable;
    /** The synced recipes the loader holds and JEI has dropped, or null. */
    private Object lost;
    /** Whether JEI keeps synced recipes it is handed back. */
    private boolean keepsHandedBack = true;
    private boolean recipeScreenOpen;

    /** Restarts the plan asked for, with what each was for. */
    private final List<RestartPlan.Decision> restarts = new ArrayList<>();
    /** Restarts JEI did on its own, in the packet handler, because an update was not held. */
    private int jeisOwnRestarts;
    /** Bursts the plan handed to JEI's own handler, from the tick, once each. */
    private final List<RestartPlan.Decision> passedOn = new ArrayList<>();
    private final List<RestartPlan.Decision> unchanged = new ArrayList<>();
    private boolean canRestart = true;
    private boolean canPassOn = true;

    private final RestartPlan.Jei jei = new RestartPlan.Jei() {
        @Override
        public boolean hasCatalog(Object catalog) {
            return catalog.equals(loadedCatalog);
        }

        @Override
        public boolean hasRecipes(Object recipes) {
            return recipes.equals(loadedRecipes);
        }

        @Override
        public Object newSyncedRecipes() {
            return sentSynced.equals(loadedSynced) ? null : sentSynced;
        }

        @Override
        public Object newTags() {
            return sentTags.equals(loadedTags) ? null : sentTags;
        }

        @Override
        public Object lostSyncedRecipes() {
            return lost;
        }

        @Override
        public boolean recipeScreenOpen() {
            return recipeScreenOpen;
        }

        @Override
        public boolean canRestart() {
            return canRestart;
        }

        @Override
        public boolean canPassOn() {
            return canPassOn;
        }
    };

    @BeforeEach
    void aCraftBridgeServerWithJeiUp() {
        plan.jeiStarted(jei);
        plan.serverAnswered();
        tick(A_LONG_TIME); // the look the hello asks for is over; nothing is pending
        assertEquals(0, restarts.size());
    }

    /** JEI stops and starts, reading what is there to read. */
    private void jeiReloads() {
        plan.jeiStopped();
        if (!unreadable) {
            loadedCatalog = sentCatalog;
            loadedRecipes = sentRecipes;
            loadedSynced = sentSynced;
            loadedTags = sentTags;
        }
        plan.jeiStarted(jei);
    }

    private void tick(int ticks) {
        for (int i = 0; i < ticks; i++) {
            RestartPlan.Decision decision = plan.tick(jei);
            switch (decision.verdict()) {
                case RESTART -> {
                    restarts.add(decision);
                    if (decision.giveBack() != null && keepsHandedBack) {
                        lost = null;
                    }
                    jeiReloads();
                    plan.restartDone();
                }
                case PASS_ON -> {
                    passedOn.add(decision);
                    jeiReloads(); // JEI's own handler: a stop and a start
                    plan.restartDone();
                }
                case UNCHANGED -> unchanged.add(decision);
                case WAIT, NOTHING -> {
                }
            }
        }
    }

    /** Tick until the plan gives this verdict, leaving what it asks for to the caller. */
    private void tickUntil(RestartPlan.Verdict verdict) {
        for (int i = 0; i < A_LONG_TIME; i++) {
            if (plan.tick(jei).verdict() == verdict) {
                return;
            }
        }
        throw new AssertionError("the plan never said " + verdict);
    }

    /** The server sends a recipe update: held by the plan, or JEI restarts there and then. */
    private void recipeUpdate() {
        if (!plan.recipeUpdate(jei)) {
            jeisOwnRestarts++;
            jeiReloads();
        }
    }

    /** The server syncs its recipes: the loader holds them from now on, and JEI is told. */
    private void syncArrives(Object synced) {
        sentSynced = synced;
        plan.recipeSync();
    }

    /** A server that has not answered the hello, a moment after joining, with JEI up. */
    private void joinedAndNotAnsweredYet() {
        plan.forget();
        plan.connecting();
    }

    private void catalogArrives(Object catalog) {
        sentCatalog = catalog;
        plan.wantCatalog(catalog, jei.hasCatalog(catalog));
    }

    private void recipesArrive(Object recipes) {
        sentRecipes = recipes;
        plan.wantRecipes(recipes, jei.hasRecipes(recipes));
    }

    // ---- the storm -------------------------------------------------------------------

    @Test
    void aStormOfTwoHundredUpdatesWithNothingNewRestartsNothing() {
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
        }
        tick(A_LONG_TIME);
        assertEquals(0, jeisOwnRestarts, "not one of them reached JEI's own handler");
        assertEquals(0, restarts.size(), "and nothing JEI shows changed, so it is not restarted at all");
        assertEquals(1, unchanged.size(), "said once");
        assertEquals(200, unchanged.get(0).updates());
    }

    @Test
    void aStormWithARecipeSyncInItCostsExactlyOneRestartOnceItIsOver() {
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
            if (i == 77) {
                syncArrives("synced 2");
            }
            if (i % 4 == 0) {
                tick(1); // the storm takes a while; the client keeps ticking through it
            }
            assertEquals(0, restarts.size(), "nothing while they are still arriving");
        }
        tick(RestartPlan.UPDATE_QUIET_TICKS);
        assertEquals(0, restarts.size(), "nor until they have been quiet for the whole of the wait");
        tick(1);
        assertEquals(1, restarts.size());
        assertTrue(restarts.get(0).sync());
        assertEquals(200, restarts.get(0).updates());
        tick(A_LONG_TIME);
        assertEquals(1, restarts.size(), "one, however long one waits");
        assertEquals(0, jeisOwnRestarts);
        assertEquals("synced 2", loadedSynced);
    }

    @Test
    void aStormWithASyncOfTheRecipesJeiAlreadyReadRestartsNothing() {
        // What a server does that sends everything again after every burst of changes: the
        // recipe sync and one recipe update, with nothing in them that JEI has not read.
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
            if (i % 50 == 0) {
                syncArrives("synced 1");
            }
            if (i % 4 == 0) {
                tick(1);
            }
        }
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size(), "the same recipes again are nothing new for JEI to read");
        assertEquals(0, jeisOwnRestarts);
        assertEquals(0, passedOn.size());
        assertEquals(1, unchanged.size(), "said once");
        assertEquals(200, unchanged.get(0).updates());
        assertTrue(unchanged.get(0).sync(), "and said that a sync came with them");

        recipeUpdate(); // a later update with no sync of its own
        tick(A_LONG_TIME);
        assertEquals(2, unchanged.size());
        assertFalse(unchanged.get(1).sync(), "that sync was looked at; it is not reported twice");

        syncArrives("synced 2"); // and now the server really has other recipes
        recipeUpdate();
        tick(A_LONG_TIME);
        assertEquals(1, restarts.size());
        assertTrue(restarts.get(0).sync());
    }

    @Test
    void aSyncJeiCouldNotReadIsRestartedForOnceAndNotAgain() {
        unreadable = true;
        syncArrives("synced 2");
        recipeUpdate();
        tick(A_LONG_TIME);
        assertEquals(1, restarts.size());
        assertEquals("synced 1", loadedSynced, "JEI did not take them");
        for (int i = 0; i < 20; i++) {
            syncArrives("synced 2");
            recipeUpdate();
            tick(A_LONG_TIME);
        }
        assertEquals(1, restarts.size(), "the same recipes synced again do not ask again");

        unreadable = false;
        syncArrives("synced 3");
        recipeUpdate();
        tick(A_LONG_TIME);
        assertEquals(2, restarts.size(), "other recipes are a new reason");
        assertEquals("synced 3", loadedSynced);
    }

    @Test
    void aStormMixedWithCatalogsAndRecipesJeiAlreadyHasRestartsNothing() {
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
            if (i % 4 == 0) {
                catalogArrives("catalog 1");
                recipesArrive("recipes 1");
            }
            if (i % 10 == 0) {
                tick(1);
            }
        }
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size());
        assertEquals(0, jeisOwnRestarts);
    }

    @Test
    void aStormMixedWithNewCatalogsAndRecipesCostsExactlyOneRestart() {
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
            if (i % 4 == 0) {
                catalogArrives("catalog 2");
                recipesArrive("recipes 2");
            }
            if (i % 10 == 0) {
                tick(1);
            }
            assertEquals(0, restarts.size(), "nothing while they are still arriving");
        }
        tick(A_LONG_TIME);
        assertEquals(1, restarts.size());
        assertTrue(restarts.get(0).catalog());
        assertTrue(restarts.get(0).recipes());
        assertFalse(restarts.get(0).sync(), "no recipe sync came: JEI's synced recipes are as they were");
        assertEquals("catalog 2", loadedCatalog);
        assertEquals(0, jeisOwnRestarts);
    }

    @Test
    void everyArrivalPushesTheDecisionOut() {
        catalogArrives("catalog 2");
        tick(RestartPlan.DATA_QUIET_TICKS - 1);
        recipesArrive("recipes 2"); // its pair, a moment later
        tick(RestartPlan.DATA_QUIET_TICKS);
        assertEquals(0, restarts.size(), "the wait started over with the second arrival");
        tick(1);
        assertEquals(1, restarts.size(), "and one restart reads both");
        assertEquals("recipes 2", loadedRecipes);
    }

    @Test
    void arrivalsThatNeverPauseAreStillDecidedOn() {
        catalogArrives("catalog 2");
        for (int i = 0; i < RestartPlan.LONGEST_WAIT_TICKS + 1; i++) {
            recipeUpdate(); // one every tick, for ever
            tick(1);
        }
        assertEquals(1, restarts.size(), "a restart that is owed is not put off for ever");
    }

    @Test
    void twoRestartsAreNeverCloserThanTheGap() {
        catalogArrives("catalog 2");
        tick(RestartPlan.DATA_QUIET_TICKS + 1);
        assertEquals(1, restarts.size());
        catalogArrives("catalog 3");
        tick(RestartPlan.RESTART_GAP_TICKS - 1);
        assertEquals(1, restarts.size(), "the second waits for the gap, though its own wait is long over");
        tick(1);
        assertEquals(2, restarts.size());
        assertEquals("catalog 3", loadedCatalog);
    }

    @Test
    void nothingIsDecidedAndNothingReachesJeiWhileItIsBeingRestarted() {
        catalogArrives("catalog 2");
        tickUntil(RestartPlan.Verdict.RESTART);
        // The restart is now being carried out: JEI is stopping and starting.
        plan.jeiStopped();
        catalogArrives("catalog 3");
        plan.recipeSync();
        for (int i = 0; i < A_LONG_TIME; i++) {
            assertTrue(plan.recipeUpdate(jei), "an update never runs JEI's handler inside a restart");
            assertSame(RestartPlan.Verdict.WAIT, plan.tick(jei).verdict(), "and no second restart starts inside it");
        }
        jeiReloads();
        plan.restartDone();
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size(), "what arrived meanwhile was read by the restart it arrived in");
        assertEquals("catalog 3", loadedCatalog);
    }

    // ---- never twice for the same thing ----------------------------------------------

    @Test
    void theSameDataAgainAfterARestartThatDidNotLoadItDoesNotRestartAgain() {
        unreadable = true;
        catalogArrives("catalog 2");
        recipesArrive("recipes 2");
        tick(A_LONG_TIME);
        assertEquals(1, restarts.size());
        assertEquals("catalog 1", loadedCatalog, "JEI could not read it");

        for (int i = 0; i < 50; i++) {
            assertSame(RestartPlan.Want.TRIED, plan.wantCatalog("catalog 2", false));
            assertSame(RestartPlan.Want.TRIED, plan.wantRecipes("recipes 2", false));
            tick(A_LONG_TIME / 10);
        }
        assertEquals(1, restarts.size(), "asked for once, tried once");

        unreadable = false;
        catalogArrives("catalog 3");
        tick(A_LONG_TIME);
        assertEquals(2, restarts.size(), "other data is a new reason");
    }

    @Test
    void dataJeiLoadedAndThenLostToOtherDataIsAReasonAgainWhenItComesBack() {
        // An item is added, taken away with a reload, and put back with another one: the first
        // restart worked, so nothing says JEI cannot load it.
        for (String now : List.of("2", "1", "2", "1", "2")) {
            catalogArrives("catalog " + now);
            tick(A_LONG_TIME);
            assertEquals("catalog " + now, loadedCatalog);
        }
        assertEquals(5, restarts.size());
        for (String now : List.of("2", "1", "2")) {
            recipesArrive("recipes " + now);
            tick(A_LONG_TIME);
            assertEquals("recipes " + now, loadedRecipes);
        }
        assertEquals(8, restarts.size());
        for (String now : List.of("2", "1", "2")) {
            syncArrives("synced " + now);
            recipeUpdate();
            tick(A_LONG_TIME);
            assertEquals("synced " + now, loadedSynced);
        }
        assertEquals(11, restarts.size());
        for (String now : List.of("2", "1", "2")) {
            sentTags = "tags " + now;
            recipeUpdate();
            tick(A_LONG_TIME);
            assertEquals("tags " + now, loadedTags);
        }
        assertEquals(14, restarts.size());
    }

    @Test
    void dataJeiFailedToLoadAndThenLoadedOnItsOwnIsAReasonAgainWhenItComesBack() {
        unreadable = true;
        catalogArrives("catalog 2");
        recipesArrive("recipes 2");
        tick(A_LONG_TIME);
        assertEquals(1, restarts.size());
        unreadable = false;
        jeiReloads(); // a changed JEI setting restarts it, and now it reads them
        assertEquals("catalog 2", loadedCatalog);
        catalogArrives("catalog 1");
        recipesArrive("recipes 1");
        tick(A_LONG_TIME);
        assertEquals(2, restarts.size());
        catalogArrives("catalog 2");
        recipesArrive("recipes 2");
        tick(A_LONG_TIME);
        assertEquals(3, restarts.size());
        assertEquals("catalog 2", loadedCatalog);
        assertEquals("recipes 2", loadedRecipes);
    }

    @Test
    void aTagWithOtherItemsInItRestartsOnceWithOrWithoutASyncOfTheSameRecipes() {
        sentTags = "tags 2"; // a data pack reload: the tags, then the recipe updates
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
        }
        tick(A_LONG_TIME);
        assertEquals(1, restarts.size(), "a server that does not sync again after a reload");
        assertTrue(restarts.get(0).tags());
        assertFalse(restarts.get(0).sync());

        sentTags = "tags 3";
        syncArrives("synced 1"); // the same recipes: they only name the tag
        recipeUpdate();
        tick(A_LONG_TIME);
        assertEquals(2, restarts.size(), "a server that does");
        assertTrue(restarts.get(1).tags());

        recipeUpdate();
        tick(A_LONG_TIME);
        assertEquals(2, restarts.size(), "read once, not news again");
    }

    @Test
    void tagsJeiCouldNotReadAreRestartedForOnceAndNotForEveryBurstAfter() {
        unreadable = true;
        sentTags = "tags 2";
        for (int i = 0; i < 20; i++) {
            recipeUpdate();
            tick(A_LONG_TIME);
        }
        assertEquals(1, restarts.size());
    }

    @Test
    void dataJeiReadOnItsOwnInTheMeantimeIsNotRestartedFor() {
        catalogArrives("catalog 2");
        tick(5);
        plan.jeiStopped(); // JEI restarts for a reason of its own (a resource reload)
        jeiReloads();
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size(), "it read the new catalog then");
        assertEquals("catalog 2", loadedCatalog);
    }

    @Test
    void aSyncAloneRestartsNothingAndCountsForTheNextUpdate() {
        syncArrives("synced 2");
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size(), "JEI itself waits for the recipe update that follows a sync");
        recipeUpdate();
        tick(RestartPlan.UPDATE_QUIET_TICKS + 1);
        assertEquals(1, restarts.size());
        assertTrue(restarts.get(0).sync());

        recipeUpdate(); // the next update has no sync of its own
        tick(A_LONG_TIME);
        assertEquals(1, restarts.size(), "JEI read that sync when it restarted; it is not news twice");
    }

    // ---- servers that are not, or not yet, known to be CraftBridge servers -----------

    @Test
    void onAServerWithoutCraftBridgeOneUpdateAtATimeIsJeisAtOnceAsWithoutTheMod() {
        plan.forget(); // no hello is out: every attempt went unanswered, or none was made
        for (int i = 1; i <= 10; i++) {
            recipeUpdate();
            assertEquals(i, jeisOwnRestarts, "JEI's own handler, there and then");
            tick(RestartPlan.UPDATE_QUIET_TICKS);
        }
        tick(A_LONG_TIME);
        assertEquals(0, passedOn.size(), "nothing was held, so nothing is answered later");
        assertEquals(0, restarts.size());
    }

    @Test
    void onAServerWithoutCraftBridgeAStormIsTheFirstUpdateAndThenOneRunForTheRest() {
        plan.forget();
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
            if (i % 4 == 0) {
                tick(1);
            }
            assertEquals(1, jeisOwnRestarts, "the first is JEI's at once; no other ran its handler in the packet handler");
            assertEquals(0, passedOn.size(), "nothing more while they are still arriving");
        }
        tick(RestartPlan.UPDATE_QUIET_TICKS);
        assertEquals(0, passedOn.size(), "nor until they have been quiet for the whole of the wait");
        tick(1);
        assertEquals(1, passedOn.size(), "what JEI does with a recipe update, once for the other 199");
        assertEquals(199, passedOn.get(0).updates());
        tick(A_LONG_TIME);
        assertEquals(1, passedOn.size());
        assertEquals(1, jeisOwnRestarts, "two restarts where there were two hundred");
        assertEquals(0, restarts.size(), "and nothing of the plan's own: this is not a CraftBridge server");
    }

    @Test
    void aStormBeforeTheServerAnswersTheHelloWaitsForTheAnswer() {
        // A plugin reload a second or two after joining: the hello is out, not yet answered.
        joinedAndNotAnsweredYet();
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
        }
        tick(RestartPlan.UPDATE_QUIET_TICKS + 40);
        assertEquals(0, jeisOwnRestarts, "not even the first: no sync came, and JEI would drop the synced recipes");
        assertEquals(0, passedOn.size(), "not handed to JEI's handler a moment before the answer");
        assertEquals(0, restarts.size());

        plan.serverAnswered(); // it is a CraftBridge server after all
        tick(A_LONG_TIME);
        assertEquals(0, passedOn.size(), "so JEI's handler never ran");
        assertEquals(0, restarts.size(), "and nothing JEI shows had changed");
        assertEquals(1, unchanged.size());
        assertEquals(200, unchanged.get(0).updates());
    }

    @Test
    void theRecipesAServerSyncsRightAfterAJoinReachJeiAtOnce() {
        // What a CraftBridge server does on a join: the sync, then one more recipe update for
        // JEI to restart on. JEI's handler takes it without dropping anything, as in 0.5.1.
        joinedAndNotAnsweredYet();
        syncArrives("synced 2");
        recipeUpdate();
        assertEquals(1, jeisOwnRestarts, "straight to JEI: joining is as it was");
        assertEquals("synced 2", loadedSynced);
        plan.serverAnswered();
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size());
        assertEquals(0, passedOn.size());
    }

    @Test
    void aStormBeforeTheHelloIsGivenUpOnIsAnsweredByJeiOnceItIs() {
        joinedAndNotAnsweredYet();
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
        }
        tick(RestartPlan.UPDATE_QUIET_TICKS + 40);
        assertEquals(0, passedOn.size());
        plan.serverSilent(); // the last hello went unanswered
        tick(1);
        assertEquals(1, passedOn.size());
        assertEquals(200, passedOn.get(0).updates());
        assertEquals(0, jeisOwnRestarts);
    }

    @Test
    void aHelloThatIsNeverAnsweredNorGivenUpOnDoesNotHoldUpdatesForEver() {
        joinedAndNotAnsweredYet();
        recipeUpdate();
        tick(RestartPlan.LONGEST_WAIT_TICKS - 1);
        assertEquals(0, passedOn.size());
        tick(1);
        assertEquals(1, passedOn.size(), "an update that was held is never lost");
    }

    /** A storm on a server without CraftBridge: the first update is JEI's at once, the rest are held. */
    private void stormWithoutCraftBridge(int updates) {
        int before = jeisOwnRestarts;
        for (int i = 0; i < updates; i++) {
            recipeUpdate();
        }
        assertEquals(before + 1, jeisOwnRestarts);
    }

    @Test
    void theRestOfTwoBurstsIsNeverHandedToJeiCloserThanTheGap() {
        plan.forget();
        stormWithoutCraftBridge(5);
        tick(RestartPlan.UPDATE_QUIET_TICKS + 1);
        assertEquals(1, passedOn.size());
        stormWithoutCraftBridge(5);
        tick(RestartPlan.RESTART_GAP_TICKS - 1);
        assertEquals(1, passedOn.size(), "the second waits for the gap");
        tick(1);
        assertEquals(2, passedOn.size());
    }

    @Test
    void updatesThatNeverPauseOnAServerWithoutCraftBridgeAreAnsweredEveryLongestWaitAtMost() {
        plan.forget();
        int ticks = 3 * RestartPlan.LONGEST_WAIT_TICKS;
        for (int i = 0; i < ticks; i++) {
            recipeUpdate(); // one every tick, for half a minute
            tick(1);
        }
        assertEquals(1, jeisOwnRestarts, "only the very first ran JEI's handler in the packet handler");
        assertTrue(passedOn.size() >= 2 && passedOn.size() <= 3, "about one answer per longest wait: " + passedOn.size());
    }

    @Test
    void nothingReachesJeiWhileItsOwnHandlerIsRunningForABurst() {
        plan.forget();
        stormWithoutCraftBridge(5);
        tickUntil(RestartPlan.Verdict.PASS_ON);
        plan.jeiStopped(); // JEI's handler is stopping and starting it
        for (int i = 0; i < A_LONG_TIME; i++) {
            assertTrue(plan.recipeUpdate(jei), "an update never runs JEI's handler inside itself");
            assertSame(RestartPlan.Verdict.WAIT, plan.tick(jei).verdict());
        }
        jeiReloads();
        plan.restartDone();
        tick(A_LONG_TIME);
        assertEquals(0, passedOn.size(), "what arrived meanwhile was answered by the run it arrived in");
        assertEquals(1, jeisOwnRestarts);
    }

    @Test
    void theRestOfABurstHandedToJeiWaitsForItsRecipeScreenToClose() {
        plan.forget();
        recipeScreenOpen = true;
        stormWithoutCraftBridge(5);
        tick(A_LONG_TIME);
        assertEquals(0, passedOn.size());
        recipeScreenOpen = false;
        tick(1);
        assertEquals(1, passedOn.size());
    }

    // ---- when nothing is held --------------------------------------------------------

    @Test
    void whileJeiIsNotUpEveryUpdateGoesStraightToJei() {
        plan.jeiStopped();
        assertFalse(plan.recipeUpdate(jei), "this is the update JEI starts on when joining");
        plan.forget();
        assertFalse(plan.recipeUpdate(jei), "on any server");
    }

    @Test
    void withNoWayToAnswerLaterNothingIsHeld() {
        canRestart = false;
        canPassOn = false;
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
        }
        assertEquals(200, jeisOwnRestarts, "holding one would lose it: there is no way to answer it later");
    }

    @Test
    void withOnlyJeisOwnHandlerToAnswerWithAStormOnACraftBridgeServerIsStillOneRun() {
        canRestart = false; // a JEI with no restart that is safe for its synced recipes
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
        }
        tick(A_LONG_TIME);
        assertEquals(0, jeisOwnRestarts);
        assertEquals(1, passedOn.size());
        assertEquals(200, passedOn.get(0).updates());
        assertEquals(0, restarts.size());
    }

    @Test
    void withNoHandlerToPassOnToACraftBridgeServersStormIsStillHeld() {
        canPassOn = false; // no loader side; JEI's restart hook is enough on a CraftBridge server
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
        }
        tick(A_LONG_TIME);
        assertEquals(0, jeisOwnRestarts);
        assertEquals(0, passedOn.size());
        assertEquals(1, unchanged.size());

        plan.forget(); // but on another server there would be nothing to answer with
        recipeUpdate();
        assertEquals(1, jeisOwnRestarts);
    }

    @Test
    void aDisconnectWhileWaitingRestartsNothing() {
        catalogArrives("catalog 2");
        recipeUpdate();
        plan.recipeSync();
        tick(5);
        plan.forget();
        plan.jeiStopped();
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size());
        assertFalse(plan.pending());
    }

    @Test
    void aRestartWaitsForJeisRecipeScreenToClose() {
        recipeScreenOpen = true;
        catalogArrives("catalog 2");
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size(), "a restart closes that screen under the player");
        recipeScreenOpen = false;
        tick(1);
        assertEquals(1, restarts.size());
    }

    @Test
    void dataThatArrivesWhileJeiIsDownIsLeftToItsNextStart() {
        plan.jeiStopped();
        catalogArrives("catalog 2");
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size(), "there is no running JEI to restart");
        jeiReloads(); // it starts, and reads the catalog as it does
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size());
        assertEquals("catalog 2", loadedCatalog);
    }

    // ---- the synced recipes JEI dropped ----------------------------------------------

    @Test
    void syncedRecipesJeiDroppedAreHandedBackWithOneRestart() {
        Object synced = new Object();
        lost = synced;
        jeiReloads(); // JEI came up without them; the plan looks once it is quiet
        tick(RestartPlan.UPDATE_QUIET_TICKS);
        assertEquals(0, restarts.size());
        tick(1);
        assertEquals(1, restarts.size());
        assertSame(synced, restarts.get(0).giveBack());
        tick(A_LONG_TIME);
        assertEquals(1, restarts.size(), "JEI kept them: done");
    }

    @Test
    void syncedRecipesJeiDoesNotKeepAreHandedBackOnceAndNoMore() {
        keepsHandedBack = false;
        lost = new Object();
        jeiReloads();
        tick(A_LONG_TIME);
        assertEquals(1, restarts.size());
        for (int i = 0; i < 20; i++) {
            recipeUpdate();
            tick(A_LONG_TIME);
        }
        assertEquals(1, restarts.size(), "handing the same ones back again would be a loop");
    }

    @Test
    void syncedRecipesLostAgainLaterAreMendedAgain() {
        Object synced = new Object();
        lost = synced;
        jeiReloads();
        tick(A_LONG_TIME);
        assertEquals(1, restarts.size());
        assertNull(lost);

        lost = synced; // JEI restarted on its own and dropped them once more
        jeiReloads();
        tick(A_LONG_TIME);
        assertEquals(2, restarts.size());
        assertNull(lost);
    }

    @Test
    void droppedRecipesAreNotLookedForOnAServerThatNeverAnswered() {
        plan.forget();
        lost = new Object();
        jeiReloads();
        stormWithoutCraftBridge(5);
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size(), "another server's JEI is none of the mod's business");
        assertEquals(1, passedOn.size(), "the updates are JEI's to answer");
        assertNull(passedOn.get(0).giveBack());
    }
}
