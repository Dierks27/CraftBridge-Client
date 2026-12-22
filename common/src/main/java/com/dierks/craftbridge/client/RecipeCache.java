package com.dierks.craftbridge.client;

import com.dierks.craftbridge.link.LinkProtocol;
import com.dierks.craftbridge.link.VarInts;
import com.mojang.logging.LogUtils;
import com.mojang.authlib.properties.Property;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

/**
 * The server's recipes with their exact ingredients, as they arrive and as they are kept
 * between sessions.
 *
 * <p>They come in parts ({@link LinkProtocol.Recipes}); nothing changes until every part of a
 * set is here, so a set that never completes leaves the last good one in place. A complete set
 * is written to {@code config/craftbridge-client/<server>.recipes} for the same reason the
 * item catalog is ({@link CatalogCache}): JEI takes its recipes when it loads its plugins, and
 * on joining that is before the server has answered the hello.
 *
 * <p>The parts are kept exactly as they arrived, each carrying its own protocol version, so a
 * file written by another version of the mod is simply not read.
 */
public final class RecipeCache {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** The most bytes a stored set may be: {@link LinkProtocol#MAX_RECIPE_PARTS} payloads of 1 MiB. */
    private static final long MAX_FILE_BYTES = (long) LinkProtocol.MAX_RECIPE_PARTS * 1024 * 1024;

    /** The set being received: its revision and the parts that have come so far. */
    private static int pendingRevision;
    private static byte[][] pending;

    private RecipeCache() {
    }

    /** A complete set: its parts in order and a number that changes whenever the content does. */
    public record Stored(List<byte[]> parts, int fingerprint) {
    }

    /**
     * Take one part as it arrived.
     *
     * @return the whole set once this part completes it, otherwise null
     * @throws IllegalArgumentException when the part cannot be read at all
     */
    static Stored accept(byte[] payload) {
        LinkProtocol.Recipes part = LinkProtocol.decodeRecipes(payload);
        if (pending == null || pendingRevision != part.revision() || pending.length != part.parts()) {
            pending = new byte[part.parts()][];
            pendingRevision = part.revision();
        }
        pending[part.part()] = payload;
        for (byte[] have : pending) {
            if (have == null) {
                return null;
            }
        }
        List<byte[]> parts = List.of(pending);
        pending = null;
        return new Stored(parts, fingerprint(parts));
    }

    /** The connection is gone: a half-received set is of no use to the next one. */
    static void forget() {
        pending = null;
    }

    static int fingerprint(List<byte[]> parts) {
        int hash = parts.size();
        for (byte[] part : parts) {
            hash = 31 * hash + Arrays.hashCode(part);
        }
        // 0 is "no recipes at all"; a real set never claims it.
        return hash == 0 ? 1 : hash;
    }

    /**
     * A number for what a set <em>shows</em>, where {@link #fingerprint} is one for its bytes.
     * Two sets JEI would draw alike have the same one, whatever order the server listed the
     * recipes in and however it cut them into parts.
     *
     * <p>It exists for textured heads. A plugin that builds a head gives it a profile with a
     * random id, a new one every time the item is built, so after a plugin reload the same
     * recipes arrive with other bytes; a server walks its recipes in whatever order its map has
     * them, which a reload also changes. Neither is a reason to restart JEI. A head with a
     * texture is therefore compared by its texture, and by everything else on the stack, and not
     * by the id.
     *
     * <p>Only ever compared with another one worked out in the same game session.
     *
     * @return 0 for no recipes at all, and never 0 otherwise
     */
    static int contentFingerprint(List<LinkProtocol.Recipes> parts, RegistryAccess registries) {
        int hash = 0;
        int count = 0;
        for (LinkProtocol.Recipes part : parts) {
            int[] stacks = new int[part.stacks().size()];
            for (int i = 0; i < stacks.length; i++) {
                stacks[i] = stackHash(part.stacks().get(i), registries);
            }
            for (LinkProtocol.RecipeDisplay recipe : part.recipes()) {
                int one = Objects.hash(recipe.id(), recipe.kind(), recipe.width(), recipe.height(),
                        recipe.cookTime(), recipe.experienceMillis(), stackAt(stacks, recipe.result()));
                for (List<Integer> slot : recipe.slots()) {
                    int choices = 1;
                    for (int index : slot) {
                        choices = 31 * choices + stackAt(stacks, index);
                    }
                    one = 31 * one + choices;
                }
                hash += scrambled(one); // a sum: the order the recipes come in does not count
                count++;
            }
        }
        if (count == 0) {
            return 0;
        }
        hash = 31 * hash + count;
        return hash == 0 ? 1 : hash;
    }

    /** As {@link #contentFingerprint(List, RegistryAccess)}, from the parts as they arrived. */
    static int contentFingerprint(Stored set, RegistryAccess registries) {
        if (registries == null) {
            return set.fingerprint();
        }
        try {
            List<LinkProtocol.Recipes> parts = new ArrayList<>(set.parts().size());
            for (byte[] part : set.parts()) {
                parts.add(LinkProtocol.decodeRecipes(part));
            }
            return contentFingerprint(parts, registries);
        } catch (RuntimeException e) {
            return set.fingerprint(); // unreadable: its bytes are all there is to compare
        }
    }

