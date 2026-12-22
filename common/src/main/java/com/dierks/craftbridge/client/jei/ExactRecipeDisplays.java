package com.dierks.craftbridge.client.jei;

import com.dierks.craftbridge.client.ExactRecipes;
import com.dierks.craftbridge.client.RecipeCache;
import com.mojang.logging.LogUtils;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Puts the server's recipes, with their real ingredients ({@link ExactRecipes}), into JEI's own
 * crafting, furnace, smoker, blast furnace and campfire categories.
 *
 * <p><b>One recipe, not two.</b> On Fabric the same recipes also reach JEI through
 * {@code fabric:recipe_sync}, with ingredients reduced to plain item types. Once JEI is up each
 * synced copy that has an exact twin is hidden through JEI's recipe manager: the page shows the
 * Brownie once, made of Batter and Chocolate. A recipe that has no exact twin (vanilla's, or one
 * the link left out) is not touched. On NeoForge a Paper server's recipes never arrive at all,
 * so there is nothing to hide and these are the only copy JEI has.
 *
 * <p><b>Their own ids.</b> A {@link RecipeHolder} equals another by id alone, and JEI drops
 * equal recipes from what it shows, keeping the first: its own plugin's, the synced copy. In
 * 0.5.0 the exact copies kept the server's ids, so JEI never showed one of them while a synced
 * copy existed, and hiding the synced copies then left no recipe at all. Each exact copy
 * therefore goes in under an id of its own ({@link #exactId}).
 *
 * <p><b>Never less than before.</b> A synced copy is hidden only when JEI itself hands back the
 * exact copy from a lookup, and after hiding every exact copy is looked for again: if one is
 * gone, everything hidden for that category is shown again. The worst case is the recipe twice,
 * or with plain ingredients, as before 0.5.0.
 *
 * <p>JEI takes recipes when it loads its plugins, so what is registered is the set stored from
 * the server's last send ({@link RecipeCache}); {@link JeiRestart} reloads JEI when a different
 * set arrives.
 */
final class ExactRecipeDisplays {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Added to a recipe's path for the exact copy's id. */
    static final String EXACT_SUFFIX = "/craftbridge_exact";

    /**
     * What JEI was last given.
     *
     * @param loaded the stored set, as read
     * @param shown  the same recipes under their own ids, as JEI holds them
     */
    private record Registered(RecipeCache.Loaded loaded, ExactRecipes.Built shown) {
        static final Registered NONE = new Registered(RecipeCache.Loaded.NONE, ExactRecipes.Built.EMPTY);
    }

    private static volatile Registered registered = Registered.NONE;

    private ExactRecipeDisplays() {
    }

    /** The fingerprint of the set JEI last loaded, or 0 when it loaded none. */
    static int registeredFingerprint() {
        return registered.loaded().fingerprint();
    }

    /** The number for what the set JEI last loaded shows, or 0 when it loaded none. */
    static int registeredContent() {
        return registered.loaded().content();
    }

    /** The recipes JEI was last given, as JEI holds them. */
    static ExactRecipes.Built registeredRecipes() {
        return registered.shown();
    }

    /** The id an exact copy goes into JEI under: the server's, with a suffix. */
    static ResourceKey<Recipe<?>> exactId(ResourceKey<Recipe<?>> id) {
        Identifier name = id.identifier();
        return ResourceKey.create(Registries.RECIPE,
                Identifier.fromNamespaceAndPath(name.getNamespace(), name.getPath() + EXACT_SUFFIX));
    }

    /** The server's id of the recipe an exact copy stands for. */
    static ResourceKey<Recipe<?>> serverId(ResourceKey<Recipe<?>> exactId) {
        Identifier name = exactId.identifier();
        String path = name.getPath();
        if (!path.endsWith(EXACT_SUFFIX)) {
            return exactId;
        }
        return ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath(name.getNamespace(),
                path.substring(0, path.length() - EXACT_SUFFIX.length())));
    }

    private static <R extends Recipe<?>> List<RecipeHolder<R>> renamed(List<RecipeHolder<R>> recipes) {
        List<RecipeHolder<R>> out = new ArrayList<>(recipes.size());
        for (RecipeHolder<R> holder : recipes) {
            out.add(new RecipeHolder<>(exactId(holder.id()), holder.value()));
        }
        return List.copyOf(out);
    }

    /** Called while JEI loads its plugins: hand it the stored set. */
    static void register(IRecipeRegistration registration) {
        registered = Registered.NONE; // whatever happens below, nothing stale is hidden for
        RecipeCache.Loaded loaded = RecipeCache.load();
        ExactRecipes.Built read = loaded.recipes();
        ExactRecipes.Built recipes = new ExactRecipes.Built(renamed(read.crafting()), renamed(read.smelting()),
                renamed(read.smoking()), renamed(read.blasting()), renamed(read.campfire()), read.skipped());
        add(registration, RecipeTypes.CRAFTING, recipes.crafting());
        add(registration, RecipeTypes.SMELTING, recipes.smelting());
        add(registration, RecipeTypes.SMOKING, recipes.smoking());
        add(registration, RecipeTypes.BLASTING, recipes.blasting());
        add(registration, RecipeTypes.CAMPFIRE_COOKING, recipes.campfire());
        registered = new Registered(loaded, recipes);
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

    /**
     * Called once JEI is up: hide the plain-typed synced copy of every recipe registered above
     * that JEI really shows.
     */
    static void hideSyncedTwins(IRecipeManager manager) {
        ExactRecipes.Built recipes = registered.shown();
        if (recipes.size() == 0) {
            return;
        }
        int[] total = new int[3];
        try {
            hideTwins(manager, RecipeTypes.CRAFTING, recipes.crafting(), "crafting", total);
            hideTwins(manager, RecipeTypes.SMELTING, recipes.smelting(), "furnace", total);
            hideTwins(manager, RecipeTypes.SMOKING, recipes.smoking(), "smoker", total);
            hideTwins(manager, RecipeTypes.BLASTING, recipes.blasting(), "blast furnace", total);
            hideTwins(manager, RecipeTypes.CAMPFIRE_COOKING, recipes.campfire(), "campfire", total);
        } catch (RuntimeException e) {
            // Worst case a recipe shows twice, once with plain ingredients. Never JEI's problem.
            LOGGER.warn("CraftBridge: could not hide the synced copies of the server's recipes: {}", e.toString());
        }
        LOGGER.info("CraftBridge: JEI shows {} of the {} exact recipe(s) it was given; hid {} synced cop(ies) of"
                + " them{}", total[0], recipes.size(), total[1],
                total[2] == 0 ? "" : "; left " + total[2] + " synced cop(ies) showing because JEI does not show"
                        + " their exact recipe");
    }

    /** Adds to total: [exact copies JEI shows, synced copies hidden, synced copies left alone]. */
    private static <R extends Recipe<?>> void hideTwins(IRecipeManager manager, IRecipeType<RecipeHolder<R>> type,
                                                         List<RecipeHolder<R>> exact, String name, int[] total) {
        if (exact.isEmpty()) {
            return;
        }
        List<RecipeHolder<R>> before = manager.createRecipeLookup(type).get().toList();
        Set<RecipeHolder<R>> shownExact = presentOf(exact, before);
        // The server's ids of the exact copies JEI shows: only their synced copies may go.
        Set<ResourceKey<Recipe<?>>> replaced = new HashSet<>();
        for (RecipeHolder<R> holder : shownExact) {
            replaced.add(serverId(holder.id()));
        }
        Set<ResourceKey<Recipe<?>>> all = new HashSet<>();
        for (RecipeHolder<R> holder : exact) {
            all.add(serverId(holder.id()));
        }
        List<RecipeHolder<R>> twins = new ArrayList<>();
        int left = 0;
        for (RecipeHolder<R> holder : before) {
            if (shownExact.contains(holder)) {
                continue;
            }
            if (replaced.contains(holder.id())) {
                twins.add(holder);
            } else if (all.contains(holder.id())) {
                left++;
            }
        }
        if (!twins.isEmpty()) {
            manager.hideRecipes(type, twins);
            int still = presentOf(exact, manager.createRecipeLookup(type).get().toList()).size();
            if (still < shownExact.size()) {
                manager.unhideRecipes(type, twins);
                LOGGER.warn("CraftBridge: hiding the synced {} recipes took {} exact recipe(s) with them; showing"
                        + " the synced ones again", name, shownExact.size() - still);
                left += twins.size();
                twins = List.of();
            }
        }
        total[0] += shownExact.size();
        total[1] += twins.size();
        total[2] += left;
    }

    /** Which of these exact holders, by identity, are among what JEI returned. */
    private static <R extends Recipe<?>> Set<RecipeHolder<R>> presentOf(List<RecipeHolder<R>> exact,
                                                                         List<RecipeHolder<R>> found) {
        Set<RecipeHolder<R>> mine = Collections.newSetFromMap(new IdentityHashMap<>());
        mine.addAll(exact);
        Set<RecipeHolder<R>> present = Collections.newSetFromMap(new IdentityHashMap<>());
        for (RecipeHolder<R> holder : found) {
            if (mine.contains(holder)) {
                present.add(holder);
            }
        }
        return present;
    }
}
