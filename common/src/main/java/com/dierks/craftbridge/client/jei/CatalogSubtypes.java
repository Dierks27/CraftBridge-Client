package com.dierks.craftbridge.client.jei;

import com.dierks.craftbridge.client.StackFacts;
import com.dierks.craftbridge.link.ItemIdentity;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import net.minecraft.world.item.ItemStack;

/**
 * What makes two stacks of the same item different, as far as the server's custom items are
 * concerned. The rules themselves are {@link ItemIdentity}'s, shared with the plugin; this is
 * where JEI asks.
 *
 * <p>The name, when there is one. A server's custom item is a vanilla item the plugin dressed
 * up, and the name is the part of that costume which is both stable and the thing the player
 * is actually looking for: a "Personal Computer" is a Personal Computer whether it came out of
 * a crafting grid, a chest or a recipe the server sent us.
 *
 * <p>The whole component patch was tried and is wrong, because not every component is part of
 * an item's identity. A textured head carries {@code minecraft:profile}, and a profile holds a
 * UUID and a resolution state that need not match between the copy a recipe produces and the
 * copy in the player's inventory. Keying on all of it split one item into two: JEI knew a
 * recipe for the one in its list and none for the one in the hand.
 *
 * <p>The same goes for an unnamed item's look. A server's food is tagged "pizza" by its plugin
 * and wears the resource pack's model only for a player whose pack loaded, so the pizza in the
 * hand and the pizza a recipe makes differ by a component and are still one item. Since
 * CraftBridge 0.20 the server says, per item, when the plugin's data is what tells stacks
 * apart, and then the look is left out of it. On a server that does not say (anything before
 * 0.20) the old rule holds exactly: with no name at all, the whole patch decides, so that
 * items told apart by nothing but a texture are still told apart.
 *
 * <p>Two custom items sharing an item and a name become one entry here: they are the same
 * item to anyone looking at them.
 */
final class CatalogSubtypes implements ISubtypeInterpreter<ItemStack> {

    static final CatalogSubtypes INSTANCE = new CatalogSubtypes();

    private CatalogSubtypes() {
    }

    @Override
    public Object getSubtypeData(ItemStack stack, UidContext context) {
        return key(stack);
    }

    /**
     * What sets this stack apart from a plain one of its item, or null when nothing does, under
     * the rules JEI was last given ({@link CustomItems#rules()}): the same answer for a stack in
     * JEI's list, in a recipe and in the player's hand.
     */
    static Object key(ItemStack stack) {
        return key(stack, CustomItems.rules());
    }

    static Object key(ItemStack stack, ItemIdentity.Rules rules) {
        return ItemIdentity.subtype(new StackFacts(stack), rules);
    }
}
