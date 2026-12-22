package com.dierks.craftbridge.client;

import com.dierks.craftbridge.link.LinkProtocol;
import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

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

    // ---- what a set shows, as against its bytes ---------------------------------------

    private static final String WOOD = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Im1haWxib3gifX19";
    private static final String IRON = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6ImNvbXB1dGVyIn19fQ";

    /** A textured head as a plugin builds one: a profile with a random id and the texture. */
    private static ItemStack head(String name, String texture) {
        ItemStack stack = GameStacks.named(Items.PLAYER_HEAD, name);
        stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(new GameProfile(UUID.randomUUID(), "",
                new PropertyMap(ImmutableMultimap.of("textures", new Property("textures", texture))))));
        return stack;
    }

    /** "planks make this" as one recipe of a one-part set. */
    private static LinkProtocol.RecipeDisplay recipe(String id, int ingredient, int result) {
        return new LinkProtocol.RecipeDisplay(id, LinkProtocol.KIND_SHAPELESS, 0, 0, List.of(List.of(ingredient)),
                result, 0, 0);
    }

    private static int content(RegistryAccess registries, LinkProtocol.Recipes... parts) {
        return RecipeCache.contentFingerprint(List.of(parts), registries);
    }

    @Test
    void aHeadBuiltAgainWithAnotherRandomIdIsTheSameRecipeAndOtherBytes() {
        RegistryAccess registries = GameStacks.registries();
        byte[] planks = ItemBlobs.encode(new ItemStack(Items.OAK_PLANKS), registries);
        byte[] before = ItemBlobs.encode(head("Mailbox", WOOD), registries);
        byte[] after = ItemBlobs.encode(head("Mailbox", WOOD), registries); // the plugin reloaded
        LinkProtocol.Recipes first = new LinkProtocol.Recipes(1, 0, 1, List.of(planks, before),
                List.of(recipe("homecraftmanagement:mailbox", 0, 1)));
        LinkProtocol.Recipes second = new LinkProtocol.Recipes(2, 0, 1, List.of(planks, after),
                List.of(recipe("homecraftmanagement:mailbox", 0, 1)));

        RecipeCache.Stored firstSet = new RecipeCache.Stored(List.of(LinkProtocol.encode(first)),
                RecipeCache.fingerprint(List.of(LinkProtocol.encode(first))));
        RecipeCache.Stored secondSet = new RecipeCache.Stored(List.of(LinkProtocol.encode(second)),
                RecipeCache.fingerprint(List.of(LinkProtocol.encode(second))));
        assertNotEquals(firstSet.fingerprint(), secondSet.fingerprint(), "the bytes differ: 0.5.1 restarted JEI here");
        assertEquals(RecipeCache.contentFingerprint(firstSet, registries),
                RecipeCache.contentFingerprint(secondSet, registries), "what JEI would draw does not");
        assertEquals(content(registries, first), RecipeCache.contentFingerprint(firstSet, registries),
                "the same number from the parts as they arrive and as JEI's start reads them back");
        assertNotEquals(0, content(registries, first));
    }

    @Test
    void anotherTextureNameIngredientOrCountIsAnotherRecipe() {
        RegistryAccess registries = GameStacks.registries();
        byte[] planks = ItemBlobs.encode(new ItemStack(Items.OAK_PLANKS), registries);
        byte[] iron = ItemBlobs.encode(new ItemStack(Items.IRON_INGOT), registries);
        List<LinkProtocol.RecipeDisplay> one = List.of(recipe("hcm:block", 0, 1));
        int mailbox = content(registries, new LinkProtocol.Recipes(1, 0, 1,
                List.of(planks, ItemBlobs.encode(head("Mailbox", WOOD), registries)), one));

        assertNotEquals(mailbox, content(registries, new LinkProtocol.Recipes(1, 0, 1,
                List.of(planks, ItemBlobs.encode(head("Mailbox", IRON), registries)), one)), "another texture");
        assertNotEquals(mailbox, content(registries, new LinkProtocol.Recipes(1, 0, 1,
                List.of(planks, ItemBlobs.encode(head("Letterbox", WOOD), registries)), one)), "another name");
        assertNotEquals(mailbox, content(registries, new LinkProtocol.Recipes(1, 0, 1,
                List.of(iron, ItemBlobs.encode(head("Mailbox", WOOD), registries)), one)), "another ingredient");
        assertNotEquals(mailbox, content(registries, new LinkProtocol.Recipes(1, 0, 1,
                List.of(planks, ItemBlobs.encode(head("Mailbox", WOOD).copyWithCount(2), registries)), one)),
                "another count");
        assertNotEquals(mailbox, content(registries, new LinkProtocol.Recipes(1, 0, 1,
                List.of(planks, ItemBlobs.encode(head("Mailbox", WOOD), registries)),
                List.of(recipe("hcm:other_block", 0, 1)))), "another recipe id");
    }

    @Test
    void theOrderRecipesComeInAndHowTheyAreCutIntoPartsDoNotCount() {
        RegistryAccess registries = GameStacks.registries();
        byte[] planks = ItemBlobs.encode(new ItemStack(Items.OAK_PLANKS), registries);
        byte[] iron = ItemBlobs.encode(new ItemStack(Items.IRON_INGOT), registries);
        byte[] mailbox = ItemBlobs.encode(head("Mailbox", WOOD), registries);
        byte[] computer = ItemBlobs.encode(head("Personal Computer", IRON), registries);

        int listed = content(registries, new LinkProtocol.Recipes(1, 0, 1, List.of(planks, iron, mailbox, computer),
                List.of(recipe("hcm:mailbox", 0, 2), recipe("hcm:computer", 1, 3))));
        int reversed = content(registries, new LinkProtocol.Recipes(2, 0, 1, List.of(computer, mailbox, iron, planks),
                List.of(recipe("hcm:computer", 2, 0), recipe("hcm:mailbox", 3, 1))));
        int inTwoParts = content(registries,
                new LinkProtocol.Recipes(3, 0, 2, List.of(iron, computer), List.of(recipe("hcm:computer", 0, 1))),
                new LinkProtocol.Recipes(3, 1, 2, List.of(planks, mailbox), List.of(recipe("hcm:mailbox", 0, 1))));
        assertEquals(listed, reversed, "a server walks its recipes in whatever order its map has them");
        assertEquals(listed, inTwoParts);

        int swapped = content(registries, new LinkProtocol.Recipes(1, 0, 1, List.of(planks, iron, mailbox, computer),
                List.of(recipe("hcm:mailbox", 1, 2), recipe("hcm:computer", 0, 3))));
        assertNotEquals(listed, swapped, "but which recipe takes which ingredient does");
    }

    @Test
    void noRecipesShowNothingAndUnreadableOnesAreComparedByTheirBytes() {
        RegistryAccess registries = GameStacks.registries();
        assertEquals(0, content(registries));
        assertEquals(0, content(registries, new LinkProtocol.Recipes(1, 0, 1, List.of(), List.of())),
                "an empty set is what JEI has when it has none");

        RecipeCache.forget();
        RecipeCache.Stored set = RecipeCache.accept(part(5, 0, 1, "a:b")); // its one stack is no stack at all
        assertNotEquals(0, RecipeCache.contentFingerprint(set, registries));
        assertEquals(RecipeCache.contentFingerprint(set, registries), RecipeCache.contentFingerprint(set, registries));
        assertEquals(set.fingerprint(), RecipeCache.contentFingerprint(set, null),
                "with no connection to read it against, its bytes are all there is");
    }
}
