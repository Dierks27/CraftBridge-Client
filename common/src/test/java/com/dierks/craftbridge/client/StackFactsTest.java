package com.dierks.craftbridge.client;

import com.dierks.craftbridge.link.ItemIdentity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The identity rules on the game's own item stacks: what JEI is told about a stack in its
 * list, in a recipe and in the player's hand. (The rules themselves are tested on stand-in
 * stacks in {@code ItemIdentityTest}; this is the reading of real components.)
 */
class StackFactsTest {

    private static Object key(ItemStack stack, ItemIdentity.Rules rules) {
        return ItemIdentity.subtype(new StackFacts(stack), rules);
    }

    private static final ItemIdentity.Rules BY_DATA =
            new ItemIdentity.Rules(List.of(), Set.of("minecraft:pumpkin_pie", "minecraft:bone_meal"));
    private static final ItemIdentity.Rules BY_KEY = new ItemIdentity.Rules(List.of(GameStacks.FOOD), Set.of());

    @Test
    void aHeldFoodMatchesItsTileWhicheverLookItHas() {
        ItemStack pizza = GameStacks.food(Items.PUMPKIN_PIE, "pizza", "Pizza");
        ItemStack held = GameStacks.withModel(pizza, "hcm:pizza");
        assertNotNull(key(pizza, BY_DATA));
        assertEquals(key(pizza, BY_DATA), key(held, BY_DATA));
        assertEquals(key(pizza, BY_KEY), key(held, BY_KEY));
        assertEquals(key(pizza, BY_DATA).hashCode(), key(held, BY_DATA).hashCode(), "JEI hashes these");
        // An older server's catalog: the old rule, under which the two looks differ.
        assertNotEquals(key(pizza, ItemIdentity.Rules.LEGACY), key(held, ItemIdentity.Rules.LEGACY));
    }

    @Test
    void twoFoodsOnOneBaseItemAreToldApartAndPlainItemsAreNotCustom() {
        ItemStack batter = GameStacks.food(Items.BONE_MEAL, "batter", "Batter");
        ItemStack dough = GameStacks.food(Items.BONE_MEAL, "dough", "Dough");
        assertNotEquals(key(batter, BY_DATA), key(dough, BY_DATA));
        assertNotEquals(key(batter, BY_KEY), key(dough, BY_KEY));
        GameStacks.registries();
        assertNull(key(new ItemStack(Items.BONE_MEAL), BY_DATA));
        assertNull(key(new ItemStack(Items.BONE_MEAL), BY_KEY));
        assertNull(key(new ItemStack(Items.BONE_MEAL), ItemIdentity.Rules.LEGACY));
    }

    @Test
    void theNamedKeyIsReadFromTheBukkitDataAndSurvivesARename() {
        ItemStack pizza = GameStacks.food(Items.PUMPKIN_PIE, "pizza", "Pizza");
        StackFacts facts = new StackFacts(pizza);
        assertEquals("minecraft:pumpkin_pie", facts.item());
        assertNotNull(facts.pdc(GameStacks.FOOD));
        assertNull(facts.pdc("homecraftmanagement:other"));
        assertNull(facts.customName(), "an item name is not a custom name");
        ItemStack renamed = pizza.copy();
        renamed.set(DataComponents.CUSTOM_NAME, Component.literal("Lilah's pizza"));
        assertEquals(key(pizza, BY_KEY), key(renamed, BY_KEY));
        assertEquals("Lilah's pizza", key(renamed, BY_DATA), "without a named key, a name still decides");
    }

    @Test
    void aNamedItemIsToldApartByItsNameAsBefore() {
        ItemStack pc = GameStacks.named(Items.PLAYER_HEAD, "Personal Computer");
        ItemStack held = pc.copy();
        held.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("another copy's component"))));
        for (ItemIdentity.Rules rules : List.of(ItemIdentity.Rules.LEGACY, BY_DATA, BY_KEY)) {
            assertEquals("Personal Computer", key(pc, rules));
            assertEquals(key(pc, rules), key(held, rules));
        }
    }

    @Test
    void anUnnamedItemWithNoPluginDataIsToldApartByEveryComponentAsBefore() {
        GameStacks.registries();
        ItemStack one = new ItemStack(Items.PLAYER_HEAD);
        one.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("texture a"))));
        ItemStack other = new ItemStack(Items.PLAYER_HEAD);
        other.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("texture b"))));
        ItemIdentity.Rules heads = new ItemIdentity.Rules(List.of(GameStacks.FOOD), Set.of("minecraft:player_head"));
        assertNotEquals(key(one, heads), key(other, heads));
        assertEquals(key(one, heads), key(one.copy(), heads));
    }

    @Test
    void theLookFreePatchIgnoresOnlyTheModel() {
        ItemStack pizza = GameStacks.food(Items.PUMPKIN_PIE, "pizza", "Pizza");
        assertEquals(new StackFacts(pizza).patchWithoutLook(),
                new StackFacts(GameStacks.withModel(pizza, "hcm:pizza")).patchWithoutLook());
        assertNotEquals(new StackFacts(pizza).patch(), new StackFacts(GameStacks.withModel(pizza, "hcm:pizza")).patch());
        GameStacks.registries();
        ItemStack onlyModel = GameStacks.withModel(new ItemStack(Items.ARMOR_STAND), "deco:statue");
        assertNull(new StackFacts(onlyModel).patchWithoutLook());
        assertNotNull(new StackFacts(onlyModel).patch());
    }
}
