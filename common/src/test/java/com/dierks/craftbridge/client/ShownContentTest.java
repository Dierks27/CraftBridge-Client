package com.dierks.craftbridge.client;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What makes a tile or a tag look different in JEI ({@link StackLook}, {@link TagContent}), and what does not. */
class ShownContentTest {

    private static ItemStack head(String texture) {
        ItemStack stack = GameStacks.named(Items.PLAYER_HEAD, "Mailbox");
        stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(new GameProfile(UUID.randomUUID(), "",
                new PropertyMap(ImmutableMultimap.of("textures", new Property("textures", texture))))));
        return stack;
    }

    @Test
    void aLookIsTheNameTheLoreAndTheModelAndNotTheRandomIdOrThePluginsData() {
        RegistryAccess registries = GameStacks.registries();
        ItemStack pizza = GameStacks.food(Items.BREAD, "pizza", "Pizza");
        int look = StackLook.of(pizza, registries);
        assertNotEquals(0, look, "it could be worked out");
        assertEquals(look, StackLook.of(ItemBlobs.decode(ItemBlobs.encode(pizza, registries), registries), registries),
                "the same item from another message");
        assertNotEquals(look, StackLook.of(GameStacks.food(Items.BREAD, "pizza", "Pizza Slice"), registries), "a name");
        assertNotEquals(look, StackLook.of(GameStacks.withModel(pizza, "hcm:pizza"), registries), "a model");
        ItemStack described = pizza.copy();
        described.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Hot"))));
        assertNotEquals(look, StackLook.of(described, registries), "lore");

        ItemStack stamped = pizza.copy();
        CompoundTag data = new CompoundTag();
        data.putString("made", UUID.randomUUID().toString());
        stamped.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        assertEquals(look, StackLook.of(stamped, registries), "nobody sees a plugin's own data");

        assertEquals(StackLook.of(head("wood"), registries), StackLook.of(head("wood"), registries), "a head built again");
        assertNotEquals(StackLook.of(head("wood"), registries), StackLook.of(head("iron"), registries), "another texture");
    }

    @Test
    void theTagsAreToldByWhatIsInThemInAnyOrder() {
        assertEquals(OptionalInt.empty(), TagContent.fingerprint(null));
        RegistryAccess registries = GameStacks.registries();
        List<Item> before = TestGame.planks(List.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS));
        try {
            OptionalInt two = TagContent.fingerprint(registries);
            assertTrue(two.isPresent());
            TestGame.planks(List.of(Items.BIRCH_PLANKS, Items.OAK_PLANKS));
            assertEquals(two, TagContent.fingerprint(registries), "the same items in another order");
            TestGame.planks(List.of(Items.OAK_PLANKS));
            assertNotEquals(two, TagContent.fingerprint(registries), "an item less");
            TestGame.planks(List.of(Items.OAK_PLANKS, Items.STONE));
            assertNotEquals(two, TagContent.fingerprint(registries), "another item");
            TestGame.planks(List.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS));
            assertEquals(two, TagContent.fingerprint(registries), "and back");
        } finally {
            TestGame.planks(before);
        }
    }
}
