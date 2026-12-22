package com.dierks.craftbridge.client.worn;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * HomeCraftManagement's princess dresses, with a real skirt. The server can only paint a dress on
 * the shape of armour, which makes the skirt a pair of trousers; where the pack also has a skirt
 * for the dress, it is drawn here, hung from the waist of the player's own model.
 *
 * <p><b>Which skirt.</b> A dress is worn armour with the equipment asset {@code hcm:dress_<name>},
 * or {@code hcm:dress_<name>__<wings>} for one worn with wings; its skirt is the pack's item model
 * {@code hcm:skirt_<name>}, or {@code hcm:skirt_<name>_seated} on somebody sitting, with the
 * waistband {@code hcm:skirt_<name>_waist} where the pack has one. The chest is looked at first, then the legs, so real leggings under a dress show below its skirt, and a real
 * chestplate over one keeps the skirt. A pack without skirts, or without one for this dress, draws
 * nothing.
 *
 * <p>The layer is drawn on players and mannequins alike, and on the figure in the inventory. The
 * game draws no layers in first person, on spectators, and this one none on the invisible.
 *
 * <p>Only called on the render thread, like all of the game's rendering.
 */
public final class DressSkirt {

    public static final WornPieceSwitch SWITCH = new WornPieceSwitch("the dresses' skirts");

    private static final String NAMESPACE = "hcm";
    private static final String DRESS = "dress_";
    private static final String SKIRT = "skirt_";
    private static final String WITH_WINGS = "__";
    private static final String SEATED = "_seated";
    private static final String BAND = "_waist";

    /** How far from the back a pair of wings stands over a skirt, and how far it is spread (radians). */
    private static final float WINGS_OUT = 0.5F;
    private static final float WINGS_SPREAD = -1.0F;
    /** The least a player's own cape hangs away from the back over a skirt (degrees, over the game's 6). */
    private static final float CAPE_OUT = 16.0F;

    /**
     * The skirts drawn since the renderers were last made. Only for these is room made: a dress
     * whose skirt is not in the pack is worn as the game draws it.
     */
    private static final Set<Identifier> DRAWN = new HashSet<>();

    private DressSkirt() {
    }

    // ---- which skirt --------------------------------------------------------------------------

    /** The skirt of the dress somebody wears, as an item model's name, or null. */
    static Identifier skirt(ItemStack chest, ItemStack legs) {
        Identifier skirt = skirtOf(asset(chest));
        return skirt != null ? skirt : skirtOf(asset(legs));
    }

    /** The skirt that goes with an equipment asset, or null when it is no dress. */
    static Identifier skirtOf(Identifier asset) {
        if (asset == null || !asset.getNamespace().equals(NAMESPACE) || !asset.getPath().startsWith(DRESS)) {
            return null;
        }
        String dress = asset.getPath().substring(DRESS.length());
        int wings = dress.indexOf(WITH_WINGS);
        String name = wings < 0 ? dress : dress.substring(0, wings);
        return name.isEmpty() ? null : asset.withPath(SKIRT + name);
    }

    private static boolean hasWings(ItemStack chest) {
        Identifier asset = asset(chest);
        return asset != null && asset.getPath().contains(WITH_WINGS);
    }

    private static Identifier asset(ItemStack worn) {
        if (worn == null || worn.isEmpty()) {
            return null;
        }
        Equippable equippable = worn.get(DataComponents.EQUIPPABLE);
        return equippable == null ? null : equippable.assetId().map(asset -> asset.identifier()).orElse(null);
    }

    // ---- how its wearer moves -----------------------------------------------------------------

    /**
     * Make room for the skirt in {@code picture}, the entities about to be drawn: call it once for
     * every picture, before anything of it is drawn.
     */
    public static void makeRoom(List<EntityRenderState> picture) {
        if (!SWITCH.isOn() || DRAWN.isEmpty()) {
            return;
        }
        for (EntityRenderState drawn : picture) {
            if (drawn instanceof AvatarRenderState state) {
                makeRoom(state);
            }
        }
    }

    /**
     * Let {@code state} move as somebody in a skirt does, as long as its skirt is being drawn: in
     * smaller steps, with the Wardrobe's wings spread over the skirt instead of hanging through it
     * and hiding it, and a cape held out as well.
     * Only this picture of the player changes, never the player.
     */
    public static void makeRoom(AvatarRenderState state) {
        if (!SWITCH.isOn() || DRAWN.isEmpty() || state.isInvisible) {
            return;
        }
        try {
            Identifier skirt = skirt(state.chestEquipment, state.legsEquipment);
            if (skirt == null || !DRAWN.contains(skirt)) {
                return;
            }
            state.walkAnimationSpeed *= SkirtPose.STEP;
            if (state.isFallFlying || state.swimAmount > 0.0F) {
                return;
            }
            if (hasWings(state.chestEquipment)) {
                state.elytraRotX = Math.max(state.elytraRotX, WINGS_OUT);
                state.elytraRotZ = Math.min(state.elytraRotZ, WINGS_SPREAD);
            }
            state.capeFlap = Math.max(state.capeFlap, CAPE_OUT - state.capeLean / 2.0F);
        } catch (Exception | LinkageError e) {
            SWITCH.fail("making room for it", e);
        }
    }

