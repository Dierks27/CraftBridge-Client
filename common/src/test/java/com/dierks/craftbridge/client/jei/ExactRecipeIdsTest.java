package com.dierks.craftbridge.client.jei;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * An exact copy must not share its id with the synced recipe it stands for: JEI treats two
 * holders with one id as one recipe and shows only the first, which is what emptied JEI in 0.5.0.
 */
class ExactRecipeIdsTest {

    private static ResourceKey<Recipe<?>> key(String id) {
        return ResourceKey.create(Registries.RECIPE, Identifier.parse(id));
    }

    @Test
    void anExactCopyHasItsOwnIdAndLeadsBackToTheServers() {
        ResourceKey<Recipe<?>> server = key("homecraftmanagement:food_brownie");
        ResourceKey<Recipe<?>> exact = ExactRecipeDisplays.exactId(server);
        assertNotEquals(server, exact);
        assertEquals("homecraftmanagement", exact.identifier().getNamespace());
        assertEquals(server, ExactRecipeDisplays.serverId(exact));
    }

    @Test
    void aRecipeThatIsNotAnExactCopyKeepsItsId() {
        ResourceKey<Recipe<?>> vanilla = key("minecraft:honey_block");
        assertEquals(vanilla, ExactRecipeDisplays.serverId(vanilla));
    }
}
