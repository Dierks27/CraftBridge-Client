package com.dierks.craftbridge.client.jei;

import com.dierks.craftbridge.client.ExactRecipes;
import com.dierks.craftbridge.client.RecipeCache;
import com.mojang.logging.LogUtils;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Puts the server's recipes, with their real ingredients ({@link ExactRecipes}), into JEI's own
 * crafting, furnace, smoker, blast furnace and campfire categories.
 *
 * <p><b>One recipe, not two.</b> On Fabric the same recipes also reach JEI through
 * {@code fabric:recipe_sync}, with ingredients reduced to plain item types. The two copies have
 * the same recipe id, so once JEI is up each synced copy that has an exact twin is hidden
 * through JEI's recipe manager: the page shows the Brownie once, made of Batter and Chocolate.
 * A recipe that has no exact twin (vanilla's, or one the link left out) is not touched. On
 * NeoForge a Paper server's recipes never arrive at all, so there is nothing to hide and these
 * are the only copy JEI has.
 *
 * <p>JEI takes recipes when it loads its plugins, so what is registered is the set stored from
 * the server's last send ({@link RecipeCache}); {@link JeiRestart} reloads JEI when a different
 * set arrives.
 */
final class ExactRecipeDisplays {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** What JEI was last given: 0 fingerprint for nothing. */
    private static volatile RecipeCache.Loaded registered = RecipeCache.Loaded.NONE;

    private ExactRecipeDisplays() {
    }

    /** The fingerprint of the set JEI last loaded, or 0 when it loaded none. */
    static int registeredFingerprint() {
        return registered.fingerprint();
    }

    /** Called while JEI loads its plugins: hand it the stored set. */
    static void register(IRecipeRegistration registration) {
        RecipeCache.Loaded loaded = RecipeCache.load();
        ExactRecipes.Built recipes = loaded.recipes();
        add(registration, RecipeTypes.CRAFTING, recipes.crafting());
        add(registration, RecipeTypes.SMELTING, recipes.smelting());
        add(registration, RecipeTypes.SMOKING, recipes.smoking());
        add(registration, RecipeTypes.BLASTING, recipes.blasting());
        add(registration, RecipeTypes.CAMPFIRE_COOKING, recipes.campfire());
        registered = loaded;
        if (recipes.size() > 0) {
            LOGGER.info("CraftBridge: gave JEI {} of the server's recipe(s) with their exact ingredients"
                            + " ({} crafting, {} furnace, {} smoker, {} blast furnace, {} campfire)", recipes.size(),
                    recipes.crafting().size(), recipes.smelting().size(), recipes.smoking().size(),
                    recipes.blasting().size(), recipes.campfire().size());
        }
    }

    private static <T> void add(IRecipeRegistration registration, IRecipeType<T> type, List<T> recipes) {
        if (!recipes.isEmpty()) {
            registration.addRecipes(type, recipes);
        }
    }

    /** Called once JEI is up: hide the plain-typed synced copy of every recipe registered above. */
    static void hideSyncedTwins(IRecipeManager manager) {
        ExactRecipes.Built recipes = registered.recipes();
        if (recipes.size() == 0) {
            return;
        }
        int hidden = 0;
        try {
            hidden += hideTwins(manager, RecipeTypes.CRAFTING, recipes.crafting());
            hidden += hideTwins(manager, RecipeTypes.SMELTING, recipes.smelting());
            hidden += hideTwins(manager, RecipeTypes.SMOKING, recipes.smoking());
            hidden += hideTwins(manager, RecipeTypes.BLASTING, recipes.blasting());
            hidden += hideTwins(manager, RecipeTypes.CAMPFIRE_COOKING, recipes.campfire());
        } catch (RuntimeException e) {
            // Worst case a recipe shows twice, once with plain ingredients. Never JEI's problem.
            LOGGER.warn("CraftBridge: could not hide the synced copies of the server's recipes: {}", e.toString());
        }
        LOGGER.info("CraftBridge: hid {} synced recipe(s) that JEI now shows with their exact ingredients", hidden);
    }

    private static <R extends Recipe<?>> int hideTwins(IRecipeManager manager, IRecipeType<RecipeHolder<R>> type,
                                                        List<RecipeHolder<R>> exact) {
        if (exact.isEmpty()) {
            return 0;
        }
        Map<ResourceKey<Recipe<?>>, RecipeHolder<R>> mine = new HashMap<>();
        for (RecipeHolder<R> holder : exact) {
            mine.put(holder.id(), holder);
        }
        List<RecipeHolder<R>> twins = manager.createRecipeLookup(type).get()
                .filter(holder -> {
                    RecipeHolder<R> own = mine.get(holder.id());
                    return own != null && own != holder;
                })
                .toList();
        if (!twins.isEmpty()) {
            manager.hideRecipes(type, twins);
        }
        return twins.size();
    }
}
