package com.dierks.craftbridge.client.jei;

import com.dierks.craftbridge.client.CatalogCache;
import com.dierks.craftbridge.link.ItemIdentity;
import com.mojang.logging.LogUtils;
import mezz.jei.api.runtime.IRecipesGui;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

import java.util.HashSet;
import java.util.Set;

/**
 * Restarts JEI when the server sends something JEI was not given: a catalog with custom items
 * it has no tile for (or with other rules for telling them apart), or a set of recipes that
 * differs from the one it loaded. They then show in this session rather than after a rejoin.
 *
 * <p>JEI reads the catalog and the recipes only when it loads its plugins, and on joining that
 * happens before the hello brings them. Without this a new custom item waited for the next
 * join (and, since that join's JEI starts also come before its hello, often the one after).
 *
 * <p>JEI's API has no way to ask for a restart, so this calls JEI's own internal
 * {@code mezz.jei.common.Internal.restartJei()} by reflection — the same hook JEI uses when the
 * server's recipes change — and treats any failure as "rejoin to see them". It compares what
 * the items are, not the catalog's bytes: a textured head can carry a fresh random profile id
 * on every send, and must not restart JEI on every join. The catalog and the recipes arrive
 * together and share one restart.
 */
public final class JeiRestart {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** A moment's grace: a restart the server itself triggers soon after may make this moot. */
    private static final int DELAY_TICKS = 40;
    private static final String JEI_INTERNAL = "mezz.jei.common.Internal";

    /** The custom items and rules of the catalog that asked for a restart; null when none did. */
    private static Set<CustomItems.Key> wantedItems;
    private static ItemIdentity.Rules wantedRules;
    /** The fingerprint of the recipe set that asked for a restart; null when none did. */
    private static Integer wantedRecipes;
    private static int ticksLeft;

    private JeiRestart() {
    }

    /** A catalog arrived. If it lists anything JEI was not given, restart JEI shortly. */
    public static void catalogArrived(CatalogCache.Catalog catalog) {
        Set<CustomItems.Key> keys = CustomItems.keysOf(catalog.stacks(), catalog.rules());
        Set<CustomItems.Key> missing = new HashSet<>(keys);
        missing.removeAll(CustomItems.registered());
        boolean otherRules = !catalog.rules().equals(CustomItems.rules());
        if (missing.isEmpty() && !otherRules) {
            wantedItems = null;
            wantedRules = null;
            return;
        }
        wantedItems = keys;
        wantedRules = catalog.rules();
        ticksLeft = DELAY_TICKS;
        LOGGER.info("CraftBridge: the catalog lists {} custom item(s) JEI does not have yet{}; restarting JEI shortly",
                missing.size(), otherRules ? " and tells them apart differently" : "");
    }

    /**
     * A complete set of recipes arrived (or, with 0, the server sends none any more). If it is
     * not the set JEI loaded, restart JEI shortly.
     */
    public static void recipesArrived(int fingerprint) {
        if (fingerprint == ExactRecipeDisplays.registeredFingerprint()) {
            wantedRecipes = null;
            return;
        }
        wantedRecipes = fingerprint;
        ticksLeft = DELAY_TICKS;
        LOGGER.info("CraftBridge: the server's recipes differ from the ones JEI loaded; restarting JEI shortly");
    }

    /** The connection is gone; a restart for it would be for nothing. */
    public static void forget() {
        wantedItems = null;
        wantedRules = null;
        wantedRecipes = null;
    }

    /** Called every client tick. */
    public static void tick() {
        if (wantedItems == null && wantedRecipes == null) {
            return;
        }
        if (ticksLeft > 0) {
            ticksLeft--;
            return;
        }
        if (upToDate()) {
            // JEI restarted on its own since (the server resent its recipes) and read the new
            // catalog and recipes then. Nothing left to do.
            forget();
            return;
        }
        if (Minecraft.getInstance().gui.screen() instanceof IRecipesGui) {
            return; // a restart closes JEI's recipe screen under the player; wait until they do
        }
        forget();
        restart();
    }

    private static boolean upToDate() {
        boolean items = wantedItems == null
                || (CustomItems.registered().containsAll(wantedItems) && CustomItems.rules().equals(wantedRules));
        boolean recipes = wantedRecipes == null || wantedRecipes == ExactRecipeDisplays.registeredFingerprint();
        return items && recipes;
    }

    private static void restart() {
        try {
            Class<?> internal = Class.forName(JEI_INTERNAL, true, JeiRestart.class.getClassLoader());
            internal.getMethod("restartJei").invoke(null);
            LOGGER.info("CraftBridge: restarted JEI to show the server's new custom items and recipes");
        } catch (Throwable e) {
            // Not there, not accessible, or JEI refused. Nothing is lost but the tiles.
            LOGGER.info("CraftBridge: could not restart JEI ({}); rejoin to see the server's new custom items and recipes",
                    e.toString());
        }
    }
}
