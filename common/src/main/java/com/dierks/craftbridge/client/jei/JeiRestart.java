package com.dierks.craftbridge.client.jei;

import com.dierks.craftbridge.client.CatalogCache;
import com.dierks.craftbridge.link.ItemIdentity;
import com.mojang.logging.LogUtils;
import mezz.jei.api.runtime.IRecipesGui;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

/**
 * The one place that restarts JEI, and that decides whether JEI restarts at all while a
 * CraftBridge server is on the other end.
 *
 * <p><b>Why JEI is restarted.</b> JEI reads the catalog and the recipes only when it loads its
 * plugins, and on joining that happens before the hello brings them. So when the server sends
 * something JEI was not given (a catalog with custom items it has no tile for, or with other
 * rules for telling them apart, or a set of recipes that differs from the one it loaded) JEI is
 * restarted and they show in this session rather than after a rejoin.
 *
 * <p><b>Why JEI is kept from restarting.</b> JEI on Fabric stops and starts itself, inside the
 * packet handler, for every recipe update the server sends, and a Paper server sends one to
 * every player each time any plugin adds or removes a single recipe. A plugin reload that
 * re-registers a hundred recipes was two hundred JEI restarts in a row and a frozen window
 * (0.5.1 and before). JEI 31 also drops the recipes the server synced whenever a recipe update
 * comes without a fresh sync, which every one of those does, and then shows the client's
 * built-in recipes and says the server provides none. So once the server has answered the hello,
 * the loader's side holds those updates back ({@link #holdRecipeUpdate}) and this class answers
 * the whole burst once it is over: with one restart if a recipe sync came with it or the catalog
 * or recipes changed, and with none otherwise. Because JEI's own handler then never runs for an
 * update that had no sync, JEI never drops the synced recipes. If it dropped them all the same
 * (before the hello was answered, or with nothing holding the updates), they are handed back
 * to it and it is restarted once. All of that is decided in {@link RestartPlan}; this class feeds
 * it and carries its answers out.
 *
 * <p><b>How.</b> JEI's API has no way to ask for a restart. JEI 31 has an internal
 * {@code mezz.jei.common.Internal.restartJei()}, a plain stop and start, called here by
 * reflection. JEI 30 has no such hook, but its own answer to a recipe update is exactly a stop
 * and a start, so there the loader runs that ({@link Loader#runJeisRecipeUpdate}). That answer
 * is never used on a JEI where it also drops the synced recipes. With neither, nothing is held
 * and the log says a rejoin shows the new items.
 *
 * <p>A catalog is compared by what its items are, not by its bytes, and so are the recipes
 * ({@code RecipeCache.contentFingerprint}): a textured head carries a fresh random profile id
 * every time a plugin builds it, and must not restart JEI on every join or reload.
 */
public final class JeiRestart {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String JEI_INTERNAL = "mezz.jei.common.Internal";

    /** What only the loader's side can do. Fabric supplies one; NeoForge has none and needs none. */
    public interface Loader {

        /**
         * Run JEI's own answer to a recipe update now: it stops and starts.
         *
         * @return false when JEI's handler could not be reached
         */
        boolean runJeisRecipeUpdate();

        /** The recipes the server synced that the loader still holds, or null when it holds none. */
        Object heldSyncedRecipes();

        /** Announce those recipes again, as when they arrived; JEI takes them back. */
        void announceSyncedRecipes();
    }

    /** The custom items and rules of a catalog. */
    private record CatalogWant(Set<CustomItems.Key> items, ItemIdentity.Rules rules) {
    }

    /** A set of exact recipes: the same set whenever it shows the same, whatever its bytes. */
    private record RecipesWant(int fingerprint, int content) {

        @Override
        public boolean equals(Object other) {
            return other instanceof RecipesWant want && want.content == content;
        }

        @Override
        public int hashCode() {
            return content;
        }
    }

    private static final RestartPlan PLAN = new RestartPlan();

