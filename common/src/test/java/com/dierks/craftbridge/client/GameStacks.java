package com.dierks.craftbridge.client;

import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Real item stacks for the tests, built the way a Paper server's plugins build them: a vanilla
 * item with an item name, the plugin's tag under {@code PublicBukkitValues} in its custom data
 * and, for a player whose resource pack loaded, an item model.
 */
final class GameStacks {

    static final String FOOD = "homecraftmanagement:food";

    private static boolean started;

    private GameStacks() {
    }

    /**
     * Start the game's registries once; every test that touches an item needs them. An item's
     * default components are only bound once the data registries are there (a server does it
     * when it loads its data, a client when it joins), so that is done here as well.
     */
    static synchronized RegistryAccess registries() {
        if (!started) {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(vanillaLookup())
                    .forEach(DataComponentInitializers.PendingComponents::apply);
            started = true;
        }
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    /**
     * Vanilla's own registries with their data, as its data generators build them. Minecraft
     * 26.3 renamed the factory, and one copy of this test serves both, so it is found by name.
     */
    private static HolderLookup.Provider vanillaLookup() {
        try {
            try {
                return (HolderLookup.Provider) VanillaRegistries.class.getMethod("createLookup").invoke(null);
            } catch (NoSuchMethodException since263) {
                Object world = VanillaRegistries.class.getMethod("createWorldLookup").invoke(null);
                return (HolderLookup.Provider) VanillaRegistries.class
                        .getMethod("createReloadableLookup", HolderLookup.Provider.class).invoke(null, world);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("could not build vanilla's registries for the tests", e);
        }
    }

    /** A Kitchen food as its recipe makes it: no model. */
    static ItemStack food(Item base, String id, String name) {
        registries();
        ItemStack stack = new ItemStack(base);
        stack.set(DataComponents.ITEM_NAME, Component.literal(name));
        CompoundTag values = new CompoundTag();
        values.putString(FOOD, id);
        CompoundTag data = new CompoundTag();
        data.put("PublicBukkitValues", values);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return stack;
    }

    /** The same stack as a player whose pack loaded holds it. */
    static ItemStack withModel(ItemStack stack, String model) {
        ItemStack modelled = stack.copy();
        modelled.set(DataComponents.ITEM_MODEL, Identifier.parse(model));
        return modelled;
    }

    static ItemStack named(Item base, String name) {
        registries();
        ItemStack stack = new ItemStack(base);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }
}
