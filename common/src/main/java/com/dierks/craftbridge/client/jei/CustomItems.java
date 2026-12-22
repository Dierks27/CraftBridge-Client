package com.dierks.craftbridge.client.jei;

import com.dierks.craftbridge.client.ClientRegistries;
import com.dierks.craftbridge.client.StackLook;
import com.dierks.craftbridge.link.ItemIdentity;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The server's custom items as JEI was last given them, each identified the way JEI tells them
 * apart: by base item and {@link CatalogSubtypes} key, under the rules of the catalog they came
 * from.
 *
 * <p>Kept so the rest of the mod can ask "is this stack one of the server's custom items?"
 * with the same answer JEI's item list gives — a renamed or damaged vanilla item is not, a
 * "Sweet Berry Soup" on a beetroot soup base is.
 */
final class CustomItems {

    /** One custom item: its base item and what sets it apart from a plain one. */
    record Key(Item item, Object subtype) {
    }

    /**
     * What JEI was given: the items with how each one's tile looks ({@link StackLook}), which of
     * them the catalog listed, and the rules their keys were worked out under.
     */
    private record Given(Map<Key, Integer> looks, Set<Key> listed, ItemIdentity.Rules rules, List<ItemStack> stacks) {
    }

    private static volatile Given given = new Given(Map.of(), Set.of(), ItemIdentity.Rules.LEGACY, List.of());

    private CustomItems() {
    }

    /** The key JEI files this stack under, whether or not it is a custom item. */
    static Key keyOf(ItemStack stack) {
        return keyOf(stack, given.rules());
    }

    /** The key this stack would have under another catalog's rules. */
    static Key keyOf(ItemStack stack, ItemIdentity.Rules rules) {
        return new Key(stack.getItem(), CatalogSubtypes.key(stack, rules));
    }

    /** The custom items among these stacks, as keys under the given rules. */
    static Set<Key> keysOf(Collection<ItemStack> stacks, ItemIdentity.Rules rules) {
        Set<Key> keys = new HashSet<>();
        for (ItemStack stack : stacks) {
            Key key = keyOf(stack, rules);
            if (key.subtype() != null) {
                keys.add(key);
            }
        }
        return keys;
    }

    /**
     * The custom items among these stacks, as {@link #keysOf}, each with how its tile looks. Of
     * two stacks with one key the first counts, as it does for JEI's list.
     */
    static Map<Key, Integer> looksOf(Collection<ItemStack> stacks, ItemIdentity.Rules rules) {
        RegistryAccess registries = ClientRegistries.current();
        Map<Key, Integer> looks = new HashMap<>();
        for (ItemStack stack : stacks) {
            Key key = keyOf(stack, rules);
            if (key.subtype() != null && !looks.containsKey(key)) {
                looks.put(key, StackLook.of(stack, registries));
            }
        }
        return looks;
    }

    /**
     * Record what JEI was just given, replacing what it had before.
     *
     * @param catalog the catalog's items
     * @param others  items from elsewhere that the catalog does not list
     */
    static void registered(List<ItemStack> catalog, List<ItemStack> others, ItemIdentity.Rules rules) {
        Map<Key, Integer> looks = looksOf(catalog, rules);
        Set<Key> listed = Set.copyOf(looks.keySet());
        looksOf(others, rules).forEach(looks::putIfAbsent);
        List<ItemStack> stacks = new ArrayList<>(catalog);
        stacks.addAll(others);
        given = new Given(Map.copyOf(looks), listed, rules, List.copyOf(stacks));
    }

    /**
     * Whether JEI's list is what a catalog with these items ({@link #looksOf}) and rules would
     * make it: every one of them there and looking the same, and none there because of an
     * earlier catalog that this one no longer lists.
     */
    static boolean matches(Map<Key, Integer> looks, ItemIdentity.Rules rules) {
        Given now = given;
        return now.rules().equals(rules) && now.looks().entrySet().containsAll(looks.entrySet())
                && looks.keySet().containsAll(now.listed());
    }

    /** Every custom item JEI was last given, with how its tile looks. */
    static Map<Key, Integer> registered() {
        return given.looks();
    }

    /** Those of them that the catalog listed. */
    static Set<Key> listed() {
        return given.listed();
    }

    /** One stack of every custom item JEI was last given, in catalog order. */
    static List<ItemStack> stacks() {
        return given.stacks();
    }

    /** The rules JEI's subtypes follow until it next loads its plugins. */
    static ItemIdentity.Rules rules() {
        return given.rules();
    }

    /** Whether this stack is one of the server's custom items JEI knows about. */
    static boolean isCustom(ItemStack stack) {
        return customSubtype(stack) != null;
    }

    /** What sets this stack apart, if it is one of the server's custom items JEI knows about; else null. */
    static Object customSubtype(ItemStack stack) {
        Given now = given;
        Key key = keyOf(stack, now.rules());
        return key.subtype() != null && now.looks().containsKey(key) ? key.subtype() : null;
    }
}
