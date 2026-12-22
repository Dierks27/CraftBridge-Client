package com.dierks.craftbridge.client;

import com.mojang.serialization.DynamicOps;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/**
 * A number for how an item's tile looks in JEI: its name, lore, model and every other component,
 * whatever order they are written in. A custom item whose name, lore or model the server changed
 * is still the same item to JEI, so its key does not say that the tile is out of date; this does.
 *
 * <p>Two things do not count, because nobody sees them and a plugin may make new ones each time
 * it builds the item: a textured head's random profile id (it is told by its texture, as in
 * {@link SyncedRecipes}), and the plugin's own data on the stack. Where that data is what tells
 * two items apart it is in the item's key already.
 *
 * <p>Only ever compared with another one worked out in the same game session.
 */
public final class StackLook {

    private StackLook() {
    }

    /**
     * @param registries the connection's registries, or null for the game's built-in ones only
     * @return the number; 0 for every stack the game cannot write out, so that two of those are
     *         never taken for different ones
     */
    public static int of(ItemStack stack, RegistryAccess registries) {
        try {
            DynamicOps<Tag> ops = registries == null ? NbtOps.INSTANCE
                    : registries.createSerializationContext(NbtOps.INSTANCE);
            ItemStack bare = stack.copyWithCount(1);
            bare.remove(DataComponents.CUSTOM_DATA);
            return SyncedRecipes.hash(ItemStack.CODEC.encodeStart(ops, bare).getOrThrow());
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
