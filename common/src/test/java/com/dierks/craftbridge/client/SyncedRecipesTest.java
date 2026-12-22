package com.dierks.craftbridge.client;

import com.dierks.craftbridge.link.LinkProtocol;
import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a set of synced recipes shows, as against which objects it is made of: a server that
 * syncs the same recipes again must not look like one that synced others.
 *
 * <p>The recipes here are the game's own, read from the wire with the game's own codec, which
 * is how a sync makes them: every sync decodes a new set of objects, and a shaped recipe read
 * that way no longer has the pattern it was written from.
 */
class SyncedRecipesTest {

    private static final String WOOD = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Im1haWxib3gifX19";
    private static final String IRON = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6ImNvbXB1dGVyIn19fQ";

    /** A textured head as a plugin builds one: a profile with a random id and the texture. */
    private static ItemStack head(String name, String texture) {
        ItemStack stack = GameStacks.named(Items.PLAYER_HEAD, name);
        stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(new GameProfile(UUID.randomUUID(), "",
                new PropertyMap(ImmutableMultimap.of("textures", new Property("textures", texture))))));
        return stack;
    }

    /** One synced recipe: "this ingredient makes this result", shapeless or one by one shaped. */
    private record Made(String id, ItemStack ingredient, ItemStack result, boolean shaped) {

        Made(String id, ItemStack ingredient, ItemStack result) {
            this(id, ingredient, result, false);
        }
    }

    /** The recipes as a sync would decode them: new objects on every call. */
    private static List<RecipeHolder<?>> synced(RegistryAccess registries, Made... recipes) {
        List<RecipeHolder<?>> all = new ArrayList<>();
        for (Made made : recipes) {
            LinkProtocol.Recipes part = new LinkProtocol.Recipes(1, 0, 1,
                    List.of(ItemBlobs.encode(made.ingredient(), registries), ItemBlobs.encode(made.result(), registries)),
                    List.of(new LinkProtocol.RecipeDisplay(made.id(),
                            made.shaped() ? LinkProtocol.KIND_SHAPED : LinkProtocol.KIND_SHAPELESS,
                            made.shaped() ? 1 : 0, made.shaped() ? 1 : 0, List.of(List.of(0)), 1, 0, 0)));
            ExactRecipes.Built built = ExactRecipes.build(List.of(part), registries);
            assertEquals(1, built.crafting().size(), "the test's own recipe " + made.id() + " did not build");
            RecipeHolder<?> holder = built.crafting().get(0);
            all.add(new RecipeHolder<>(holder.id(), overTheWire(holder.value(), registries)));
        }
        return all;
    }

    /** A recipe written to the wire and read back, as a server's sync reaches the client. */
    private static Recipe<?> overTheWire(Recipe<?> recipe, RegistryAccess registries) {
        ByteBuf raw = Unpooled.buffer();
        try {
            Recipe.STREAM_CODEC.encode(new RegistryFriendlyByteBuf(raw, registries), recipe);
            return Recipe.STREAM_CODEC.decode(new RegistryFriendlyByteBuf(raw, registries));
        } finally {
            raw.release();
        }
    }

    private static int content(RegistryAccess registries, Made... recipes) {
        OptionalInt content = SyncedRecipes.contentFingerprint(synced(registries, recipes), registries);
        assertTrue(content.isPresent(), "what a crafting recipe of the game's own kind shows can be worked out");
        return content.getAsInt();
    }

    @Test
    void theSameRecipesSyncedAgainAreNewObjectsWithTheSameContent() {
        RegistryAccess registries = GameStacks.registries();
        Made[] recipes = {
                new Made("minecraft:stick_from_planks", new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.STICK, 4)),
                new Made("homecraftmanagement:brownie", new ItemStack(Items.COCOA_BEANS),
                        GameStacks.named(Items.COOKIE, "Brownie").copyWithCount(2)),
                new Made("homecraftmanagement:table", new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.CRAFTING_TABLE), true)};
        List<RecipeHolder<?>> first = synced(registries, recipes);
        List<RecipeHolder<?>> second = synced(registries, recipes);
        assertNotSame(first.get(0).value(), second.get(0).value(), "every sync is a new set of objects");
        assertNotEquals(first.get(0).value(), second.get(0).value(), "which do not compare as equal");
        assertSame(ShapelessRecipe.class, first.get(0).value().getClass(), "the game's own class, as a sync decodes it");
        assertSame(ShapedRecipe.class, first.get(2).value().getClass());

        int content = content(registries, recipes);
        assertNotEquals(0, content);
        assertEquals(content, content(registries, recipes), "but show the same");
    }

    @Test
    void aHeadBuiltAgainWithAnotherRandomIdIsTheSameRecipe() {
        RegistryAccess registries = GameStacks.registries();
        ItemStack planks = new ItemStack(Items.OAK_PLANKS);
        ItemStack before = head("Mailbox", WOOD);
        ItemStack after = head("Mailbox", WOOD); // the plugin reloaded and built its head again
        assertNotEquals(before.get(DataComponents.PROFILE), after.get(DataComponents.PROFILE),
                "the two heads differ in their profile's random id");
        assertEquals(content(registries, new Made("hcm:mailbox", planks, before)),
                content(registries, new Made("hcm:mailbox", planks, after)), "what JEI would draw does not");
    }

    @Test
    void anotherTextureNameIngredientCountIdOrKindIsAnotherRecipe() {
        RegistryAccess registries = GameStacks.registries();
        ItemStack planks = new ItemStack(Items.OAK_PLANKS);
        int mailbox = content(registries, new Made("hcm:block", planks, head("Mailbox", WOOD)));

        assertNotEquals(mailbox, content(registries, new Made("hcm:block", planks, head("Mailbox", IRON))),
                "another texture");
        assertNotEquals(mailbox, content(registries, new Made("hcm:block", planks, head("Letterbox", WOOD))),
                "another name");
        assertNotEquals(mailbox, content(registries, new Made("hcm:block", new ItemStack(Items.IRON_INGOT),
                head("Mailbox", WOOD))), "another ingredient");
        assertNotEquals(mailbox, content(registries, new Made("hcm:block", planks,
                head("Mailbox", WOOD).copyWithCount(2))), "another count");
        assertNotEquals(mailbox, content(registries, new Made("hcm:other_block", planks, head("Mailbox", WOOD))),
                "another recipe id");
        assertNotEquals(mailbox, content(registries, new Made("hcm:block", planks, head("Mailbox", WOOD), true)),
                "another kind of recipe");
        assertNotEquals(mailbox, content(registries, new Made("hcm:block", planks, head("Mailbox", WOOD)),
                new Made("hcm:second", planks, new ItemStack(Items.STICK))), "one recipe more");
    }

    @Test
    void theOrderTheRecipesComeInDoesNotCountButWhichMakesWhatDoes() {
        RegistryAccess registries = GameStacks.registries();
        ItemStack planks = new ItemStack(Items.OAK_PLANKS);
        ItemStack iron = new ItemStack(Items.IRON_INGOT);
        Made mailbox = new Made("hcm:mailbox", planks, head("Mailbox", WOOD));
        Made computer = new Made("hcm:computer", iron, head("Personal Computer", IRON));

        List<RecipeHolder<?>> listed = synced(registries, mailbox, computer);
        List<RecipeHolder<?>> reversed = new ArrayList<>(synced(registries, mailbox, computer));
        Collections.reverse(reversed);
        assertEquals(SyncedRecipes.contentFingerprint(listed, registries),
                SyncedRecipes.contentFingerprint(reversed, registries));

        assertNotEquals(content(registries, mailbox, computer), content(registries,
                new Made("hcm:mailbox", iron, head("Mailbox", WOOD)),
                new Made("hcm:computer", planks, head("Personal Computer", IRON))),
                "two recipes that swapped an ingredient are not the two they were");
    }

    /** A furnace recipe as a sync would decode it: this ingredient cooks into a brownie. */
    private static RecipeHolder<?> smelting(RegistryAccess registries, ItemStack ingredient, int cookTime,
                                            int experienceMillis) {
        LinkProtocol.Recipes part = new LinkProtocol.Recipes(1, 0, 1,
                List.of(ItemBlobs.encode(ingredient, registries),
                        ItemBlobs.encode(GameStacks.named(Items.COOKIE, "Brownie"), registries)),
                List.of(new LinkProtocol.RecipeDisplay("hcm:baked_brownie", LinkProtocol.KIND_SMELTING, 0, 0,
                        List.of(List.of(0)), 1, cookTime, experienceMillis)));
        ExactRecipes.Built built = ExactRecipes.build(List.of(part), registries);
        assertEquals(1, built.smelting().size(), "the test's own furnace recipe did not build");
        RecipeHolder<?> holder = built.smelting().get(0);
        Recipe<?> decoded = overTheWire(holder.value(), registries);
        assertSame(SmeltingRecipe.class, decoded.getClass(), "the game's own class, as a sync decodes it");
        return new RecipeHolder<>(holder.id(), decoded);
    }

    @Test
    void aCookingRecipeIsToldByItsInputItsTimeAndItsExperience() {
        RegistryAccess registries = GameStacks.registries();
        ItemStack batter = new ItemStack(Items.WHEAT);
        OptionalInt baked = SyncedRecipes.contentFingerprint(List.of(smelting(registries, batter, 200, 350)), registries);
        assertTrue(baked.isPresent());
        assertEquals(baked, SyncedRecipes.contentFingerprint(List.of(smelting(registries, batter, 200, 350)), registries),
                "the same recipe synced again");
        assertNotEquals(baked, SyncedRecipes.contentFingerprint(List.of(smelting(registries, batter, 100, 350)), registries),
                "another cooking time");
        assertNotEquals(baked, SyncedRecipes.contentFingerprint(List.of(smelting(registries, batter, 200, 700)), registries),
                "another experience");
        assertNotEquals(baked, SyncedRecipes.contentFingerprint(
                List.of(smelting(registries, new ItemStack(Items.COCOA_BEANS), 200, 350)), registries), "another input");
    }

    @Test
    void aRecipeThatDisplaysNothingIsComparedByItsBytes() {
        RegistryAccess registries = GameStacks.registries();
        // As the game's special recipes do (a firework star): no display to compare.
        OptionalInt planks = SyncedRecipes.contentFingerprint(List.of(silent("a:first", Items.OAK_PLANKS)), registries);
        assertTrue(planks.isPresent());
        assertEquals(planks, SyncedRecipes.contentFingerprint(List.of(silent("a:first", Items.OAK_PLANKS)), registries),
                "the same recipe as another object");
        assertNotEquals(planks, SyncedRecipes.contentFingerprint(List.of(silent("a:first", Items.IRON_INGOT)), registries),
                "another ingredient is other bytes");
        assertNotEquals(planks, SyncedRecipes.contentFingerprint(List.of(silent("a:second", Items.OAK_PLANKS)), registries),
                "another id");
    }

    /** "This item makes a stick", displaying nothing. */
    private static RecipeHolder<?> silent(String id, Item ingredient) {
        ResourceKey<Recipe<?>> key = ResourceKey.create(Registries.RECIPE, Identifier.parse(id));
        Recipe<?> recipe = new ExactRecipes.Shapeless(ItemStackTemplate.fromNonEmptyStack(new ItemStack(Items.STICK)),
                List.of(Ingredient.of(Stream.of(ingredient))), List.of());
        assertTrue(recipe.display().isEmpty());
        return new RecipeHolder<>(key, recipe);
    }

    @Test
    void noRecipesIsZeroAndWithoutRegistriesNothingIsConcluded() {
        RegistryAccess registries = GameStacks.registries();
        assertEquals(OptionalInt.of(0), SyncedRecipes.contentFingerprint(List.of(), registries));
        assertEquals(OptionalInt.of(0), SyncedRecipes.contentFingerprint(List.of(), null));
        assertEquals(OptionalInt.empty(), SyncedRecipes.contentFingerprint(
                synced(registries, new Made("a:b", new ItemStack(Items.STICK), new ItemStack(Items.STICK))), null));
    }
}
