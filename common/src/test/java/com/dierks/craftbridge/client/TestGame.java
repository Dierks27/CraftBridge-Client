package com.dierks.craftbridge.client;

import net.minecraft.core.RegistryAccess;

/** Starts the game's registries for tests in other packages; see {@link GameStacks#registries()}. */
public final class TestGame {

    private TestGame() {
    }

    public static RegistryAccess registries() {
        return GameStacks.registries();
    }
}
