package com.dierks.craftbridge.client.fabric;

import com.dierks.craftbridge.client.worn.UnicornHorn;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.world.entity.EntityTypes;

/**
 * Puts {@link UnicornHorn} on Fabric API's rendering events. No mixin: Fabric API has an event
 * for adding a layer to a renderer, and one after the entities to draw have been gathered.
 */
final class UnicornHornFabric {

    private UnicornHornFabric() {
    }

    /** Register it, or switch it off when this Fabric API lacks something it needs. */
    static void register() {
        try {
            // Leaving out the server's horn first: without that, drawing one would make two.
            ClientTickEvents.END_CLIENT_TICK.register(client -> UnicornHorn.tick(client.level));
            LevelExtractionEvents.END_EXTRACTION.register(context ->
                    UnicornHorn.hideFrom(context.levelState().entityRenderStates));
            LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, layers, context) -> {
                if (type != EntityTypes.HORSE) {
                    return;
                }
                try {
                    layers.register(UnicornHorn.layer(renderer, context));
                } catch (Exception | LinkageError e) {
                    UnicornHorn.SWITCH.fail("adding it to the horse", e);
                }
            });
        } catch (Exception | LinkageError e) {
            UnicornHorn.SWITCH.fail("registering it", e);
        }
    }
}
