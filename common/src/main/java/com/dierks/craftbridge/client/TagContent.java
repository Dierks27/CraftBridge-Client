package com.dierks.craftbridge.client;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;

import java.util.List;
import java.util.OptionalInt;

/**
 * A number for which items, blocks and fluids are in which tag.
 *
 * <p>JEI turns a tag into items when it starts: in every recipe that takes a tag, on its tag
 * pages and in its tag search. A recipe names the tag and not what is in it, so a data pack
 * change to a tag alone leaves the recipes, and {@link SyncedRecipes#contentFingerprint}, as
 * they were.
 *
 * <p>Only ever compared with another one worked out in the same game session.
 */
public final class TagContent {

    /** The kinds of thing JEI shows by tag. */
    private static final List<ResourceKey<? extends Registry<?>>> SHOWN =
            List.of(Registries.ITEM, Registries.BLOCK, Registries.FLUID);

    private TagContent() {
    }

    /** @return the number, or empty when there are no registries to read it from */
    public static OptionalInt fingerprint(RegistryAccess registries) {
        if (registries == null) {
            return OptionalInt.empty();
        }
        int hash = 1;
        for (ResourceKey<? extends Registry<?>> kind : SHOWN) {
            hash = 31 * hash + registries.lookup(kind).map(TagContent::of).orElse(0);
        }
        return OptionalInt.of(hash);
    }

    private static <T> int of(Registry<T> registry) {
        // Sums: neither the order of the tags nor the order inside one counts.
        return registry.getTags().mapToInt(tag -> RecipeCache.scrambled(
                31 * tag.key().location().hashCode() + members(registry, tag))).sum();
    }

    private static <T> int members(Registry<T> registry, HolderSet.Named<T> tag) {
        int hash = tag.size();
        for (Holder<T> member : tag) {
            hash += RecipeCache.scrambled(registry.getId(member.value()) + 1);
        }
        return hash;
    }
}
