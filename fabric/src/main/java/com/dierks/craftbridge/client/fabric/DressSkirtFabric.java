package com.dierks.craftbridge.client.fabric;

import com.dierks.craftbridge.client.worn.DressSkirt;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

/** Puts {@link DressSkirt} on Fabric API's rendering events, as {@link UnicornHornFabric} does the horn. */
final class DressSkirtFabric {

    private DressSkirtFabric() {
    }

    /** Register it, or switch it off when this Fabric API lacks something it needs. */
    static void register() {
        try {
            LevelExtractionEvents.END_EXTRACTION.register(context -> {
                try {
                    DressSkirt.makeRoom(context.levelState().entityRenderStates);
                } catch (Exception | LinkageError e) {
                    DressSkirt.SWITCH.fail("making room for them", e);
                }
            });
            LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, layers, context) -> {
                // Players and mannequins, whichever type Fabric API calls them by.
                if (!(renderer instanceof AvatarRenderer<?>)) {
                    return;
                }
                try {
                    layers.register(DressSkirt.layer(renderer, context.getItemModelResolver()));
                } catch (Exception | LinkageError e) {
                    DressSkirt.SWITCH.fail("adding them to the player", e);
                }
            });
        } catch (Exception | LinkageError e) {
            DressSkirt.SWITCH.fail("registering them", e);
        }
    }
}
