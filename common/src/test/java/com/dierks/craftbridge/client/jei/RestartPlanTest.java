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
 * server last sent, and that restarts itself for every recipe update the plan does not hold.
 */
class RestartPlanTest {

    /** Long enough for any timer in the plan to run out several times over. */
    private static final int A_LONG_TIME = 5 * RestartPlan.LONGEST_WAIT_TICKS;

    private final RestartPlan plan = new RestartPlan();

    /** What the server last sent, on disk for JEI's next start. */
    private Object sentCatalog = "catalog 1";
    private Object sentRecipes = "recipes 1";
    /** What JEI read when it last started. */
    private Object loadedCatalog = "catalog 1";
    private Object loadedRecipes = "recipes 1";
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
    private final List<RestartPlan.Decision> unchanged = new ArrayList<>();
    private boolean canRestart = true;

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
        public Object lostSyncedRecipes() {
            return lost;
        }

        @Override
        public boolean recipeScreenOpen() {
            return recipeScreenOpen;
        }
    };

    @BeforeEach
    void aCraftBridgeServerWithJeiUp() {
        plan.jeiStarted();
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
        }
        plan.jeiStarted();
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
                case UNCHANGED -> unchanged.add(decision);
                case WAIT, NOTHING -> {
                }
            }
        }
    }

    /** The server sends a recipe update: held by the plan, or JEI restarts there and then. */
    private void recipeUpdate() {
        if (!plan.recipeUpdate(canRestart)) {
            jeisOwnRestarts++;
            jeiReloads();
        }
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
                plan.recipeSync();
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
        RestartPlan.Decision decision = plan.tick(jei);
        while (decision.verdict() != RestartPlan.Verdict.RESTART) {
            decision = plan.tick(jei);
        }
        // The restart is now being carried out: JEI is stopping and starting.
        plan.jeiStopped();
        catalogArrives("catalog 3");
        plan.recipeSync();
        for (int i = 0; i < A_LONG_TIME; i++) {
            assertTrue(plan.recipeUpdate(true), "an update never runs JEI's handler inside a restart");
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
        plan.recipeSync();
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

    // ---- when nothing is held --------------------------------------------------------

    @Test
    void onAServerThatNeverAnsweredEveryUpdateGoesStraightToJei() {
        plan.forget();
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
        }
        assertEquals(200, jeisOwnRestarts, "exactly as without the mod");
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size());
    }

    @Test
    void whileJeiIsNotUpEveryUpdateGoesStraightToJei() {
        plan.jeiStopped();
        assertFalse(plan.recipeUpdate(true), "this is the update JEI starts on when joining");
    }

    @Test
    void withNoWayToRestartJeiNothingIsHeld() {
        canRestart = false;
        for (int i = 0; i < 200; i++) {
            recipeUpdate();
        }
        assertEquals(200, jeisOwnRestarts, "holding one would lose it: there is no way to answer it later");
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
        recipeUpdate();
        tick(A_LONG_TIME);
        assertEquals(0, restarts.size(), "another server's JEI is none of the mod's business");
    }
}
