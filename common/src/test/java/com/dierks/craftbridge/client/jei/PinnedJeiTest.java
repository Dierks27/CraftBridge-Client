package com.dierks.craftbridge.client.jei;

import com.dierks.craftbridge.client.ExactRecipes;
import com.dierks.craftbridge.client.ItemBlobs;
import com.dierks.craftbridge.client.TestGame;
import com.dierks.craftbridge.link.ItemIdentity;
import com.dierks.craftbridge.link.LinkProtocol;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.library.ingredients.subtypes.SubtypeInterpreters;
import mezz.jei.library.load.registration.SubtypeRegistration;
import mezz.jei.library.plugins.vanilla.crafting.CraftingCategoryExtension;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The places where the mod leans on the JEI build it is pinned to, run against that build's own
 * classes: JEI's subtype registration (which the mod reaches into) and JEI's crafting category
 * (which has to accept the mod's recipes and read the exact stacks out of them). Nobody can
 * start a client in CI, so this is where a JEI update that moves either would show.
 */
class PinnedJeiTest {

    private static RegistryAccess registries;

    @BeforeAll
    static void startTheGame() {
        registries = TestGame.registries();
    }

    private static ItemStack drink(String id, String name) {
        ItemStack stack = new ItemStack(Items.POTION);
        stack.set(DataComponents.ITEM_NAME, Component.literal(name));
        CompoundTag values = new CompoundTag();
        values.putString("homecraftmanagement:food", id);
        CompoundTag data = new CompoundTag();
        data.put("PublicBukkitValues", values);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return stack;
    }

    private static ISubtypeInterpreter<ItemStack> interpreterFor(SubtypeRegistration registration, Item item) {
        SubtypeInterpreters interpreters = registration.getInterpreters();
        return interpreters.getFromBase(VanillaTypes.ITEM_STACK, item);
    }

    @Test
    void customDrinksOnAPotionGetTheirOwnSubtypesAndVanillaPotionsKeepJeisRule() {
        ItemStack appleJuice = drink("apple_juice", "Apple Juice");
        ItemStack milkshake = drink("milkshake", "Milkshake");
        ItemIdentity.Rules rules = new ItemIdentity.Rules(List.of(), Set.of("minecraft:potion"));
        CustomItems.registered(List.of(appleJuice, milkshake), List.of(), rules);

        SubtypeRegistration registration = new SubtypeRegistration();
        // JEI's own plugin loads first and claims the potion; this stands in for its potion rule,
        // which answers null for a potion with no potion type: every custom drink.
        ISubtypeInterpreter<ItemStack> jeisOwn = (stack, context) ->
                stack.has(DataComponents.CUSTOM_DATA) ? null : "a vanilla potion";
        registration.registerSubtypeInterpreter(Items.POTION, jeisOwn);

        assertEquals(SubtypeLayers.Claim.LAYERED, SubtypeLayers.claim((ISubtypeRegistration) registration, Items.POTION));
        assertEquals(SubtypeLayers.Claim.LAYERED, SubtypeLayers.claim(registration, Items.POTION), "and once is enough");
        ISubtypeInterpreter<ItemStack> now = interpreterFor(registration, Items.POTION);
        assertInstanceOf(SubtypeLayers.Layered.class, now);

        Object juice = now.getSubtypeData(appleJuice, UidContext.Ingredient);
        Object shake = now.getSubtypeData(milkshake, UidContext.Ingredient);
        assertNotNull(juice);
        assertNotNull(shake);
        assertNotEquals(juice, shake, "two drinks are two ingredients, not one");
        ItemStack held = appleJuice.copy();
        held.set(DataComponents.ITEM_MODEL, Identifier.parse("hcm:apple_juice"));
        assertEquals(juice, now.getSubtypeData(held, UidContext.Recipe), "with the pack's model on, still apple juice");
        assertEquals("a vanilla potion", now.getSubtypeData(new ItemStack(Items.POTION), UidContext.Ingredient));
        // A drink the catalog does not list is not ours to key: JEI's rule answers.
        assertNull(now.getSubtypeData(drink("mystery", "Mystery"), UidContext.Ingredient));
    }

    @Test
    void anItemNobodyClaimedIsFreeAndRegisteredTheOrdinaryWay() {
        SubtypeRegistration registration = new SubtypeRegistration();
        assertEquals(SubtypeLayers.Claim.FREE, SubtypeLayers.claim(registration, Items.BONE_MEAL));
        assertNull(interpreterFor(registration, Items.BONE_MEAL));
        registration.registerSubtypeInterpreter(Items.BONE_MEAL, CatalogSubtypes.INSTANCE);
        assertSame(CatalogSubtypes.INSTANCE, interpreterFor(registration, Items.BONE_MEAL));
        assertEquals(SubtypeLayers.Claim.LAYERED, SubtypeLayers.claim(registration, Items.BONE_MEAL),
                "already ours: never registered twice, so JEI never logs its duplicate error");
        assertSame(CatalogSubtypes.INSTANCE, interpreterFor(registration, Items.BONE_MEAL));
    }

    @Test
    void jeisCraftingCategoryTakesAnExactRecipeAndReadsItsExactStacks() {
        ItemStack batter = drink("batter", "Batter"); // any dressed-up stack will do
        ItemStack apple = new ItemStack(Items.APPLE);
        byte[] batterBlob = ItemBlobs.encode(batter, registries);
        LinkProtocol.Recipes part = new LinkProtocol.Recipes(1, 0, 1,
                List.of(batterBlob, ItemBlobs.encode(apple, registries)),
                List.of(new LinkProtocol.RecipeDisplay("homecraftmanagement:food_test", LinkProtocol.KIND_SHAPELESS, 0, 0,
                                List.of(List.of(0), List.of(1)), 0, 0, 0),
                        new LinkProtocol.RecipeDisplay("homecraftmanagement:shaped_test", LinkProtocol.KIND_SHAPED, 1, 2,
                                List.of(List.of(0), List.of(1)), 0, 0, 0)));
        ExactRecipes.Built built = ExactRecipes.build(List.of(part), registries);
        assertEquals(2, built.crafting().size());

        CraftingCategoryExtension jei = new CraftingCategoryExtension();
        RecipeHolder<CraftingRecipe> shapeless = built.crafting().get(0);
        assertTrue(jei.isHandled(shapeless), "JEI's own crafting extension draws it");
        assertEquals(0, jei.getWidth(shapeless));
        List<SlotDisplay> slots = jei.getIngredients(shapeless);
        assertEquals(2, slots.size());
        SlotDisplay.ItemStackSlotDisplay first = assertInstanceOf(SlotDisplay.ItemStackSlotDisplay.class, slots.get(0));
        assertTrue(ItemStack.isSameItemSameComponents(batter, first.stack().create()), "the exact stack, not its item type");

        RecipeHolder<CraftingRecipe> shaped = built.crafting().get(1);
        assertTrue(jei.isHandled(shaped));
        assertEquals(1, jei.getWidth(shaped));
        assertEquals(2, jei.getHeight(shaped));
        assertEquals(2, jei.getIngredients(shaped).size());
        assertEquals("homecraftmanagement:shaped_test", shaped.id().identifier().toString());
        assertEquals("minecraft:potion", BuiltInRegistries.ITEM.getKey(first.stack().create().getItem()).toString());
    }

    /**
     * What {@link JeiRestart} looks for in JEI's {@code Internal}, by name. JEI 31 has a restart
     * hook and a recipe-update handler that drops the synced recipes; JEI 30 has neither. A JEI
     * with the second and without the first would leave the mod no safe way to restart it.
     */
    @Test
    void jeisInternalsOfferAWayToRestartItThatKeepsTheSyncedRecipes() throws ReflectiveOperationException {
        Class<?> internal = Class.forName("mezz.jei.common.Internal");
        assertTrue(java.lang.reflect.Modifier.isStatic(internal.getMethod("hasClientFallbackRecipes").getModifiers()),
                "how the mod sees that JEI dropped the synced recipes");
        boolean dropsRecipes = declares(internal, "clearClientRecipes");
        boolean restartHook = declares(internal, "restartJei");
        assertTrue(restartHook || !dropsRecipes, "JEI's recipe-update handler drops the synced recipes and there is"
                + " no restartJei() to use in its place");
        if (restartHook) {
            assertTrue(java.lang.reflect.Modifier.isStatic(internal.getMethod("restartJei").getModifiers()));
            assertEquals(0, internal.getMethod("restartJei").getParameterCount());
        }
    }

    private static boolean declares(Class<?> owner, String method) {
        try {
            owner.getMethod(method);
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }
}
