package com.dierks.craftbridge.client;

import com.dierks.craftbridge.link.ItemIdentity;
import com.dierks.craftbridge.link.LinkProtocol;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.display.FurnaceRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The server's recipes become vanilla recipe objects whose display, which is all JEI's own
 * categories draw from, lists the exact stacks: Batter and Chocolate, not bone meal and bricks.
 */
class ExactRecipesTest {

    private final RegistryAccess registries = GameStacks.registries();
    private final ItemStack batter = GameStacks.withModel(GameStacks.food(Items.BONE_MEAL, "batter", "Batter"), "hcm:batter");
    private final ItemStack chocolate = GameStacks.withModel(GameStacks.food(Items.BRICK, "chocolate", "Chocolate"), "hcm:chocolate");
    private final ItemStack brownies = GameStacks.withModel(GameStacks.food(Items.COOKIE, "brownie", "Brownie"), "hcm:brownie").copyWithCount(2);
    private final ItemStack breaded = GameStacks.food(Items.RABBIT_HIDE, "breaded_chicken", "Breaded Chicken");
    private final ItemStack fried = GameStacks.food(Items.COOKED_CHICKEN, "fried_chicken", "Fried Chicken");

    private byte[] blob(ItemStack stack) {
        return ItemBlobs.encode(stack, registries);
    }

    /** The stacks a slot display lists, read straight off the display records. */
    private static List<ItemStack> stacksOf(SlotDisplay display) {
        List<ItemStack> out = new ArrayList<>();
        if (display instanceof SlotDisplay.ItemStackSlotDisplay one) {
            out.add(one.stack().create());
        } else if (display instanceof SlotDisplay.Composite many) {
            many.contents().forEach(inner -> out.addAll(stacksOf(inner)));
        }
        return out;
    }

    private static void assertSameStack(ItemStack expected, ItemStack actual) {
        assertTrue(ItemStack.isSameItemSameComponents(expected, actual) && expected.getCount() == actual.getCount(),
                "expected " + expected + " " + expected.getComponentsPatch() + " but got " + actual + " "
                        + actual.getComponentsPatch());
    }

    private LinkProtocol.Recipes kitchen() {
        return new LinkProtocol.Recipes(7, 0, 1,
                List.of(blob(batter), blob(chocolate), blob(brownies), blob(breaded), blob(fried),
                        blob(new ItemStack(Items.APPLE)), blob(new ItemStack(Items.GLASS_BOTTLE)), new byte[]{9, 9, 9, 9}),
                List.of(
                        new LinkProtocol.RecipeDisplay("homecraftmanagement:food_brownie", LinkProtocol.KIND_SHAPELESS, 0, 0,
                                List.of(List.of(0), List.of(1), List.of(1)), 2, 0, 0),
                        new LinkProtocol.RecipeDisplay("homecraftmanagement:food_fried_chicken_furnace",
                                LinkProtocol.KIND_SMELTING, 0, 0, List.of(List.of(3)), 4, 200, 350),
                        new LinkProtocol.RecipeDisplay("homecraftmanagement:food_fried_chicken_smoker",
                                LinkProtocol.KIND_SMOKING, 0, 0, List.of(List.of(3)), 4, 100, 350),
                        new LinkProtocol.RecipeDisplay("homecraftmanagement:food_toast_campfire",
                                LinkProtocol.KIND_CAMPFIRE, 0, 0, List.of(List.of(5)), 4, 600, 0),
                        new LinkProtocol.RecipeDisplay("plugin:blast", LinkProtocol.KIND_BLASTING, 0, 0,
                                List.of(List.of(5, 6)), 4, 100, 100),
                        new LinkProtocol.RecipeDisplay("plugin:shaped", LinkProtocol.KIND_SHAPED, 2, 2,
                                List.of(List.of(0), List.of(), List.of(5, 6), List.of(1)), 2, 0, 0),
                        // Each of these is wrong in its own way and must cost only itself.
                        new LinkProtocol.RecipeDisplay("plugin:unreadable_stack", LinkProtocol.KIND_SHAPELESS, 0, 0,
                                List.of(List.of(7)), 2, 0, 0),
                        new LinkProtocol.RecipeDisplay("plugin:newer_kind", "stonecutting", 0, 0, List.of(List.of(0)), 2, 0, 0),
                        new LinkProtocol.RecipeDisplay("plugin:bad_index", LinkProtocol.KIND_SHAPELESS, 0, 0,
                                List.of(List.of(99)), 2, 0, 0),
                        new LinkProtocol.RecipeDisplay("Not A Key", LinkProtocol.KIND_SHAPELESS, 0, 0,
                                List.of(List.of(0)), 2, 0, 0)));
    }

    @Test
    void aBrownieIsMadeOfBatterAndChocolate() {
        ExactRecipes.Built built = ExactRecipes.build(List.of(kitchen()), registries);
        RecipeHolder<CraftingRecipe> brownie = built.crafting().get(0);
        assertEquals("homecraftmanagement:food_brownie", brownie.id().identifier().toString());
        ShapelessCraftingRecipeDisplay display =
                assertInstanceOf(ShapelessCraftingRecipeDisplay.class, brownie.value().display().getFirst());
        assertEquals(3, display.ingredients().size());
        assertSameStack(batter, stacksOf(display.ingredients().get(0)).get(0));
        assertSameStack(chocolate, stacksOf(display.ingredients().get(1)).get(0));
        assertSameStack(chocolate, stacksOf(display.ingredients().get(2)).get(0));
        assertSameStack(brownies, stacksOf(display.result()).get(0));
        // The ingredient in the slot is the item the tile shows, by the rules JEI is given.
        ItemIdentity.Rules rules = new ItemIdentity.Rules(List.of(), Set.of("minecraft:bone_meal", "minecraft:brick"));
        assertEquals(ItemIdentity.subtype(new StackFacts(GameStacks.food(Items.BONE_MEAL, "batter", "Batter")), rules),
                ItemIdentity.subtype(new StackFacts(stacksOf(display.ingredients().get(0)).get(0)), rules));
    }

