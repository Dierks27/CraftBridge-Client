package com.dierks.craftbridge.client.jei;

import com.dierks.craftbridge.client.ExactRecipes;
import com.mojang.logging.LogUtils;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Asks the running JEI what it actually shows of the server's custom items and recipes, and says
 * so in the log. Nothing here changes JEI: it only reads.
 *
 * <p>Create an empty file {@code config/craftbridge-client/selfcheck-detail} to also log, for every
 * custom item, the recipes R finds and the stacks each one lists.
 *
 * <p>0.5.0 was written without a game to run it in, and what it logged was what it had
 * <em>asked</em> JEI to do. This logs what JEI <em>did</em>: how many of the custom items have a
 * tile, how many of the exact recipes a lookup returns, and which items a player pressing R
 * would find nothing for.
 */
final class JeiSelfCheck {

    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * How long JEI must have been up before it is asked. The report costs ten lookups for every
     * custom item; JEI can start several times in a row (twice on every join, and once for each
     * recipe update a server sends where nothing holds them back), and one report about where it
     * ended up says more than one for every start along the way.
     */
    static final int SETTLE_TICKS = 40;

    /** The report still owed: the running JEI, what it was given, and how long until it is asked. */
    private static IJeiRuntime owedRuntime;
    private static ExactRecipes.Built owedExact;
    private static int owedIn;

    private JeiSelfCheck() {
    }

    /** JEI came up: report on it once it has stayed up for a moment. */
    static void owe(IJeiRuntime runtime, ExactRecipes.Built exact) {
        owedRuntime = runtime;
        owedExact = exact;
        owedIn = SETTLE_TICKS;
    }

    /** JEI went down: there is nothing left to ask the runtime that was owed a report. */
    static void cancel() {
        owedRuntime = null;
        owedExact = null;
    }

    /** Called every client tick. */
    static void tick() {
        if (owedRuntime == null || --owedIn > 0) {
            return;
        }
        IJeiRuntime runtime = owedRuntime;
        ExactRecipes.Built exact = owedExact;
        cancel();
        report(runtime, exact, "JEI is up");
    }

    /** Log one report. Never throws. */
    static void report(IJeiRuntime runtime, ExactRecipes.Built exact, String when) {
        try {
            tiles(runtime, when);
            IRecipeManager manager = runtime.getRecipeManager();
            recipes(manager, RecipeTypes.CRAFTING, exact.crafting(), "crafting", when);
            recipes(manager, RecipeTypes.SMELTING, exact.smelting(), "furnace", when);
            recipes(manager, RecipeTypes.SMOKING, exact.smoking(), "smoker", when);
            recipes(manager, RecipeTypes.BLASTING, exact.blasting(), "blast furnace", when);
            recipes(manager, RecipeTypes.CAMPFIRE_COOKING, exact.campfire(), "campfire", when);
            lookups(runtime, when);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("CraftBridge self-check ({}): could not ask JEI: {}", when, e.toString());
        }
    }

    private static void tiles(IJeiRuntime runtime, String when) {
        List<ItemStack> custom = CustomItems.stacks();
        Set<CustomItems.Key> inManager = CustomItems.keysOf(runtime.getIngredientManager().getAllItemStacks(),
                CustomItems.rules());
        String filterText = runtime.getIngredientFilter().getFilterText();
        Set<CustomItems.Key> inList = CustomItems.keysOf(runtime.getIngredientFilter().getFilteredItemStacks(),
                CustomItems.rules());
        int registered = 0;
        int listed = 0;
        int visible = 0;
        StringJoiner missing = new StringJoiner(", ");
        for (ItemStack stack : custom) {
            CustomItems.Key key = CustomItems.keyOf(stack);
            boolean has = inManager.contains(key);
            registered += has ? 1 : 0;
            listed += inList.contains(key) ? 1 : 0;
            visible += runtime.getJeiHelpers().getIngredientVisibility()
                    .isIngredientVisible(VanillaTypes.ITEM_STACK, stack) ? 1 : 0;
            if (!has) {
                missing.add(stack.getHoverName().getString());
            }
        }
        LOGGER.info("CraftBridge self-check ({}): tiles: {} custom item(s) given; JEI has {} as ingredients, {} not"
                        + " hidden, {} in the item list (search box: \"{}\"){}", when, custom.size(), registered,
                visible, listed, filterText,
                missing.length() == 0 ? "" : "; no tile for [" + missing + "]");
    }

    private static <R extends Recipe<?>> void recipes(IRecipeManager manager, IRecipeType<RecipeHolder<R>> type,
                                                       List<RecipeHolder<R>> exact, String name, String when) {
        if (exact.isEmpty()) {
            return;
        }
        Set<Object> ids = new HashSet<>();
        Set<RecipeHolder<R>> mine = Collections.newSetFromMap(new IdentityHashMap<>());
        for (RecipeHolder<R> holder : exact) {
            ids.add(ExactRecipeDisplays.serverId(holder.id()));
            mine.add(holder);
        }
        int[] shown = count(manager.createRecipeLookup(type).get().toList(), mine, ids);
        int[] all = count(manager.createRecipeLookup(type).includeHidden().get().toList(), mine, ids);
        LOGGER.info("CraftBridge self-check ({}): {}: {} exact recipe(s) given; JEI shows {} of them and {} plain"
                        + " cop(ies) with the same id; counting hidden ones it holds {} and {}", when, name,
                exact.size(), shown[0], shown[1], all[0], all[1]);
    }