    /**
     * One recipe's number, stirred before it is added to the others'. Added as they are, two
     * recipes that swapped an ingredient would add up to what they did before.
     */
    private static int scrambled(int hash) {
        hash ^= hash >>> 16;
        hash *= 0x85ebca6b;
        hash ^= hash >>> 13;
        hash *= 0xc2b2ae35;
        return hash ^ (hash >>> 16);
    }

    private static int stackAt(int[] stacks, int index) {
        return index >= 0 && index < stacks.length ? stacks[index] : -1 - index;
    }

    /** A stack's blob, by its bytes; a textured head's by everything but its profile's id. */
    private static int stackHash(byte[] blob, RegistryAccess registries) {
        try {
            ItemStack stack = ItemBlobs.decode(blob, registries);
            ResolvableProfile profile = stack.isEmpty() ? null : stack.get(DataComponents.PROFILE);
            if (profile == null || profile.partialProfile().properties().isEmpty()) {
                return Arrays.hashCode(blob);
            }
            TreeSet<String> properties = new TreeSet<>();
            for (Property property : profile.partialProfile().properties().values()) {
                properties.add(property.name() + '=' + property.value());
            }
            ItemStack bare = stack.copy();
            bare.remove(DataComponents.PROFILE);
            int hash = Arrays.hashCode(ItemBlobs.encode(bare, registries));
            hash = 31 * hash + properties.hashCode();
            hash = 31 * hash + profile.name().orElse("").hashCode();
            return 31 * hash + Objects.hashCode(profile.skinPatch());
        } catch (RuntimeException e) {
            return Arrays.hashCode(blob); // not a stack this client can read: its bytes will do
        }
    }

    static void store(Stored set) {
        try {
            Path path = CatalogCache.file("recipes");
            Files.createDirectories(path.getParent());
            VarInts.Writer out = new VarInts.Writer().writeVarInt(set.parts().size());
            for (byte[] part : set.parts()) {
                out.writeBytes(part);
            }
            Files.write(path, out.toByteArray());
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("CraftBridge: could not store the server's recipes: {}", e.toString());
        }
    }

    /** The server no longer sends recipes (an older plugin, or the link's recipes are off): keep none. */
    static boolean clear() {
        pending = null;
        try {
            return Files.deleteIfExists(CatalogCache.file("recipes"));
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("CraftBridge: could not remove the stored recipes: {}", e.toString());
            return false;
        }
    }

    /** The stored set, or null when there is none this version can read. */
    public static Stored stored() {
        try {
            Path path = CatalogCache.file("recipes");
            if (!Files.isRegularFile(path) || Files.size(path) > MAX_FILE_BYTES) {
                return null;
            }
            VarInts.Reader in = new VarInts.Reader(Files.readAllBytes(path));
            int count = in.readVarInt();
            if (count < 1 || count > LinkProtocol.MAX_RECIPE_PARTS) {
                return null;
            }
            List<byte[]> parts = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                parts.add(in.readBytes());
            }
            return new Stored(List.copyOf(parts), fingerprint(parts));
        } catch (IOException | RuntimeException e) {
            LOGGER.info("CraftBridge: ignoring stored recipes this version cannot read ({})", e.toString());
            return null;
        }
    }

    /**
     * The stored set as recipes JEI can draw, or an empty set. Anything unreadable is said in
     * the log and costs no more than itself.
     */
    public static Loaded load() {
        RegistryAccess registries = ClientRegistries.current();
        Stored stored = registries == null ? null : stored();
        if (stored == null) {
            return Loaded.NONE;
        }
        List<LinkProtocol.Recipes> parts = new ArrayList<>(stored.parts().size());
        try {
            for (byte[] part : stored.parts()) {
                parts.add(LinkProtocol.decodeRecipes(part));
            }
        } catch (RuntimeException e) {
            LOGGER.info("CraftBridge: ignoring stored recipes this version cannot read ({})", e.toString());
            return Loaded.NONE;
        }
        ExactRecipes.Built built = ExactRecipes.build(parts, registries);
        LOGGER.info("CraftBridge: read {} of the server's recipe(s) with their exact ingredients{}", built.size(),
                built.skipped() == 0 ? "" : " (" + built.skipped() + " left out)");
        int content;
        try {
            content = contentFingerprint(parts, registries);
        } catch (RuntimeException e) {
            content = stored.fingerprint();
        }
        return new Loaded(built, stored.fingerprint(), content);
    }

    /**
     * What JEI is given: the recipes, the fingerprint of the set they came from (0 for none) and
     * the number for what that set shows ({@link #contentFingerprint(List, RegistryAccess)}; 0 for none).
     */
    public record Loaded(ExactRecipes.Built recipes, int fingerprint, int content) {
        public static final Loaded NONE = new Loaded(ExactRecipes.Built.EMPTY, 0, 0);
    }
}
