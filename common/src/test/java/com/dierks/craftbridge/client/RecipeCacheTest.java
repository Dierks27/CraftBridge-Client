package com.dierks.craftbridge.client;

import com.dierks.craftbridge.link.LinkProtocol;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Recipes arrive in parts; nothing is a set until every part of one revision is here. */
class RecipeCacheTest {

    private static byte[] part(int revision, int part, int parts, String id) {
        return LinkProtocol.encode(new LinkProtocol.Recipes(revision, part, parts, List.of(new byte[]{1}), List.of(
                new LinkProtocol.RecipeDisplay(id, LinkProtocol.KIND_SHAPELESS, 0, 0, List.of(List.of(0)), 0, 0, 0))));
    }

    @Test
    void aOnePartSetIsCompleteAtOnce() {
        RecipeCache.forget();
        byte[] only = part(5, 0, 1, "a:b");
        RecipeCache.Stored set = RecipeCache.accept(only);
        assertNotNull(set);
        assertEquals(1, set.parts().size());
        assertArrayEquals(only, set.parts().get(0));
        assertNotEquals(0, set.fingerprint());
    }

    @Test
    void aSetIsCompleteOnlyWhenEveryPartIsHereInWhateverOrder() {
        RecipeCache.forget();
        byte[] first = part(9, 0, 3, "a:one");
        byte[] second = part(9, 1, 3, "a:two");
        byte[] third = part(9, 2, 3, "a:three");
        assertNull(RecipeCache.accept(third));
        assertNull(RecipeCache.accept(first));
        RecipeCache.Stored set = RecipeCache.accept(second);
        assertNotNull(set);
        assertArrayEquals(first, set.parts().get(0));
        assertArrayEquals(second, set.parts().get(1));
        assertArrayEquals(third, set.parts().get(2));
    }

    @Test
    void aNewRevisionStartsOverAndAHalfSetNeverCompletesFromAnother() {
        RecipeCache.forget();
        assertNull(RecipeCache.accept(part(1, 0, 2, "a:old")));
        assertNull(RecipeCache.accept(part(2, 1, 2, "a:new_second")), "part 2 of another set does not finish the first");
        assertNotNull(RecipeCache.accept(part(2, 0, 2, "a:new_first")));
        // A disconnect drops whatever was half received.
        assertNull(RecipeCache.accept(part(3, 0, 2, "a:x")));
        RecipeCache.forget();
        assertNull(RecipeCache.accept(part(3, 1, 2, "a:y")));
    }

    @Test
    void theFingerprintFollowsTheContent() {
        RecipeCache.forget();
        int one = RecipeCache.accept(part(5, 0, 1, "a:b")).fingerprint();
        int same = RecipeCache.accept(part(5, 0, 1, "a:b")).fingerprint();
        int other = RecipeCache.accept(part(6, 0, 1, "a:c")).fingerprint();
        assertEquals(one, same, "the same recipes again are not news: JEI is not restarted");
        assertNotEquals(one, other);
    }

    @Test
    void anUnreadablePartIsRefusedAndChangesNothing() {
        RecipeCache.forget();
        assertNull(RecipeCache.accept(part(4, 0, 2, "a:first")));
        assertThrows(IllegalArgumentException.class, () -> RecipeCache.accept(new byte[]{3, 4, 9, 2, 0, 0}));
        assertThrows(IllegalArgumentException.class, () -> RecipeCache.accept(new byte[]{2, 4, 1, 2, 0, 0}));
        assertNotNull(RecipeCache.accept(part(4, 1, 2, "a:second")), "the set it interrupted still completes");
    }
}