    @Test
    void itIsStillAnOrdinaryVanillaRecipeToEverythingElse() {
        ExactRecipes.Built built = ExactRecipes.build(List.of(kitchen()), registries);
        CraftingRecipe brownie = built.crafting().get(0).value();
        assertInstanceOf(ShapelessRecipe.class, brownie);
        assertSame(ShapelessRecipe.SERIALIZER, brownie.getSerializer());
        assertTrue(!brownie.isSpecial(), "JEI's crafting category does not draw special recipes");
        assertNotNull(brownie.placementInfo());
        CraftingRecipe shaped = built.crafting().get(1).value();
        assertInstanceOf(ShapedRecipe.class, shaped);
        RecipeSerializer<?> serializer = shaped.getSerializer();
        assertSame(ShapedRecipe.SERIALIZER, serializer);
    }

    @Test
    void aShapedRecipeKeepsItsLayoutAndItsEmptyCells() {
        ExactRecipes.Built built = ExactRecipes.build(List.of(kitchen()), registries);
        ShapedCraftingRecipeDisplay display = assertInstanceOf(ShapedCraftingRecipeDisplay.class,
                built.crafting().get(1).value().display().getFirst());
        assertEquals(2, display.width());
        assertEquals(2, display.height());
        assertSameStack(batter, stacksOf(display.ingredients().get(0)).get(0));
        assertSame(SlotDisplay.Empty.INSTANCE, display.ingredients().get(1));
        assertEquals(2, stacksOf(display.ingredients().get(2)).size(), "a slot that takes either of two items lists both");
        assertSameStack(chocolate, stacksOf(display.ingredients().get(3)).get(0));
    }

    @Test
    void friedChickenIsCookedFromBreadedChickenInEveryStation() {
        ExactRecipes.Built built = ExactRecipes.build(List.of(kitchen()), registries);
        assertEquals(1, built.smelting().size());
        assertEquals(1, built.smoking().size());
        assertEquals(1, built.campfire().size());
        assertEquals(1, built.blasting().size());
        RecipeHolder<SmeltingRecipe> furnace = built.smelting().get(0);
        assertEquals("homecraftmanagement:food_fried_chicken_furnace", furnace.id().identifier().toString());
        FurnaceRecipeDisplay display = assertInstanceOf(FurnaceRecipeDisplay.class, furnace.value().display().getFirst());
        ItemStack input = stacksOf(display.ingredient()).get(0);
        assertSameStack(breaded, input);
        assertTrue(input.has(DataComponents.CUSTOM_DATA), "not a bare rabbit hide");
        assertSameStack(fried, stacksOf(display.result()).get(0));
        assertEquals(200, display.duration());
        assertEquals(0.35f, display.experience(), 0.0001f);
        assertSame(SlotDisplay.AnyFuel.INSTANCE, display.fuel());
        assertSame(SmeltingRecipe.SERIALIZER, furnace.value().getSerializer());
        FurnaceRecipeDisplay smoker = assertInstanceOf(FurnaceRecipeDisplay.class,
                built.smoking().get(0).value().display().getFirst());
        assertEquals(100, smoker.duration());
        assertSameStack(breaded, stacksOf(smoker.ingredient()).get(0));
        assertEquals(2, stacksOf(assertInstanceOf(FurnaceRecipeDisplay.class,
                built.blasting().get(0).value().display().getFirst()).ingredient()).size());
    }

    @Test
    void aBadEntryCostsOnlyItself() {
        ExactRecipes.Built built = ExactRecipes.build(List.of(kitchen()), registries);
        assertEquals(6, built.size(), "the six good recipes");
        assertEquals(4, built.skipped(), "an unreadable stack, a newer kind, a bad index, a bad key");
        assertEquals(2, built.crafting().size());
    }

    @Test
    void severalPartsAreOneSetAndARecipeSentTwiceShowsOnce() {
        LinkProtocol.Recipes second = new LinkProtocol.Recipes(7, 1, 2, List.of(blob(fried), blob(breaded)), List.of(
                new LinkProtocol.RecipeDisplay("homecraftmanagement:food_fried_chicken_furnace",
                        LinkProtocol.KIND_SMELTING, 0, 0, List.of(List.of(1)), 0, 200, 350),
                new LinkProtocol.RecipeDisplay("plugin:second_part", LinkProtocol.KIND_SMELTING, 0, 0,
                        List.of(List.of(1)), 0, 200, 0)));
        ExactRecipes.Built built = ExactRecipes.build(List.of(kitchen(), second), registries);
        assertEquals(2, built.smelting().size());
        assertEquals(7, built.size());
    }

    @Test
    void noRecipesIsAnEmptySet() {
        assertEquals(0, ExactRecipes.build(List.of(), registries).size());
        assertEquals(0, ExactRecipes.build(List.of(new LinkProtocol.Recipes(1, 0, 1, List.of(), List.of())), registries).size());
        assertEquals(0, ExactRecipes.Built.EMPTY.size());
    }
}