    /** [how many are ours, how many are someone else's holder with one of our ids]. */
    private static <R extends Recipe<?>> int[] count(List<RecipeHolder<R>> found, Set<RecipeHolder<R>> mine,
                                                     Set<Object> ids) {
        int ours = 0;
        int twins = 0;
        for (RecipeHolder<R> holder : found) {
            if (mine.contains(holder)) {
                ours++;
            } else if (ids.contains(holder.id())) {
                twins++;
            }
        }
        return new int[]{ours, twins};
    }

    /** What pressing R and U on each custom item would find. */
    private static void lookups(IJeiRuntime runtime, String when) {
        List<IRecipeType<?>> types = List.of(RecipeTypes.CRAFTING, RecipeTypes.SMELTING, RecipeTypes.SMOKING,
                RecipeTypes.BLASTING, RecipeTypes.CAMPFIRE_COOKING);
        IRecipeManager manager = runtime.getRecipeManager();
        int withRecipe = 0;
        int withUse = 0;
        StringJoiner neither = new StringJoiner(", ");
        List<String> detail = new ArrayList<>();
        for (ItemStack stack : CustomItems.stacks()) {
            IFocus<ItemStack> made = runtime.getJeiHelpers().getFocusFactory()
                    .createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stack);
            IFocus<ItemStack> used = runtime.getJeiHelpers().getFocusFactory()
                    .createFocus(RecipeIngredientRole.INPUT, VanillaTypes.ITEM_STACK, stack);
            List<Object> recipes = new ArrayList<>();
            int uses = 0;
            StringJoiner usedIn = new StringJoiner(", ");
            for (IRecipeType<?> type : types) {
                recipes.addAll(manager.createRecipeLookup(type).limitFocus(List.of(made)).get().toList());
                for (Object use : manager.createRecipeLookup(type).limitFocus(List.of(used)).get().toList()) {
                    uses++;
                    if (use instanceof RecipeHolder<?> holder) {
                        usedIn.add(holder.id().identifier().toString());
                    }
                }
            }
            withRecipe += recipes.isEmpty() ? 0 : 1;
            withUse += uses == 0 ? 0 : 1;
            String name = stack.getHoverName().getString();
            if (recipes.isEmpty() && uses == 0) {
                neither.add(name);
            }
            if (!recipes.isEmpty() || uses > 0) {
                detail.add(name + " <- " + (recipes.isEmpty() ? "no recipe" : describe(recipes)) + "; used in ["
                        + usedIn + "]");
            }
        }
        LOGGER.info("CraftBridge self-check ({}): lookups: of {} custom item(s), R finds a recipe for {} and U finds"
                        + " a use for {}{}", when, CustomItems.stacks().size(), withRecipe, withUse,
                neither.length() == 0 ? "" : "; neither for [" + neither + "]");
        if (!detailWanted()) {
            return;
        }
        for (String line : detail) {
            LOGGER.info("CraftBridge self-check ({}):   {}", when, line);
        }
    }

    /** Whether {@code config/craftbridge-client/selfcheck-detail} exists. */
    private static boolean detailWanted() {
        try {
            return Files.exists(Minecraft.getInstance().gameDirectory.toPath()
                    .resolve("config").resolve("craftbridge-client").resolve("selfcheck-detail"));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static String describe(List<Object> recipes) {
        StringJoiner all = new StringJoiner(" | ");
        for (Object recipe : recipes) {
            if (recipe instanceof RecipeHolder<?> holder) {
                List<RecipeDisplay> display = holder.value().display();
                all.add(holder.id().identifier() + " " + holder.value().getClass().getSimpleName() + " "
                        + (display.isEmpty() ? "no display" : names(display.getFirst().toString())));
            } else {
                all.add(String.valueOf(recipe));
            }
        }
        return all.toString();
    }

    private static final Pattern ITEM = Pattern.compile("minecraft:item / ([a-z0-9_:./-]+)\\]");
    private static final Pattern NAME = Pattern.compile("minecraft:item_name=>literal\\{([^}]*)\\}");

    /**
     * The stacks of a display in the order it lists them (ingredients, then result, then
     * station), each by its custom name when it has one and its item id otherwise. Read from the
     * display's text: this is a log line, and that text is the one thing every display has.
     */
    private static String names(String display) {
        List<String> names = new ArrayList<>();
        Matcher item = ITEM.matcher(display);
        int from = -1;
        String id = null;
        while (true) {
            boolean more = item.find();
            if (id != null) {
                Matcher name = NAME.matcher(display.substring(from, more ? item.start() : display.length()));
                names.add(name.find() ? "\"" + name.group(1) + "\"" : id);
            }
            if (!more) {
                break;
            }
            id = item.group(1);
            from = item.end();
        }
        return names.toString();
    }
}
