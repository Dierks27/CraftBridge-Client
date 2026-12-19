package com.dierks.craftbridge.client.jei;

import com.mojang.logging.LogUtils;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.ISubtypeRegistration;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.Map;

/**
 * Gives the server's custom items their subtypes on an item JEI already tells apart its own way.
 *
 * <p>JEI keeps one subtype interpreter per item and refuses a second (it logs an error and
 * keeps the first). Its own plugin, which always loads first, claims potions, enchanted books,
 * fireworks and a few more. A server's custom drink built on a potion would therefore be left
 * to JEI's potion rule, which looks only at the potion type: every such drink has none, so all
 * of them became one ingredient, sharing one tile and each other's recipes.
 *
 * <p>So for an item that is already claimed, the claim is kept and the custom items are laid
 * over it: a stack that is one of the server's custom items gets its key from
 * {@link CatalogSubtypes}, and every other stack of that item is answered by the interpreter
 * that was there, exactly as before. Vanilla potions stay vanilla potions.
 *
 * <p>JEI's API has no way to ask for or replace an interpreter, so this reaches into JEI's
 * registration ({@code SubtypeRegistration.getInterpreters()} and its map) by reflection, the
 * same way {@link JeiRestart} reaches its restart hook. If that ever fails, the answer is
 * {@link Claim#UNKNOWN} and the caller registers as it always did.
 */
final class SubtypeLayers {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** What was found for an item, and done about it. */
    enum Claim {
        /** Nobody has claimed the item: register an interpreter for it the ordinary way. */
        FREE,
        /** Another interpreter had it; the custom items are now laid over that one. */
        LAYERED,
        /** JEI's registration could not be read. */
        UNKNOWN
    }

    /** The custom items first, then whatever interpreter the item already had. */
    static final class Layered implements ISubtypeInterpreter<ItemStack> {
        private final ISubtypeInterpreter<ItemStack> below;

        Layered(ISubtypeInterpreter<ItemStack> below) {
            this.below = below;
        }

        @Override
        public Object getSubtypeData(ItemStack stack, UidContext context) {
            Object custom = CustomItems.customSubtype(stack);
            return custom != null ? custom : below.getSubtypeData(stack, context);
        }
    }

    private static boolean saidWhy;

    private SubtypeLayers() {
    }

    /** See the class comment. Never throws. */
    static Claim claim(ISubtypeRegistration registration, Item item) {
        try {
            Object interpreters = registration.getClass().getMethod("getInterpreters").invoke(registration);
            Field field = interpreters.getClass().getDeclaredField("map");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<Object, ISubtypeInterpreter<?>> map = (Map<Object, ISubtypeInterpreter<?>>) field.get(interpreters);
            ISubtypeInterpreter<?> existing = map.get(item);
            if (existing == null) {
                return Claim.FREE;
            }
            if (existing instanceof Layered || existing == CatalogSubtypes.INSTANCE) {
                return Claim.LAYERED; // ours already, one way or the other
            }
            @SuppressWarnings("unchecked")
            ISubtypeInterpreter<ItemStack> below = (ISubtypeInterpreter<ItemStack>) existing;
            map.put(item, new Layered(below));
            return Claim.LAYERED;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            if (!saidWhy) {
                saidWhy = true;
                LOGGER.info("CraftBridge: could not look into JEI's subtype registration ({}); custom items built on"
                        + " an item JEI already tells apart (a potion, say) may share one tile", e.toString());
            }
            return Claim.UNKNOWN;
        }
    }
}
