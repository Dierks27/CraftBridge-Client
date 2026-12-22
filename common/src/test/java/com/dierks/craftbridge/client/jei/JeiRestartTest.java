package com.dierks.craftbridge.client.jei;

import com.dierks.craftbridge.client.CatalogCache;
import com.dierks.craftbridge.client.ClientRegistries;
import com.dierks.craftbridge.client.TestGame;
import com.dierks.craftbridge.link.ItemIdentity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.OptionalInt;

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
        /** The synced recipes the loader holds: a new object for every sync, as in the game. */
        private Object held;
        /** What they show; empty when that cannot be worked out. */
        private OptionalInt content = OptionalInt.empty();
        private int contentAsked;

        /** The server syncs its recipes: a new set of objects, whatever is in it. */
        void synced(int showing) {
            held = new Object();
            content = OptionalInt.of(showing);
            JeiRestart.recipeSyncArrived();
        }

        @Override
        public boolean runJeisRecipeUpdate() {
            handlerRuns++;
            return true;
        }

        @Override
        public Object heldSyncedRecipes() {
            return held;
        }

        @Override
        public void announceSyncedRecipes() {
        }

        @Override
        public OptionalInt contentOf(Object heldSyncedRecipes) {
            contentAsked++;
            return content;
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
        JeiRestart.registries = ClientRegistries::current;
        CustomItems.registered(List.of(), List.of(), ItemIdentity.Rules.LEGACY);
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
    void thePinnedJeiSaysWhetherItHasTheSyncedRecipes() throws ReflectiveOperationException {
        // What the mod asks when JEI starts, to know which recipes it read. Without it every
        // sync that comes with an update restarts JEI once, changed or not.
        Class<?> internal = Class.forName("mezz.jei.common.Internal");
        assertEquals(boolean.class, internal.getMethod("hasClientSyncedRecipes").getReturnType());
        assertEquals(false, internal.getMethod("hasClientSyncedRecipes").invoke(null), "none were ever synced here");
    }

    @Test
    void aStormWithASyncOfTheRecipesJeiAlreadyReadRestartsNothing() {
        loader.synced(7);
        JeiRestart.jeiStarted(true); // JEI came up with them
        tick(A_LONG_TIME);
        assertEquals(0, restarts());

        // What a server does that sends everything again after every burst: the same recipes
        // as new objects, then a recipe update.
        for (int burst = 0; burst < 5; burst++) {
            loader.synced(7);
            for (int i = 0; i < 200; i++) {
                assertTrue(JeiRestart.holdRecipeUpdate());
            }
            tick(A_LONG_TIME);
        }
        assertEquals(0, restarts(), "the same recipes again are nothing new for JEI to read");
        int asked = loader.contentAsked;
        JeiRestart.jeiStarted(true); // JEI starts again while the loader holds the same set
        JeiRestart.jeiStarted(true);
        assertEquals(asked, loader.contentAsked, "worked out once for each set the server syncs");
        tick(A_LONG_TIME);

        loader.synced(8); // other recipes
        assertTrue(JeiRestart.holdRecipeUpdate());
        tick(A_LONG_TIME);
        assertEquals(1, restarts());
    }

    @Test
    void aSyncWhoseContentCannotBeWorkedOutIsTakenAsNew() {
        loader.synced(7);
        JeiRestart.jeiStarted(true);
        tick(A_LONG_TIME);
        loader.synced(7);
        loader.content = OptionalInt.empty(); // a recipe this client cannot write out
        assertTrue(JeiRestart.holdRecipeUpdate());
        tick(A_LONG_TIME);
        assertEquals(1, restarts(), "nothing is concluded from a comparison that could not be made");
    }

    @Test
    void aSyncAfterJeiStartedOnTheClientsBuiltInRecipesRestartsItOnce() {
        loader.synced(7);
        JeiRestart.jeiStarted(false); // JEI is on the client's built-in recipes, though the loader holds these
        tick(A_LONG_TIME);
        loader.synced(7); // the same recipes, synced again
        tick(A_LONG_TIME);
        assertEquals(0, restarts(), "no recipe update came yet");
        assertTrue(JeiRestart.holdRecipeUpdate());
        tick(A_LONG_TIME);
        assertEquals(1, restarts(), "the synced recipes are news to a JEI that has not read them");
    }

    @Test
    void aStormWithARecipeSyncIsAnsweredWithOneRestartThatCannotDropTheSyncedRecipes() {
        loader.synced(7);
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

    /** A custom item as a catalog lists it: known by its name, with one line of lore. */
    private static ItemStack custom(String name, String lore) {
        ItemStack stack = new ItemStack(Items.WHEAT_SEEDS);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(lore))));
        return stack;
    }

    /** The server sends a catalog of these; if JEI is restarted for it, it reads it. */
    private int catalogArrives(ItemStack... items) {
        int before = restarts();
        JeiRestart.catalogArrived(new CatalogCache.Catalog(List.of(items), ItemIdentity.Rules.LEGACY));
        tick(A_LONG_TIME);
        if (restarts() > before) {
            CustomItems.registered(List.of(items), List.of(), ItemIdentity.Rules.LEGACY);
            JeiRestart.jeiStarted(false);
            tick(A_LONG_TIME);
        }
        return restarts() - before;
    }

    @Test
    void aCatalogRestartsJeiForANewLookOfAnItemItHasAndForOneThatIsGone() {
        ItemStack carrot = custom("Carrot Seeds", "Plant them");
        ItemStack onion = custom("Onion Seeds", "Plant them");
        assertEquals(1, catalogArrives(carrot, onion), "new items");
        assertEquals(0, catalogArrives(onion.copy(), carrot.copy()), "the same ones in another order");

        ItemStack reworded = custom("Onion Seeds", "Plant them in spring");
        assertEquals(CustomItems.keyOf(onion), CustomItems.keyOf(reworded), "the same item to JEI");
        assertEquals(1, catalogArrives(carrot, reworded), "whose tile would go on showing the old lore");
        assertEquals(0, catalogArrives(carrot, reworded));

        assertEquals(1, catalogArrives(carrot), "an item the server took away must not keep its tile");
        assertEquals(1, catalogArrives(carrot, reworded), "and gets it back when it returns");
    }

    @Test
    void anItemJeiAlreadyHasFromASyncedRecipeIsNotRestartedForWhenTheCatalogListsItToo() {
        ItemStack carrot = custom("Carrot Seeds", "Plant them");
        ItemStack saved = custom("Saved Mid-Session", "By an admin");
        CustomItems.registered(List.of(carrot), List.of(saved), ItemIdentity.Rules.LEGACY);
        assertEquals(0, catalogArrives(carrot), "not the catalog's: its absence there says nothing");
        assertEquals(0, catalogArrives(carrot, saved));
        assertEquals(1, catalogArrives(carrot, custom("Saved Mid-Session", "Another look")));
    }

    @Test
    void aTagThatGainedAnItemRestartsJeiOnceThoughTheRecipesAreTheSame() {
        JeiRestart.registries = TestGame::registries;
        List<Item> before = TestGame.planks(List.of(Items.OAK_PLANKS));
        try {
            loader.synced(7);
            JeiRestart.jeiStarted(true);
            tick(A_LONG_TIME);
            assertTrue(JeiRestart.holdRecipeUpdate());
            tick(A_LONG_TIME);
            assertEquals(0, restarts());

            TestGame.planks(List.of(Items.OAK_PLANKS, Items.STONE)); // /minecraft:reload with an edited pack
            loader.synced(7);
            assertTrue(JeiRestart.holdRecipeUpdate());
            tick(A_LONG_TIME);
            assertEquals(1, restarts());
            JeiRestart.jeiStarted(true);
            tick(A_LONG_TIME);
            assertTrue(JeiRestart.holdRecipeUpdate());
            tick(A_LONG_TIME);
            assertEquals(1, restarts());
        } finally {
            TestGame.planks(before);
        }
    }

    @Test
    void noRecipesAtAllIsWhatJeiHasWhenItLoadedNone() {
        JeiRestart.recipesArrived(0, 0);
        tick(A_LONG_TIME);
        assertEquals(0, restarts());
    }

    @Test
    void onAServerWithoutCraftBridgeAStormIsTheFirstUpdateAndOneRunOfJeisOwnHandlerForTheRest() {
        JeiRestart.forget();
        assertFalse(JeiRestart.holdRecipeUpdate(), "the first of a burst is JEI's at once, as without the mod");
        for (int i = 1; i < 200; i++) {
            assertTrue(JeiRestart.holdRecipeUpdate(), "update " + i + " would have restarted JEI in the packet handler");
        }
        assertEquals(0, restarts());
        tick(A_LONG_TIME);
        assertEquals(1, loader.handlerRuns, "what JEI does with a recipe update, once for the rest of the burst");
        assertEquals(0, hookRuns, "and nothing of the mod's own on a server that is not a CraftBridge server");

        assertFalse(JeiRestart.holdRecipeUpdate(), "and a lone update long after is JEI's at once again");
        tick(A_LONG_TIME);
        assertEquals(1, loader.handlerRuns);
    }

    @Test
    void theRecipesAServerSyncsRightAfterAJoinGoStraightToJei() {
        JeiRestart.forget();
        JeiRestart.connecting();
        loader.synced(7);
        assertFalse(JeiRestart.holdRecipeUpdate(), "JEI's handler takes a sync and its update as it did in 0.5.1");
    }

    @Test
    void aStormBeforeTheHelloIsAnsweredWaitsAndThenNeverReachesJeisHandler() {
        JeiRestart.forget();
        JeiRestart.connecting(); // joined; the hello is out
        for (int i = 0; i < 200; i++) {
            assertTrue(JeiRestart.holdRecipeUpdate());
        }
        tick(RestartPlan.UPDATE_QUIET_TICKS + 40);
        assertEquals(0, restarts(), "not handed to JEI a moment before the server answers");
        JeiRestart.serverAnswered();
        tick(A_LONG_TIME);
        assertEquals(0, restarts(), "a CraftBridge server after all, and nothing JEI shows changed");
    }

    @Test
    void aStormOnAServerThatNeverAnswersIsHandedToJeiOnceTheHelloIsGivenUpOn() {
        JeiRestart.forget();
        JeiRestart.connecting();
        for (int i = 0; i < 200; i++) {
            assertTrue(JeiRestart.holdRecipeUpdate());
        }
        tick(RestartPlan.UPDATE_QUIET_TICKS + 40);
        assertEquals(0, restarts());
        JeiRestart.serverSilent();
        tick(1);
        assertEquals(1, loader.handlerRuns);
        assertEquals(0, hookRuns);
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
        // On a server that is not a CraftBridge server only JEI's own handler may answer, and
        // without the loader's side there is no reaching it.
        JeiRestart.forget();
        assertFalse(JeiRestart.holdRecipeUpdate());
    }
}
