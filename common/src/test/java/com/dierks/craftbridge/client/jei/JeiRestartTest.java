package com.dierks.craftbridge.client.jei;

import com.dierks.craftbridge.client.TestGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link JeiRestart} against the pinned JEI's own {@code Internal}: which way of restarting it
 * finds there, that it holds a storm of recipe updates and answers it once, and that on a JEI
 * whose own handler drops the synced recipes that handler is never what it restarts with.
 *
 * <p>There is no running JEI here. Its restart hook, where the pinned JEI has one, is pointed at
 * a counter; the loader's side is a counter too.
 */
class JeiRestartTest {

    /** Long enough for every wait in the plan to run out. */
    private static final int A_LONG_TIME = 5 * RestartPlan.LONGEST_WAIT_TICKS;

    private static boolean jeiHasRestartHook;
    private static boolean jeisHandlerDropsRecipes;
    private static int hookRuns;

    private static final class CountingLoader implements JeiRestart.Loader {
        private int handlerRuns;

        @Override
        public boolean runJeisRecipeUpdate() {
            handlerRuns++;
            return true;
        }

        @Override
        public Object heldSyncedRecipes() {
            return null;
        }

        @Override
        public void announceSyncedRecipes() {
        }
    }

    private final CountingLoader loader = new CountingLoader();

    @BeforeAll
    static void findJeisInternals() throws ReflectiveOperationException {
        TestGame.registries();
        Class<?> internal = Class.forName("mezz.jei.common.Internal");
        jeisHandlerDropsRecipes = has(internal, "clearClientRecipes");
        jeiHasRestartHook = has(internal, "restartJei");
        if (jeiHasRestartHook) {
            // What JEI's own client start-up does with its lifecycle handler's restart.
            Method set = internal.getMethod("setRestartJeiRunnable", Runnable.class);
            set.invoke(null, (Runnable) () -> hookRuns++);
        }
    }

    private static boolean has(Class<?> owner, String method) {
        try {
            owner.getMethod(method);
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    @BeforeEach
    void aCraftBridgeServerWithJeiUp() {
        hookRuns = 0;
        JeiRestart.forget();
        JeiRestart.setLoader(loader);
        JeiRestart.jeiStarted();
        JeiRestart.serverAnswered();
        tick(A_LONG_TIME);
    }

    @AfterEach
    void gone() {
        JeiRestart.forget();
        JeiRestart.jeiStopped();
        JeiRestart.setLoader(null);
    }

    private static void tick(int ticks) {
        for (int i = 0; i < ticks; i++) {
            JeiRestart.tick();
        }
    }

    private int restarts() {
        return hookRuns + loader.handlerRuns;
    }

    @Test
    void thePinnedJeiCanBeRestartedWithoutCostingItTheSyncedRecipes() {
        assertTrue(jeiHasRestartHook || !jeisHandlerDropsRecipes,
                "this JEI has no restart hook and its recipe-update handler drops the synced recipes:"
                        + " the mod has no safe way to restart it, and would hold nothing");
    }

    @Test
    void aStormOfTwoHundredRecipeUpdatesIsHeldAndRestartsNothing() {
        for (int i = 0; i < 200; i++) {
            assertTrue(JeiRestart.holdRecipeUpdate(), "update " + i + " would have restarted JEI in the packet handler");
        }
        tick(A_LONG_TIME);
        assertEquals(0, restarts(), "no recipe sync came with them and nothing else changed");
    }

    @Test
    void aStormWithARecipeSyncIsAnsweredWithOneRestartThatCannotDropTheSyncedRecipes() {
        JeiRestart.recipeSyncArrived();
        for (int i = 0; i < 200; i++) {
            assertTrue(JeiRestart.holdRecipeUpdate());
        }
        assertEquals(0, restarts());
        tick(RestartPlan.UPDATE_QUIET_TICKS);
        assertEquals(0, restarts(), "not before the updates have been quiet for the whole wait");
        tick(A_LONG_TIME);
        assertEquals(1, restarts());
        if (jeisHandlerDropsRecipes) {
            assertEquals(0, loader.handlerRuns, "on this JEI its own handler may drop the synced recipes: never that way");
            assertEquals(1, hookRuns);
        } else {
            assertEquals(1, loader.handlerRuns, "on this JEI its own handler is a plain stop and start");
        }
    }

    @Test
    void recipesThatDifferRestartOnceAndTheSameContentWithOtherBytesNeverAgain() {
        // JEI has loaded no exact recipes here, so any set is news once.
        JeiRestart.recipesArrived(1234, 99);
        JeiRestart.recipesArrived(1234, 99);
        tick(A_LONG_TIME);
        assertEquals(1, restarts());
        // The same recipes with other bytes (a head's random profile id), while this test's JEI
        // still has not loaded them: it was restarted for them once already.
        for (int i = 0; i < 20; i++) {
            JeiRestart.recipesArrived(5000 + i, 99);
            tick(A_LONG_TIME);
        }
        assertEquals(1, restarts());
    }

    @Test
    void noRecipesAtAllIsWhatJeiHasWhenItLoadedNone() {
        JeiRestart.recipesArrived(0, 0);
        tick(A_LONG_TIME);
        assertEquals(0, restarts());
    }

    @Test
    void onAServerThatNeverAnsweredNothingIsHeld() {
        JeiRestart.forget();
        for (int i = 0; i < 200; i++) {
            assertFalse(JeiRestart.holdRecipeUpdate(), "JEI's own handler runs, exactly as without the mod");
        }
        tick(A_LONG_TIME);
        assertEquals(0, restarts());
    }

    @Test
    void beforeJeiIsUpNothingIsHeld() {
        JeiRestart.jeiStopped();
        assertFalse(JeiRestart.holdRecipeUpdate(), "the recipe update JEI starts on when joining must reach it");
    }

    @Test
    void withNoSafeWayToRestartJeiNothingIsHeld() {
        JeiRestart.setLoader(null);
        // With a restart hook (JEI 31) the loader is not needed; without one (JEI 30) it is the
        // only way, and holding an update that can never be answered would lose it.
        assertEquals(jeiHasRestartHook, JeiRestart.holdRecipeUpdate());
    }
}
