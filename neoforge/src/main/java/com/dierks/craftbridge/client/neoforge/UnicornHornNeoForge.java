package com.dierks.craftbridge.client.neoforge;

import com.dierks.craftbridge.client.worn.UnicornHorn;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EquineRenderState;
import net.minecraft.client.renderer.entity.state.ItemDisplayEntityRenderState;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.renderstate.RegisterRenderStateModifiersEvent;

/** Puts {@link UnicornHorn} on NeoForge's own events for renderer layers and entity render states. */
final class UnicornHornNeoForge {

    private UnicornHornNeoForge() {
    }

    /** Register it, or switch it off when this NeoForge lacks something it needs. */
    static void register(IEventBus modBus) {
        try {
            modBus.addListener(UnicornHornNeoForge::onRenderStateModifiers);
            modBus.addListener(UnicornHornNeoForge::onAddLayers);
        } catch (Exception | LinkageError e) {
            UnicornHorn.SWITCH.fail("registering it", e);
        }
    }

    private static void onRenderStateModifiers(RegisterRenderStateModifiersEvent event) {
        try {
            event.<Display.ItemDisplay, ItemDisplayEntityRenderState>registerEntityModifier(
                    DisplayRenderer.ItemDisplayRenderer.class, UnicornHorn::hide);
        } catch (Exception | LinkageError e) {
            UnicornHorn.SWITCH.fail("finding the server's own", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        try {
            Object renderer = event.<Horse, LivingEntityRenderer<Horse, ?, ?>>getRenderer(EntityTypes.HORSE);
            if (renderer != null) {
                var horse = (LivingEntityRenderer<Horse, EquineRenderState, EntityModel<EquineRenderState>>) renderer;
                horse.addLayer(UnicornHorn.layer(horse, event.getContext()));
            }
        } catch (Exception | LinkageError e) {
            UnicornHorn.SWITCH.fail("adding it to the horse", e);
        }
    }
}
