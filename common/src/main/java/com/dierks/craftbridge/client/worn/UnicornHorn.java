package com.dierks.craftbridge.client.worn;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.EquineRenderState;
import net.minecraft.client.renderer.entity.state.ItemDisplayEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.Horse;

import java.util.ArrayList;
import java.util.List;

/**
 * HomeCraftManagement's unicorn: a horse whose body armour carries the equipment asset
 * {@code hcm:unicorn}. The server shows its horn as an item display that rides along, which
 * cannot follow the head: walking, eating, rearing and looking about are the client's own
 * animations. So the horn is drawn here as part of the head, and the server's display of it is
 * not drawn.
 *
 * <p>Everything is told from what the client has anyway; the server does not know. Where the
 * server's pack is not loaded nothing changes: there is no model to draw, and the display such a
 * player is shown (an end rod) is not one this class touches.
 *
 * <p>Only called on the render thread, like all of the game's rendering.
 */
public final class UnicornHorn {

    /**
     * The adult fit is where the server's display ends up on a standing horse, worked back
     * through the horse's model: 1.44375 (the saddle) + 0.64 up and 1.1 forward, 0.55 in size and
     * tilted 30 degrees forward. The head is drawn at 1.1 and pitched the same 30 degrees, so on
     * the head that is half size, straight up from the middle of the forehead. A foal's head has
     * its own shape, and gets a smaller horn in the same place on it.
     */
    public static final WornPiece PIECE = new WornPiece("the unicorn's horn",
            Identifier.parse("hcm:unicorn"), Identifier.parse("hcm:unicorn_horn"), List.of("head_parts"),
            new WornPiece.Fit(0.0F, -10.91F, 1.68F, 0.5F),
            new WornPiece.Fit(0.0F, -9.9F, -1.0F, 0.3F));

    public static final WornPieceSwitch SWITCH = new WornPieceSwitch(PIECE.name());

    /**
     * How near a unicorn a horn display that rides nothing counts as its horn (blocks, from the
     * horse's own box): the server lets go of it for a moment when it moves the horse.
     */
    private static final double BESIDE = 1.0;

    /** The displays to leave out, as of the last tick ({@link #tick}). */
    private static List<Display.ItemDisplay> replaced = List.of();

    private UnicornHorn() {
    }

    /** The layer for the horse's renderer; call it each time the renderers are made. */
    @SuppressWarnings("unchecked")
    public static WornPieceLayer<EquineRenderState, EntityModel<EquineRenderState>> layer(
            RenderLayerParent<?, ?> horseRenderer, EntityRendererProvider.Context context) {
        SWITCH.renderersMade();
        Identifier definition = PIECE.itemModel().withPath(path -> "items/" + path + ".json");
        return new WornPieceLayer<>((RenderLayerParent<EquineRenderState, EntityModel<EquineRenderState>>) horseRenderer,
                PIECE, state -> state.bodyArmorItem, context.getItemModelResolver(),
                context.getResourceManager().getResource(definition).isPresent(), SWITCH);
    }

    /** Whether {@code display} is the server's horn of a unicorn, whose horn this client draws itself. */
    public static boolean replaces(Display.ItemDisplay display) {
        Display.ItemDisplay.ItemRenderState shown = display.itemRenderState();
        if (shown == null || !PIECE.isShownBy(shown.itemStack())) {
            return false;
        }
        Entity vehicle = display.getVehicle();
        if (vehicle != null) {
            return isUnicorn(vehicle);
        }
        return !display.level().getEntitiesOfClass(Horse.class, display.getBoundingBox().inflate(BESIDE),
                UnicornHorn::isUnicorn).isEmpty();
    }

    private static boolean isUnicorn(Entity entity) {
        return entity instanceof Horse horse && PIECE.goesWith(horse.getBodyArmorItem());
    }

    /** Leave {@code display} out of the picture being made, if it is one this client replaces. */
    public static void hide(Display.ItemDisplay display, ItemDisplayEntityRenderState state) {
        if (!SWITCH.replacesDisplays()) {
            return;
        }
        try {
            if (replaces(display)) {
                state.item.clear();
            }
        } catch (Exception | LinkageError e) {
            SWITCH.fail("finding the server's own", e);
        }
    }

    /**
     * For a loader without a hook on each entity's render state ({@link #hide}): look for the
     * displays once a tick, and take them out of each picture with {@link #hideFrom}.
     *
     * @param level the world, or null between worlds
     */
    public static void tick(ClientLevel level) {
        if (level == null || !SWITCH.replacesDisplays()) {
            replaced = List.of();
            return;
        }
        try {
            List<Display.ItemDisplay> found = new ArrayList<>();
            for (Entity entity : level.entitiesForRendering()) {
                if (entity instanceof Display.ItemDisplay display && replaces(display)) {
                    found.add(display);
                }
            }
            replaced = found;
        } catch (Exception | LinkageError e) {
            replaced = List.of();
            SWITCH.fail("finding the server's own", e);
        }
    }

    /** Leave the displays {@link #tick} found out of {@code picture}, the entities about to be drawn. */
    public static void hideFrom(List<EntityRenderState> picture) {
        if (replaced.isEmpty() || !SWITCH.replacesDisplays()) {
            return;
        }
        try {
            for (EntityRenderState drawn : picture) {
                if (drawn instanceof ItemDisplayEntityRenderState state && isReplaced(state)) {
                    state.item.clear();
                }
            }
        } catch (Exception | LinkageError e) {
            SWITCH.fail("leaving out the server's own", e);
        }
    }

    /** A picture's entry does not name its entity, but it holds the entity's own render state object. */
    private static boolean isReplaced(ItemDisplayEntityRenderState state) {
        if (state.renderState == null) {
            return false;
        }
        for (Display.ItemDisplay display : replaced) {
            if (display.renderState() == state.renderState) {
                return true;
            }
        }
        return false;
    }
}
