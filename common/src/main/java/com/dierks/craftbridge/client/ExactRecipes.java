package com.dierks.craftbridge.client;

import com.dierks.craftbridge.link.LinkProtocol;
import com.mojang.logging.LogUtils;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.SmokingRecipe;
import net.minecraft.world.item.crafting.display.FurnaceRecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The server's recipes with their real ingredients, as vanilla recipe objects JEI's own
 * crafting and cooking categories can draw.
 *
 * <p><b>Why they are built here.</b> A recipe that reaches the client through
 * {@code fabric:recipe_sync} went through vanilla's serializers, whose ingredient is a set of
 * item <em>types</em>: a Brownie arrives as "bone meal + brick + brick", because the server's
 * Batter and Chocolate are dressed-up bone meal and brick. The CraftBridge link carries the
 * stacks whole ({@link LinkProtocol.Recipes}), and this class turns each into a recipe whose
 * {@code display()} lists those stacks. JEI's vanilla categories draw a recipe from its display
 * and index it by what the display holds, so the page shows Batter and Chocolate, and "uses"
 * on Chocolate finds the Brownie.
 *
 * <p><b>Why vanilla's own classes.</b> Each is a subclass of the vanilla recipe class it stands
 * in for, with only {@code display()} replaced. JEI therefore treats it as the ordinary
 * recipe it is (same category, same [+] handling, same id as the server's recipe), and anything
 * that serializes it writes a well-formed vanilla recipe. The matching half (the
 * {@link Ingredient}) keeps item types, which is all a client-side recipe is ever asked: the
 * server decides what crafts.
 *
 * <p>No JEI classes here, so this is unit tested against the game alone.
 */
public final class ExactRecipes {

    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Every recipe built from one set, by JEI category.
     *
     * @param skipped entries left out: a kind this version does not know, a stack it cannot
     *                read, an entry that does not add up
     */
    public record Built(List<RecipeHolder<CraftingRecipe>> crafting, List<RecipeHolder<SmeltingRecipe>> smelting,
                        List<RecipeHolder<SmokingRecipe>> smoking, List<RecipeHolder<BlastingRecipe>> blasting,
                        List<RecipeHolder<CampfireCookingRecipe>> campfire, int skipped) {

        public static final Built EMPTY = new Built(List.of(), List.of(), List.of(), List.of(), List.of(), 0);

        public int size() {
            return crafting.size() + smelting.size() + smoking.size() + blasting.size() + campfire.size();
        }
    }

    private ExactRecipes() {
    }

    /**
     * Build every usable recipe of a complete set. One bad entry costs that entry: it is named
     * in the log and left out, and the synced copy of that recipe (if any) stays visible.
     */
    public static Built build(List<LinkProtocol.Recipes> parts, RegistryAccess registries) {
        // By id: a recipe that somehow appears twice is shown once, the last one winning.
        Map<ResourceKey<Recipe<?>>, RecipeHolder<CraftingRecipe>> crafting = new LinkedHashMap<>();
        Map<ResourceKey<Recipe<?>>, RecipeHolder<SmeltingRecipe>> smelting = new LinkedHashMap<>();
        Map<ResourceKey<Recipe<?>>, RecipeHolder<SmokingRecipe>> smoking = new LinkedHashMap<>();
        Map<ResourceKey<Recipe<?>>, RecipeHolder<BlastingRecipe>> blasting = new LinkedHashMap<>();
        Map<ResourceKey<Recipe<?>>, RecipeHolder<CampfireCookingRecipe>> campfire = new LinkedHashMap<>();
        int skipped = 0;
        for (LinkProtocol.Recipes part : parts) {
            ItemStack[] table = new ItemStack[part.stacks().size()];
            for (LinkProtocol.RecipeDisplay entry : part.recipes()) {
                try {
                    String problem = entry.problem(table.length);
                    if (problem != null) {
                        throw new IllegalArgumentException(problem);
                    }
                    ResourceKey<Recipe<?>> id = ResourceKey.create(Registries.RECIPE, Identifier.parse(entry.id()));
                    ItemStack result = stack(part, table, entry.result(), registries);
                    List<List<ItemStack>> slots = new ArrayList<>(entry.slots().size());
                    for (List<Integer> slot : entry.slots()) {
                        List<ItemStack> stacks = new ArrayList<>(slot.size());
                        for (int index : slot) {
                            stacks.add(stack(part, table, index, registries));
                        }
                        slots.add(stacks);
                    }
                    switch (entry.kind()) {
                        case LinkProtocol.KIND_SHAPED -> crafting.put(id, new RecipeHolder<>(id,
                                shaped(entry.width(), entry.height(), slots, result)));
                        case LinkProtocol.KIND_SHAPELESS -> crafting.put(id, new RecipeHolder<>(id,
                                shapeless(slots, result)));
                        case LinkProtocol.KIND_SMELTING -> smelting.put(id, new RecipeHolder<>(id, new Smelting(
                                ingredient(slots.get(0)), template(result), experience(entry), entry.cookTime(),
                                display(slots.get(0)))));
                        case LinkProtocol.KIND_SMOKING -> smoking.put(id, new RecipeHolder<>(id, new Smoking(
                                ingredient(slots.get(0)), template(result), experience(entry), entry.cookTime(),
                                display(slots.get(0)))));
                        case LinkProtocol.KIND_BLASTING -> blasting.put(id, new RecipeHolder<>(id, new Blasting(
                                ingredient(slots.get(0)), template(result), experience(entry), entry.cookTime(),
                                display(slots.get(0)))));
                        case LinkProtocol.KIND_CAMPFIRE -> campfire.put(id, new RecipeHolder<>(id, new Campfire(
                                ingredient(slots.get(0)), template(result), experience(entry), entry.cookTime(),
                                display(slots.get(0)))));
                        default -> throw new IllegalArgumentException("unknown kind " + entry.kind());
                    }
                } catch (RuntimeException e) {
                    skipped++;
                    LOGGER.warn("CraftBridge: leaving out the server's recipe {} ({}); JEI keeps its plain copy, if it has one",
                            entry.id(), e.toString());
                }
            }
        }
        return new Built(List.copyOf(crafting.values()), List.copyOf(smelting.values()),
                List.copyOf(smoking.values()), List.copyOf(blasting.values()), List.copyOf(campfire.values()), skipped);
    }

    /** A stack of the part's table, decoded the first time a recipe asks for it. */
    private static ItemStack stack(LinkProtocol.Recipes part, ItemStack[] table, int index, RegistryAccess registries) {
        ItemStack stack = table[index];
        if (stack == null) {
            stack = ItemBlobs.decode(part.stacks().get(index), registries);
            if (stack.isEmpty()) {
                throw new IllegalArgumentException("an empty stack");
            }
            table[index] = stack;
        }
        return stack;
    }

    private static ItemStackTemplate template(ItemStack stack) {
        return ItemStackTemplate.fromNonEmptyStack(stack);
    }

    private static float experience(LinkProtocol.RecipeDisplay entry) {
        return entry.experienceMillis() / 1000f;
    }

    /** What a slot is drawn as: its stacks, components and all. */
    static SlotDisplay display(List<ItemStack> stacks) {
        if (stacks.isEmpty()) {
            return SlotDisplay.Empty.INSTANCE;
        }
        if (stacks.size() == 1) {
            return new SlotDisplay.ItemStackSlotDisplay(template(stacks.get(0)));
        }
        List<SlotDisplay> each = new ArrayList<>(stacks.size());
        for (ItemStack stack : stacks) {
            each.add(new SlotDisplay.ItemStackSlotDisplay(template(stack)));
        }
        return new SlotDisplay.Composite(List.copyOf(each));
    }

    /** What a slot matches: the item types of its stacks, which is all a vanilla ingredient can say. */
    private static Ingredient ingredient(List<ItemStack> stacks) {
        Set<Item> items = new LinkedHashSet<>();
        for (ItemStack stack : stacks) {
            items.add(stack.getItem());
        }
        return Ingredient.of(items.stream());
    }

    private static CraftingRecipe shaped(int width, int height, List<List<ItemStack>> slots, ItemStack result) {
        List<Optional<Ingredient>> ingredients = new ArrayList<>(slots.size());
        List<SlotDisplay> displays = new ArrayList<>(slots.size());
        for (List<ItemStack> slot : slots) {
            ingredients.add(slot.isEmpty() ? Optional.empty() : Optional.of(ingredient(slot)));
            displays.add(display(slot));
        }
        ShapedRecipePattern pattern = new ShapedRecipePattern(width, height, ingredients, Optional.empty());
        List<RecipeDisplay> display = List.of(new ShapedCraftingRecipeDisplay(width, height, List.copyOf(displays),
                new SlotDisplay.ItemStackSlotDisplay(template(result)), craftingTable()));
        return new Shaped(pattern, template(result), display);
    }

    private static CraftingRecipe shapeless(List<List<ItemStack>> slots, ItemStack result) {
        List<Ingredient> ingredients = new ArrayList<>(slots.size());
        List<SlotDisplay> displays = new ArrayList<>(slots.size());
        for (List<ItemStack> slot : slots) {
            if (!slot.isEmpty()) {
                ingredients.add(ingredient(slot));
                displays.add(display(slot));
            }
        }
        List<RecipeDisplay> display = List.of(new ShapelessCraftingRecipeDisplay(List.copyOf(displays),
                new SlotDisplay.ItemStackSlotDisplay(template(result)), craftingTable()));
        return new Shapeless(template(result), List.copyOf(ingredients), display);
    }

    private static SlotDisplay craftingTable() {
        return new SlotDisplay.ItemSlotDisplay(Items.CRAFTING_TABLE);
    }

    private static Recipe.CommonInfo common() {
        return new Recipe.CommonInfo(false); // no "new recipe" toast: nothing was unlocked
    }

    private static CraftingRecipe.CraftingBookInfo craftingBook() {
        return new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC, "");
    }

    private static AbstractCookingRecipe.CookingBookInfo cookingBook() {
        return new AbstractCookingRecipe.CookingBookInfo(CookingBookCategory.MISC, "");
    }

    /** The display a cooking recipe draws from: the exact input, any fuel, the result, its station. */
    private static List<RecipeDisplay> cooking(SlotDisplay input, ItemStackTemplate result, Item station,
                                               int cookTime, float experience) {
        return List.of(new FurnaceRecipeDisplay(input, SlotDisplay.AnyFuel.INSTANCE,
                new SlotDisplay.ItemStackSlotDisplay(result), new SlotDisplay.ItemSlotDisplay(station),
                cookTime, experience));
    }

    // ---- vanilla's recipe classes, drawn from the server's exact stacks ----------------

    /** A shaped recipe whose display lists the server's exact stacks. */
    static final class Shaped extends ShapedRecipe {
        private final List<RecipeDisplay> display;

        Shaped(ShapedRecipePattern pattern, ItemStackTemplate result, List<RecipeDisplay> display) {
            super(common(), craftingBook(), pattern, result);
            this.display = display;
        }

        @Override
        public List<RecipeDisplay> display() {
            return display;
        }
    }

    /** A shapeless recipe whose display lists the server's exact stacks. */
    static final class Shapeless extends ShapelessRecipe {
        private final List<RecipeDisplay> display;

        Shapeless(ItemStackTemplate result, List<Ingredient> ingredients, List<RecipeDisplay> display) {
            super(common(), craftingBook(), result, ingredients);
            this.display = display;
        }

        @Override
        public List<RecipeDisplay> display() {
            return display;
        }
    }

    static final class Smelting extends SmeltingRecipe {
        private final List<RecipeDisplay> display;

        Smelting(Ingredient input, ItemStackTemplate result, float experience, int cookTime, SlotDisplay shown) {
            super(common(), cookingBook(), input, result, experience, cookTime);
            this.display = cooking(shown, result, Items.FURNACE, cookTime, experience);
        }

        @Override
        public List<RecipeDisplay> display() {
            return display;
        }
    }

    static final class Smoking extends SmokingRecipe {
        private final List<RecipeDisplay> display;

        Smoking(Ingredient input, ItemStackTemplate result, float experience, int cookTime, SlotDisplay shown) {
            super(common(), cookingBook(), input, result, experience, cookTime);
            this.display = cooking(shown, result, Items.SMOKER, cookTime, experience);
        }

        @Override
        public List<RecipeDisplay> display() {
            return display;
        }
    }

    static final class Blasting extends BlastingRecipe {
        private final List<RecipeDisplay> display;

        Blasting(Ingredient input, ItemStackTemplate result, float experience, int cookTime, SlotDisplay shown) {
            super(common(), cookingBook(), input, result, experience, cookTime);
            this.display = cooking(shown, result, Items.BLAST_FURNACE, cookTime, experience);
        }

        @Override
        public List<RecipeDisplay> display() {
            return display;
        }
    }

    static final class Campfire extends CampfireCookingRecipe {
        private final List<RecipeDisplay> display;

        Campfire(Ingredient input, ItemStackTemplate result, float experience, int cookTime, SlotDisplay shown) {
            super(common(), cookingBook(), input, result, experience, cookTime);
            this.display = cooking(shown, result, Items.CAMPFIRE, cookTime, experience);
        }

        @Override
        public List<RecipeDisplay> display() {
            return display;
        }
    }
}