    /** {@code skirt} was drawn with the renderers and the resource pack as they are now. */
    static void drew(Identifier skirt) {
        DRAWN.add(skirt);
        SWITCH.drew();
    }

    // ---- drawing it ---------------------------------------------------------------------------

    /** The layer for a renderer of players or mannequins; call it each time the renderers are made. */
    @SuppressWarnings("unchecked")
    public static RenderLayer<AvatarRenderState, PlayerModel> layer(RenderLayerParent<?, ?> playerRenderer,
                                                                    ItemModelResolver models) {
        SWITCH.renderersMade();
        DRAWN.clear();
        return new Layer((RenderLayerParent<AvatarRenderState, PlayerModel>) playerRenderer, models, SWITCH);
    }

    /**
     * Draws the skirt. Whatever goes wrong in here ends here: skirts are switched off and the
     * player, the other layers and the caller's pose stack are as they were.
     */
    static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {

        /** An item model no pack has: what it resolves to is the game's own "missing" model. */
        private static final Identifier NO_MODEL = Identifier.parse("craftbridge_client:no_such_model");

        private final ItemModelResolver models;
        private final WornPieceSwitch skirts;
        /** The item drawn for each model. Made on first use: items have no components before a world. */
        private final Map<Identifier, ItemStack> drawn = new HashMap<>();

        Layer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer, ItemModelResolver models,
              WornPieceSwitch skirts) {
            super(renderer);
            this.models = models;
            this.skirts = skirts;
        }

        @Override
        public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords,
                           AvatarRenderState state, float yRot, float xRot) {
            if (!skirts.isOn() || state.isInvisible) {
                return;
            }
            try {
                draw(poseStack, collector, lightCoords, state);
            } catch (Exception | LinkageError e) {
                skirts.fail("drawing one", e);
            }
        }

        private void draw(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords,
                          AvatarRenderState state) {
            Identifier skirt = skirt(state.chestEquipment, state.legsEquipment);
            if (skirt == null) {
                return;
            }
            PlayerModel player = getParentModel();
            SkirtPose hang = SkirtPose.of(player, state, state.isPassenger && inBoat(state));
            Identifier model = hang.seated() ? skirt.withSuffix(SEATED) : skirt;
            if (!inPack(model) || !body(player)) {
                return;
            }
            Identifier band = skirt.withSuffix(BAND);
            submit(model, hang.onBody(), player, poseStack, collector, lightCoords, state);
            if (inPack(band)) {
                submit(band, SkirtPose.bandOnBody(), player, poseStack, collector, lightCoords, state);
            }
            drew(skirt);
        }

        /** Hand the game one model to draw, {@code onBody} from the body part of {@code player}. */
        private void submit(Identifier model, Matrix4f onBody, PlayerModel player, PoseStack poseStack,
                            SubmitNodeCollector collector, int lightCoords, AvatarRenderState state) {
            // A new render state each time, as the game makes for every entity: what is submitted is
            // drawn later and still refers to it.
            ItemStackRenderState item = new ItemStackRenderState();
            models.updateForTopItem(item, drawn.computeIfAbsent(model, Layer::item), ItemDisplayContext.NONE,
                    Minecraft.getInstance().level, null, 0);
            if (!item.isEmpty()) {
                item.submit(place(player, onBody, poseStack), collector, lightCoords,
                        LivingEntityRenderer.getOverlayCoords(state, 0.0F), state.outlineColor);
            }
        }

        /** Whether the player's body, which the skirt hangs from, is drawn at all. */
        static boolean body(PlayerModel player) {
            return player.root().visible && player.body.visible;
        }

        /** From where {@code poseStack} has the player's model to a model {@code onBody} from its body part. */
        static PoseStack place(PlayerModel player, Matrix4f onBody, PoseStack poseStack) {
            // A pose stack of our own: whatever happens, the renderer's is not left half pushed.
            PoseStack pose = new PoseStack();
            pose.last().set(poseStack.last());
            player.root().translateAndRotate(pose);
            player.body.translateAndRotate(pose);
            pose.mulPose(onBody);
            return pose;
        }

        private static boolean inBoat(AvatarRenderState state) {
            ClientLevel level = Minecraft.getInstance().level;
            Entity player = level == null ? null : level.getEntity(state.id);
            return player != null && player.getVehicle() instanceof AbstractBoat;
        }

        /** Whether the pack has the model and it was baked, and would not be drawn as the purple "missing" cube. */
        private static boolean inPack(Identifier model) {
            ModelManager manager = Minecraft.getInstance().getModelManager();
            return manager.getItemModel(model) != manager.getItemModel(NO_MODEL);
        }

        /** Any item will do, the model is what is drawn. */
        private static ItemStack item(Identifier model) {
            ItemStack made = new ItemStack(Items.PAPER);
            made.set(DataComponents.ITEM_MODEL, model);
            return made;
        }
    }
}
