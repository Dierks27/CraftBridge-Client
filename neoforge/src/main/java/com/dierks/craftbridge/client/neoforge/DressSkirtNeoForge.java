package com.dierks.craftbridge.client.neoforge;

import com.dierks.craftbridge.client.worn.DressSkirt;
import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.PlayerModelType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.renderstate.RegisterRenderStateModifiersEvent;

/** Puts {@link DressSkirt} on NeoForge's own events, as {@link UnicornHornNeoForge} does the horn. */
final class DressSkirtNeoForge {

    private DressSkirtNeoForge() {
    }

    /** Register it, or switch it off when this NeoForge lacks something it needs. */
    static void register(IEventBus modBus) {
        try {
            modBus.addListener(DressSkirtNeoForge::onRenderStateModifiers);
            modBus.addListener(DressSkirtNeoForge::onAddLayers);
        } catch (Exception | LinkageError e) {
            DressSkirt.SWITCH.fail("registering them", e);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void onRenderStateModifiers(RegisterRenderStateModifiersEvent event) {
        try {
            event.<Avatar, AvatarRenderState>registerEntityModifier((Class) AvatarRenderer.class,
                    (player, state) -> DressSkirt.makeRoom(state));
        } catch (Exception | LinkageError e) {
            DressSkirt.SWITCH.fail("making room for them", e);
        }
    }

    private static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        try {
            for (PlayerModelType skin : event.getSkins()) {
                AvatarRenderer<AbstractClientPlayer> players = event.getPlayerRenderer(skin);
                AvatarRenderer<ClientMannequin> mannequins = event.getMannequinRenderer(skin);
                add(players, event.getContext());
                add(mannequins, event.getContext());
            }
        } catch (Exception | LinkageError e) {
            DressSkirt.SWITCH.fail("adding them to the player", e);
        }
    }

    private static void add(AvatarRenderer<?> renderer, EntityRendererProvider.Context context) {
        if (renderer != null) {
            renderer.addLayer(DressSkirt.layer(renderer, context.getItemModelResolver()));
        }
    }
}