    private static final RestartPlan.Jei JEI = new RestartPlan.Jei() {

        @Override
        public boolean hasCatalog(Object catalog) {
            CatalogWant want = (CatalogWant) catalog;
            return CustomItems.registered().containsAll(want.items()) && CustomItems.rules().equals(want.rules());
        }

        @Override
        public boolean hasRecipes(Object recipes) {
            RecipesWant want = (RecipesWant) recipes;
            return want.fingerprint() == ExactRecipeDisplays.registeredFingerprint()
                    || want.content() == ExactRecipeDisplays.registeredContent();
        }

        @Override
        public Object lostSyncedRecipes() {
            Loader with = loader;
            look();
            if (with == null || fallbackCheck == null) {
                return null;
            }
            try {
                return Boolean.TRUE.equals(fallbackCheck.invoke(null)) ? with.heldSyncedRecipes() : null;
            } catch (Throwable e) {
                return null;
            }
        }

        @Override
        public boolean recipeScreenOpen() {
            Minecraft client = Minecraft.getInstance();
            return client != null && client.gui.screen() instanceof IRecipesGui;
        }
    };

    private static volatile Loader loader;

    /** JEI's internals, looked for once. */
    private static boolean looked;
    /** {@code Internal.restartJei()}: JEI 31 and later. */
    private static Method restartHook;
    /** {@code Internal.hasClientFallbackRecipes()}: JEI shows the client's built-in recipes. */
    private static Method fallbackCheck;
    /**
     * Whether JEI's own answer to a recipe update may drop the synced recipes (it has
     * {@code Internal.clearClientRecipes()}, JEI 31 and later). Assumed until seen otherwise.
     */
    private static boolean handlerDropsRecipes = true;
    private static boolean saidCannotRestart;

    private JeiRestart() {
    }

    // ---- from the loader -------------------------------------------------------------

    /** The loader can reach JEI's own handler; from then on recipe updates may be held. */
    public static void setLoader(Loader with) {
        loader = with;
    }

    /**
     * The server sent a recipe update, which JEI would answer by restarting at once.
     *
     * @return true when it is held here, to be answered once the burst is over, and JEI's own
     *         handler must not run now; false when it must, exactly as without the mod
     */
    public static boolean holdRecipeUpdate() {
        return PLAN.recipeUpdate(canRestart());
    }

    /** The server synced its recipes (Fabric's recipe sync). */
    public static void recipeSyncArrived() {
        PLAN.recipeSync();
    }

    // ---- from the link ---------------------------------------------------------------

    /** The server answered the hello: it is a CraftBridge server. */
    public static void serverAnswered() {
        PLAN.serverAnswered();
    }

    /** A catalog arrived. If it lists anything JEI was not given, restart JEI shortly. */
    public static void catalogArrived(CatalogCache.Catalog catalog) {
        Set<CustomItems.Key> keys = CustomItems.keysOf(catalog.stacks(), catalog.rules());
        CatalogWant want = new CatalogWant(Set.copyOf(keys), catalog.rules());
        Set<CustomItems.Key> missing = new HashSet<>(keys);
        missing.removeAll(CustomItems.registered());
        boolean otherRules = !catalog.rules().equals(CustomItems.rules());
        switch (PLAN.wantCatalog(want, JEI.hasCatalog(want))) {
            case WANTED -> LOGGER.info("CraftBridge: the catalog lists {} custom item(s) JEI does not have yet{};"
                            + " restarting JEI shortly", missing.size(),
                    otherRules ? " and tells them apart differently" : "");
            case TRIED -> LOGGER.info("CraftBridge: JEI was restarted for this catalog and still lacks {} of its"
                    + " custom item(s); not restarting it again for the same catalog", missing.size());
            case LOADED -> {
            }
        }
    }

    /**
     * A complete set of recipes arrived (or, with 0 and 0, the server sends none any more). If
     * it is not the set JEI loaded, restart JEI shortly.
     *
     * @param fingerprint a number for the set's bytes
     * @param content     a number for what the set shows ({@code RecipeCache.contentFingerprint})
     */
    public static void recipesArrived(int fingerprint, int content) {
        RecipesWant want = new RecipesWant(fingerprint, content);
        boolean sameBytes = fingerprint == ExactRecipeDisplays.registeredFingerprint();
        switch (PLAN.wantRecipes(want, JEI.hasRecipes(want))) {
            case WANTED -> LOGGER.info("CraftBridge: the server's recipes differ from the ones JEI loaded;"
                    + " restarting JEI shortly");
            case TRIED -> LOGGER.info("CraftBridge: JEI was restarted for these recipes and did not load them;"
                    + " not restarting it again for the same recipes");
            case LOADED -> {
                if (!sameBytes) {
                    LOGGER.info("CraftBridge: the server sent its recipes again with other bytes and the same"
                            + " content; JEI not restarted");
                }
            }
        }
    }

