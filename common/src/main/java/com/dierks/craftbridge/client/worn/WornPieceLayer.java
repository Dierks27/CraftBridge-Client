package com.dierks.craftbridge.client.worn;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.Function;

/**
 * Draws a {@link WornPiece} on the entities that wear what it goes with, fixed to the model's
 * own part, so it moves with every animation the client gives that part.
 *
 * <p>Whatever goes wrong in here ends here: the piece is switched off and the entity, its other
 * layers and the caller's pose stack are as they were.
 */
public final class WornPieceLayer<S extends LivingEntityRenderState, M extends EntityModel<? super S>>
        extends RenderLayer<S, M> {

    /** An item model no pack has: what it resolves to is the game's own "missing" model. */
    private static final Identifier NO_MODEL = Identifier.parse("craftbridge_client:no_such_model");

    private final WornPiece piece;
    private final Function<? super S, ItemStack> worn;
    private final ItemModelResolver models;
    private final boolean inPack;
    private final WornPieceSwitch pieceSwitch;
    private ItemStack drawn;

    /**
     * @param worn   the item to look at on an entity: the slot the piece goes with
     * @param inPack whether the loaded resource packs define the piece's item model
     */
    public WornPieceLayer(RenderLayerParent<S, M> renderer, WornPiece piece, Function<? super S, ItemStack> worn,
                          ItemModelResolver models, boolean inPack, WornPieceSwitch pieceSwitch) {
        super(renderer);
        this.piece = piece;
        this.worn = worn;
        this.models = models;
        this.inPack = inPack;
        this.pieceSwitch = pieceSwitch;
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state,
                       float yRot, float xRot) {
        if (!inPack || !pieceSwitch.isOn()) {
            return;
        }
        try {
            draw(poseStack, collector, lightCoords, state);
        } catch (Exception | LinkageError e) {
            pieceSwitch.fail("drawing it", e);
        }
    }

    private void draw(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state) {
        if (state.isInvisible || !piece.goesWith(worn.apply(state)) || !modelLoaded()) {
            return;
        }
        // A pose stack of our own: whatever happens below, the renderer's is not left half pushed.
        PoseStack pose = new PoseStack();
        pose.last().set(poseStack.last());
        if (!piece.place(getParentModel().root(), state.isBaby, pose)) {
            return;
        }
        // A new render state each time, as the game makes for every entity: what is submitted is
        // drawn later and still refers to it.
        ItemStackRenderState item = new ItemStackRenderState();
        models.updateForTopItem(item, stack(), ItemDisplayContext.NONE, Minecraft.getInstance().level, null, 0);
        if (item.isEmpty()) {
            return;
        }
        item.submit(pose, collector, lightCoords, LivingEntityRenderer.getOverlayCoords(state, 0.0F),
                state.outlineColor);
        pieceSwitch.drew();
    }

    /** Whether the model was read and baked, and would not be drawn as the purple "missing" cube. */
    private boolean modelLoaded() {
        ModelManager manager = Minecraft.getInstance().getModelManager();
        return manager.getItemModel(piece.itemModel()) != manager.getItemModel(NO_MODEL);
    }

    /** Any item will do, the model is what is drawn. Made on first use: items have no components before a world. */
    private ItemStack stack() {
        if (drawn == null) {
            ItemStack made = new ItemStack(Items.GOLD_NUGGET);
            made.set(DataComponents.ITEM_MODEL, piece.itemModel());
            drawn = made;
        }
        return drawn;
    }
}
