package com.dierks.craftbridge.client.jei;

import com.dierks.craftbridge.link.ItemIdentity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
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

    /** What JEI was given: the items, and the rules their keys were worked out under. */
    private record Given(Set<Key> keys, ItemIdentity.Rules rules, List<ItemStack> stacks) {
    }

    private static volatile Given given = new Given(Set.of(), ItemIdentity.Rules.LEGACY, List.of());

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

    /** Record what JEI was just given, replacing what it had before. */
    static void registered(Collection<ItemStack> stacks, ItemIdentity.Rules rules) {
        given = new Given(Set.copyOf(keysOf(stacks, rules)), rules, List.copyOf(stacks));
    }

    /** Every custom item JEI was last given. */
    static Set<Key> registered() {
        return given.keys();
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
        return key.subtype() != null && now.keys().contains(key) ? key.subtype() : null;
    }
}