    /** The connection is gone; a restart for it would be for nothing. */
    public static void forget() {
        PLAN.forget();
    }

    // ---- from JEI --------------------------------------------------------------------

    /** JEI has loaded its plugins and is up. */
    static void jeiStarted() {
        PLAN.jeiStarted();
    }

    static void jeiStopped() {
        PLAN.jeiStopped();
    }

    // ---- ticking ---------------------------------------------------------------------

    /** Called every client tick. Nothing here ever runs inside a packet handler or inside JEI. */
    public static void tick() {
        if (!PLAN.pending()) {
            JeiSelfCheck.tick(); // not while a restart may be about to replace what it would describe
        }
        RestartPlan.Decision decision = PLAN.tick(JEI);
        switch (decision.verdict()) {
            case UNCHANGED -> LOGGER.info("CraftBridge: {} recipe update(s) from the server changed nothing JEI"
                    + " shows; JEI not restarted", decision.updates());
            case RESTART -> restart(decision);
            case WAIT, NOTHING -> {
            }
        }
    }

    /** Whether there is a way to restart JEI that cannot cost it the synced recipes. */
    private static boolean canRestart() {
        look();
        return restartHook != null || (!handlerDropsRecipes && loader != null);
    }

    private static void look() {
        if (looked) {
            return;
        }
        looked = true;
        try {
            Class<?> internal = Class.forName(JEI_INTERNAL, true, JeiRestart.class.getClassLoader());
            restartHook = find(internal, "restartJei");
            fallbackCheck = find(internal, "hasClientFallbackRecipes");
            handlerDropsRecipes = find(internal, "clearClientRecipes") != null;
        } catch (Throwable e) {
            // JEI's internals are not where they were: nothing is held, nothing is restarted.
            LOGGER.info("CraftBridge: JEI's internals are not as expected ({}); recipe updates are left to JEI",
                    e.toString());
        }
    }

    private static Method find(Class<?> owner, String name) {
        try {
            return owner.getMethod(name);
        } catch (NoSuchMethodException | SecurityException e) {
            return null;
        }
    }

    private static void restart(RestartPlan.Decision why) {
        try {
            look();
            Loader with = loader;
            if (restartHook == null && (handlerDropsRecipes || with == null)) {
                cannotRestart();
                return;
            }
            if (why.giveBack() != null && with != null) {
                LOGGER.info("CraftBridge: JEI dropped the recipes the server synced; handing them back");
                with.announceSyncedRecipes();
            }
            if (restartHook != null) {
                restartHook.invoke(null);
            } else if (!with.runJeisRecipeUpdate()) {
                cannotRestart();
                return;
            }
            LOGGER.info("CraftBridge: restarted JEI once for {}", describe(why));
        } catch (Throwable e) {
            Throwable cause = e instanceof InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            // Not accessible, or JEI refused. Nothing is lost but the tiles.
            LOGGER.info("CraftBridge: could not restart JEI ({}); rejoin to see the server's new custom items and"
                    + " recipes", cause.toString());
        } finally {
            PLAN.restartDone();
        }
    }

    private static void cannotRestart() {
        if (!saidCannotRestart) {
            saidCannotRestart = true;
            LOGGER.info("CraftBridge: this JEI offers no way to restart it; rejoin to see the server's new custom"
                    + " items and recipes");
        }
    }

    private static String describe(RestartPlan.Decision why) {
        StringBuilder reasons = new StringBuilder();
        if (why.catalog()) {
            reasons.append("new custom items");
        }
        if (why.recipes()) {
            reasons.append(reasons.isEmpty() ? "" : ", ").append("new exact recipes");
        }
        if (why.sync()) {
            reasons.append(reasons.isEmpty() ? "" : ", ").append("newly synced recipes");
        }
        if (why.giveBack() != null) {
            reasons.append(reasons.isEmpty() ? "" : ", ").append("the synced recipes JEI had dropped");
        }
        if (why.updates() > 0) {
            reasons.append(" (").append(why.updates()).append(" recipe update(s) held)");
        }
        return reasons.toString();
    }
}
