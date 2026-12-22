package com.dierks.craftbridge.client;

import com.mojang.serialization.DynamicOps;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.RecipeDisplay;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.OptionalInt;

/**
 * A number for what a set of synced recipes <em>shows</em>: the recipes a server sent through
 * the loader's recipe sync, as JEI would draw them.
 *
 * <p>It is the counterpart of {@link RecipeCache#contentFingerprint} for the plain copies. A
 * server that syncs its recipes again after a plugin reload usually sends the very same ones,
 * and that is no reason to restart JEI. They cannot be compared as objects (a recipe has no
 * {@code equals}) and a new sync is a new set of objects every time, so each recipe is compared
 * by its id, its kind and what it displays: the game's own description of its slots, its result,
 * its station and its times ({@code Recipe.display()}), written out with the game's codec. A
 * recipe that displays nothing (the game's special ones, such as firework stars) is compared by
 * its bytes on the wire instead.
 *
 * <p>Not by the recipe's own codec: a recipe that arrived over the network cannot be written
 * with it (a shaped recipe no longer knows the pattern it was read from). And not by the wire
 * bytes alone, because of the heads below.
 *
 * <p>The same two things that do not count for the exact recipes do not count here. The order
 * does not, and a textured head is told by its texture and everything else on the stack, not by
 * its profile's id: a plugin that builds a head gives it a new random id every time.
 *
 * <p>A recipe that takes a tag is told by the tag's name, not by what is in it: that is
 * {@link TagContent}'s to notice.
 *
 * <p>Only ever compared with another one worked out in the same game session.
 */
public final class SyncedRecipes {

    /** The component a head keeps its profile in, as the game writes it. */
    private static final String PROFILE = "minecraft:profile";
    private static final String PROFILE_ID = "id";
    private static final String PROFILE_PROPERTIES = "properties";

    private SyncedRecipes() {
    }

    /**
     * @return 0 for no recipes at all and never 0 otherwise; empty when it cannot be worked out
     *         (no registries, or a recipe that can be written out neither way), and then nothing
     *         may be concluded from it
     */
    public static OptionalInt contentFingerprint(Collection<? extends RecipeHolder<?>> recipes,
                                                 RegistryAccess registries) {
        if (recipes.isEmpty()) {
            return OptionalInt.of(0);
        }
        if (registries == null) {
            return OptionalInt.empty();
        }
        try {
            DynamicOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
            int hash = 0;
            int count = 0;
            for (RecipeHolder<?> holder : recipes) {
                int one = 31 * holder.id().identifier().hashCode() + shown(holder.value(), ops, registries);
                one = 31 * one + holder.value().getSerializer().hashCode(); // one object per kind, per session
                hash += RecipeCache.scrambled(one); // a sum: the order the recipes come in does not count
                count++;
            }
            hash = 31 * hash + count;
            return OptionalInt.of(hash == 0 ? 1 : hash);
        } catch (RuntimeException e) {
            return OptionalInt.empty();
        }
    }

    /** What one recipe shows; throws when that cannot be worked out either way. */
    private static int shown(Recipe<?> recipe, DynamicOps<Tag> ops, RegistryAccess registries) {
        try {
            List<RecipeDisplay> displays = recipe.display();
            if (!displays.isEmpty()) {
                int hash = 7;
                for (RecipeDisplay display : displays) {
                    hash = 31 * hash + hash(RecipeDisplay.CODEC.encodeStart(ops, display).getOrThrow());
                }
                return hash;
            }
        } catch (RuntimeException e) {
            // A display this client cannot write out: the recipe's bytes will do.
        }
        ByteBuf raw = Unpooled.buffer();
        try {
            Recipe.STREAM_CODEC.encode(new RegistryFriendlyByteBuf(raw, registries), recipe);
            byte[] bytes = new byte[raw.readableBytes()];
            raw.readBytes(bytes);
            return Arrays.hashCode(bytes);
        } finally {
            raw.release();
        }
    }

    /** A tag's content: a compound by its entries in any order, a textured profile without its id. */
    static int hash(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            return hash(compound, null);
        }
        if (tag instanceof ListTag list) {
            int hash = 7;
            for (Tag each : list) {
                hash = 31 * hash + hash(each);
            }
            return hash;
        }
        return tag.hashCode();
    }

    private static int hash(CompoundTag compound, String without) {
        int hash = 0;
        for (String key : compound.keySet()) {
            if (key.equals(without)) {
                continue;
            }
            Tag value = compound.get(key);
            int content = PROFILE.equals(key) && value instanceof CompoundTag profile && textured(profile)
                    ? hash(profile, PROFILE_ID)
                    : hash(value);
            hash += RecipeCache.scrambled(31 * key.hashCode() + content);
        }
        return 31 * hash + 1;
    }

    /** A profile that carries its own properties (a head's texture), whatever shape they are written in. */
    private static boolean textured(CompoundTag profile) {
        Tag properties = profile.get(PROFILE_PROPERTIES);
        return properties instanceof CompoundTag map ? !map.isEmpty()
                : properties instanceof ListTag list && !list.isEmpty();
    }
}
