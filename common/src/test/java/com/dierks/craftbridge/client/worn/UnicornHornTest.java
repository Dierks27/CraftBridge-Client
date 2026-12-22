package com.dierks.craftbridge.client.worn;

import com.dierks.craftbridge.client.TestGame;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.animal.equine.BabyHorseModel;
import net.minecraft.client.model.animal.equine.HorseModel;
import net.minecraft.client.model.geom.LayerDefinitions;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EquineRenderState;
import net.minecraft.client.renderer.entity.state.HorseRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What counts as a unicorn and as its horn, and where the horn goes on the game's own horse models. */
class UnicornHornTest {

    // HomeCraftManagement's numbers: where its horn display stands and how it is turned.
    private static final float SADDLE = 1.44375F; // the horse's passenger attachment, in blocks
    private static final float HORN_UP = 0.64F;
    private static final float HORN_FORWARD = 1.1F;
    private static final float HORN_SIZE = 0.55F;
    private static final float HORN_TILT = (float) Math.toRadians(30);

    /** The horn's tip in its model: 13.6 sixteenths over the model's middle. */
    private static final Vector3f TIP = new Vector3f(0.0F, 13.6F / 16.0F, 0.0F);
    /** Its foot, 0.6 sixteenths below. */
    private static final Vector3f FOOT = new Vector3f(0.0F, -0.6F / 16.0F, 0.0F);

    @BeforeAll
    static void game() {
        TestGame.registries();
    }

    // ---- recognising --------------------------------------------------------------------------

    @Test
    void theCoatMakesAUnicorn() {
        assertTrue(UnicornHorn.PIECE.goesWith(armour(Items.LEATHER_HORSE_ARMOR, "hcm:unicorn")));
        assertTrue(UnicornHorn.PIECE.goesWith(armour(Items.IRON_HORSE_ARMOR, "hcm:unicorn")), "whatever it is made of");
    }

