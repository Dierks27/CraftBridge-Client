package com.dierks.craftbridge.client;

import com.dierks.craftbridge.link.LinkProtocol;
import com.dierks.craftbridge.link.VarInts;
import com.mojang.logging.LogUtils;
import net.minecraft.core.RegistryAccess;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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
        return new Loaded(built, stored.fingerprint());
    }

    /** What JEI is given: the recipes, and the fingerprint of the set they came from (0 for none). */
    public record Loaded(ExactRecipes.Built recipes, int fingerprint) {
        public static final Loaded NONE = new Loaded(ExactRecipes.Built.EMPTY, 0);
    }
}
