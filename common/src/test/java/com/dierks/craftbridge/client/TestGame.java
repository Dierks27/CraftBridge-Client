package com.dierks.craftbridge.client;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.item.Item;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Starts the game's registries for tests in other packages; see {@link GameStacks#registries()}. */
public final class TestGame {

    private TestGame() {
    }

    public static RegistryAccess registries() {
        return GameStacks.registries();
    }

    /**
     * Put these items, and no others, in the planks tag, the way a tag packet from the server
     * does; every other tag keeps what it has.
     *
     * @return what was in it, to put back
     */
    public static List<Item> planks(List<Item> items) {
        registries();
        Map<TagKey<Item>, List<Holder<Item>>> tags = new HashMap<>();
        for (HolderSet.Named<Item> tag : BuiltInRegistries.ITEM.getTags().toList()) {
            tags.put(tag.key(), tag.stream().toList());
        }
        List<Holder<Item>> before = tags.getOrDefault(ItemTags.PLANKS, List.of());
        tags.put(ItemTags.PLANKS, items.stream().<Holder<Item>>map(BuiltInRegistries.ITEM::wrapAsHolder).toList());
        BuiltInRegistries.ITEM.prepareTagReload(new TagLoader.LoadResult<>(Registries.ITEM, tags)).apply();
        return before.stream().map(Holder::value).toList();
    }
}