    @Test
    void otherHorsesAreNotUnicorns() {
        assertFalse(UnicornHorn.PIECE.goesWith(ItemStack.EMPTY));
        assertFalse(UnicornHorn.PIECE.goesWith(null));
        assertFalse(UnicornHorn.PIECE.goesWith(new ItemStack(Items.LEATHER_HORSE_ARMOR)));
        assertFalse(UnicornHorn.PIECE.goesWith(new ItemStack(Items.GOLD_NUGGET)));
        assertFalse(UnicornHorn.PIECE.goesWith(armour(Items.LEATHER_HORSE_ARMOR, "minecraft:unicorn")));
        assertFalse(UnicornHorn.PIECE.goesWith(armour(Items.LEATHER_HORSE_ARMOR, "hcm:unicorn_horn")));
        ItemStack noAsset = new ItemStack(Items.LEATHER_HORSE_ARMOR);
        noAsset.set(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.BODY).build());
        assertFalse(UnicornHorn.PIECE.goesWith(noAsset));
    }

    @Test
    void onlyThePacksHornIsReplaced() {
        assertTrue(UnicornHorn.PIECE.isShownBy(modelled("hcm:unicorn_horn")));
        assertFalse(UnicornHorn.PIECE.isShownBy(new ItemStack(Items.END_ROD)), "the horn of a player without the pack");
        assertFalse(UnicornHorn.PIECE.isShownBy(new ItemStack(Items.GOLD_NUGGET)));
        assertFalse(UnicornHorn.PIECE.isShownBy(modelled("hcm:unicorn_call")));
        assertFalse(UnicornHorn.PIECE.isShownBy(ItemStack.EMPTY));
        assertFalse(UnicornHorn.PIECE.isShownBy(null));
    }

    // ---- where it goes ------------------------------------------------------------------------

    @Test
    void onAStandingHorseItIsWhereTheServerPutsIt() {
        for (float yaw : new float[]{0.0F, 90.0F, -137.0F}) {
            Matrix4f server = new Matrix4f()
                    .translate(0.0F, SADDLE, 0.0F)
                    .rotateY((float) Math.toRadians(-yaw))
                    .translate(0.0F, HORN_UP, HORN_FORWARD)
                    .rotateX(HORN_TILT)
                    .scale(HORN_SIZE)
                    .rotateY((float) Math.PI); // the item display renderer's own half turn
            Matrix4f client = horn(new HorseRenderState(), yaw);
            for (Vector3f point : List.of(new Vector3f(), TIP, FOOT, new Vector3f(0.1F, 0.0F, 0.0F),
                    new Vector3f(0.0F, 0.0F, 0.1F))) {
                near(server.transformPosition(new Vector3f(point)), client.transformPosition(new Vector3f(point)), 0.005F);
            }
        }
    }

    @Test
    void itPointsForwardAndUp() {
        Matrix4f horn = horn(new HorseRenderState(), 0.0F);
        Vector3f foot = horn.transformPosition(new Vector3f(FOOT));
        Vector3f tip = horn.transformPosition(new Vector3f(TIP));
        assertTrue(tip.y > foot.y + 0.3F, "up");
        assertTrue(tip.z > foot.z + 0.15F, "forward (a horse at yaw 0 looks along +z)");
        assertEquals(0.0F, tip.x, 1.0E-4F);
    }

    @Test
    void itStaysOnTheForeheadHoweverTheHeadMoves() {
        HorseRenderState walking = new HorseRenderState();
        walking.walkAnimationSpeed = 1.0F;
        walking.walkAnimationPos = 4.0F;
        HorseRenderState looking = new HorseRenderState();
        looking.yRot = 20.0F;
        looking.xRot = -25.0F;
        HorseRenderState eating = new HorseRenderState();
        eating.eatAnimation = 1.0F;
        HorseRenderState rearing = new HorseRenderState();
        rearing.standAnimation = 1.0F;
        HorseRenderState foal = new HorseRenderState();
        foal.isBaby = true;
        HorseRenderState foalEating = new HorseRenderState();
        foalEating.isBaby = true;
        foalEating.eatAnimation = 1.0F;

        for (HorseRenderState state : List.of(new HorseRenderState(), walking, looking, eating, rearing, foal,
                foalEating)) {
            // Seen from the skull, the horn never moves: its foot is in the skull, under its top
            // and between its sides, and its tip is well over it.
            EntityModel<EquineRenderState> model = model(state);
            Box skull = skull(model, state);
            Matrix4f horn = horn(state, 0.0F);
            Vector3f foot = skull.space.transformPosition(horn.transformPosition(new Vector3f(FOOT)));
            Vector3f tip = skull.space.transformPosition(horn.transformPosition(new Vector3f(TIP)));
            String where = "foot " + foot + ", tip " + tip + ", skull " + skull;
            assertTrue(foot.y > skull.cube.minY && foot.y < skull.cube.minY + 1.0F, where);
            assertTrue(foot.z > skull.cube.minZ + 2.0F && foot.z < skull.cube.maxZ - 2.0F, where);
            assertEquals(0.0F, foot.x, 0.01F, where);
            assertTrue(tip.y < skull.cube.minY - (state.isBaby ? 3.0F : 6.0F), where);
            assertEquals(foot.z, tip.z, 0.01F, where);
        }

        float standing = horn(new HorseRenderState(), 0.0F).transformPosition(new Vector3f()).y;
        assertTrue(horn(eating, 0.0F).transformPosition(new Vector3f()).y < standing - 0.8F, "down at the grass");
        assertTrue(horn(rearing, 0.0F).transformPosition(new Vector3f()).y > standing + 0.3F, "up with the head");
        assertTrue(horn(walking, 0.0F).transformPosition(new Vector3f())
                .distance(horn(new HorseRenderState(), 0.0F).transformPosition(new Vector3f())) > 0.02F, "it nods");
    }

    @Test
    void aHiddenHeadHidesIt() {
        HorseModel model = new HorseModel(root(ModelLayers.HORSE));
        assertTrue(UnicornHorn.PIECE.place(model.root(), false, new PoseStack()));
        model.root().getChild("head_parts").visible = false;
        assertFalse(UnicornHorn.PIECE.place(model.root(), false, new PoseStack()));
        model.root().visible = false;
        assertFalse(UnicornHorn.PIECE.place(model.root(), false, new PoseStack()));
    }

    @Test
    void aModelWithoutTheHeadIsAFailureNotAGuess() {
        ModelPart headless = new ModelPart(List.of(), Map.of());
        assertThrows(NoSuchElementException.class,
                () -> UnicornHorn.PIECE.place(headless, false, new PoseStack()));
    }

    // ---- never in the way ---------------------------------------------------------------------

    @Test
    void theServersHornIsOnlyLeftOutWhileOursIsDrawn() {
        WornPieceSwitch horn = new WornPieceSwitch("a horn");
        assertTrue(horn.isOn());
        assertFalse(horn.replacesDisplays(), "not before one was drawn");
        horn.drew();
        assertTrue(horn.replacesDisplays());
        horn.renderersMade();
        assertFalse(horn.replacesDisplays(), "a pack was loaded: show that it still works first");
        horn.drew();
        horn.fail("testing", new IllegalStateException("no"));
        assertFalse(horn.isOn());
        assertFalse(horn.replacesDisplays());
        horn.drew();
        assertFalse(horn.replacesDisplays(), "off stays off");
    }

    @Test
    void aFailureWhileDrawingSwitchesItOffAndNothingElse() {
        // No game is running here, so drawing is bound to fail.
        WornPieceSwitch horn = new WornPieceSwitch("a horn");
        HorseModel model = new HorseModel(root(ModelLayers.HORSE));
        WornPieceLayer<HorseRenderState, HorseModel> layer = new WornPieceLayer<>(() -> model, UnicornHorn.PIECE,
                state -> state.bodyArmorItem, null, true, horn);
        PoseStack pose = new PoseStack();
        pose.translate(1.0F, 2.0F, 3.0F);
        Matrix4f before = new Matrix4f(pose.last().pose());

        layer.submit(pose, null, 0, new HorseRenderState(), 0.0F, 0.0F);
        assertTrue(horn.isOn(), "an ordinary horse needs nothing");

        HorseRenderState unicorn = new HorseRenderState();
        unicorn.bodyArmorItem = armour(Items.LEATHER_HORSE_ARMOR, "hcm:unicorn");
        unicorn.isInvisible = true;
        layer.submit(pose, null, 0, unicorn, 0.0F, 0.0F);
        assertTrue(horn.isOn(), "nor does an invisible one");

        unicorn.isInvisible = false;
        layer.submit(pose, null, 0, unicorn, 0.0F, 0.0F);
        assertFalse(horn.isOn());
        assertTrue(pose.isEmpty());
        assertEquals(before, pose.last().pose());
        layer.submit(pose, null, 0, unicorn, 0.0F, 0.0F);
    }

    @Test
    void withoutThePackNothingIsTried() {
        WornPieceSwitch horn = new WornPieceSwitch("a horn");
        HorseModel model = new HorseModel(root(ModelLayers.HORSE));
        WornPieceLayer<HorseRenderState, HorseModel> layer = new WornPieceLayer<>(() -> model, UnicornHorn.PIECE,
                state -> state.bodyArmorItem, null, false, horn);
        HorseRenderState unicorn = new HorseRenderState();
        unicorn.bodyArmorItem = armour(Items.LEATHER_HORSE_ARMOR, "hcm:unicorn");
        layer.submit(new PoseStack(), null, 0, unicorn, 0.0F, 0.0F);
        assertTrue(horn.isOn());
        assertFalse(horn.replacesDisplays());
    }

    // ---- helpers ------------------------------------------------------------------------------

    private static ItemStack armour(Item base, String asset) {
        ItemStack stack = new ItemStack(base);
        stack.set(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.BODY)
                .setAsset(ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.parse(asset))).build());
        return stack;
    }

    private static ItemStack modelled(String model) {
        ItemStack stack = new ItemStack(Items.GOLD_NUGGET);
        stack.set(DataComponents.ITEM_MODEL, Identifier.parse(model));
        return stack;
    }

    private static ModelPart root(ModelLayerLocation layer) {
        return LayerDefinitions.createRoots().get(layer).bakeRoot();
    }

    /** The game's own horse model, posed for {@code state}. */
    private static EntityModel<EquineRenderState> model(HorseRenderState state) {
        HorseModel model = state.isBaby ? new BabyHorseModel(root(ModelLayers.HORSE_BABY))
                : new HorseModel(root(ModelLayers.HORSE));
        model.setupAnim(state);
        return model;
    }

    /** What the living entity renderer does before it draws the model and its layers. */
    private static PoseStack living(float yaw) {
        PoseStack pose = new PoseStack();
        pose.last().pose().rotateY((float) Math.toRadians(180.0F - yaw));
        pose.scale(-1.0F, -1.0F, 1.0F);
        pose.translate(0.0F, -1.501F, 0.0F);
        return pose;
    }

    /** From the horn's model (its middle at zero, in blocks) to the world around the horse. */
    private static Matrix4f horn(HorseRenderState state, float yaw) {
        PoseStack pose = living(yaw);
        assertTrue(UnicornHorn.PIECE.place(model(state).root(), state.isBaby, pose));
        return pose.last().pose();
    }

    /** The skull's box, and the way from the world into its own sixteenths. */
    private record Box(ModelPart.Cube cube, Matrix4f space) {

        @Override
        public String toString() {
            return "y from " + cube.minY + ", z " + cube.minZ + " to " + cube.maxZ;
        }
    }

    private static Box skull(EntityModel<EquineRenderState> model, HorseRenderState state) {
        Box[] found = new Box[1];
        model.root().visit(living(0.0F), (pose, path, index, cube) -> {
            if (path.equals("/head_parts/head") && index == 0) {
                found[0] = new Box(cube, new Matrix4f(pose.pose()).scale(1.0F / 16.0F).invert());
            }
        });
        return found[0];
    }

    private static void near(Vector3f expected, Vector3f actual, float within) {
        assertTrue(expected.distance(actual) <= within, "expected " + expected + " but was " + actual);
    }
}
