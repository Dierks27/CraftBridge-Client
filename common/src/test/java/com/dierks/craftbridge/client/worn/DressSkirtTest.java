package com.dierks.craftbridge.client.worn;

import com.dierks.craftbridge.client.TestGame;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.LayerDefinitions;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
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
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which skirt goes with what is worn, and how it hangs on the game's own player model. */
class DressSkirtTest {

    // HomeCraftManagement's numbers (its SkirtArt): half the skirt's width and depth in sixteenths
    // at the waist, over the hips and at the hem, and how far each is below the waist. The lace at
    // the hem hangs a sixteenth inside the rest. The skirt is round, but squarer than an ellipse.
    private static final float[] DOWN = {-0.2F, 3.4F, 10.7F};
    private static final float[] HALF_WIDTH = {4.7F, 7.2F, 8.8F};
    private static final float[] HALF_DEPTH = {2.7F, 5.6F, 7.8F};
    private static final double ROUND = 2.5;

    @BeforeAll
    static void game() {
        TestGame.registries();
    }

    // ---- which skirt --------------------------------------------------------------------------

    @Test
    void everyDressHasItsOwnSkirt() {
        assertEquals("hcm:skirt_pink", skirt("hcm:dress_pink"));
        assertEquals("hcm:skirt_rainbow", skirt("hcm:dress_rainbow"));
        assertEquals("hcm:skirt_pink", skirt("hcm:dress_pink__wings_fairy"), "the same dress, worn with wings");
        assertEquals("hcm:skirt_blue", skirt("hcm:dress_blue__wings_butterfly"));
        assertEquals("hcm:skirt_dark_red", skirt("hcm:dress_dark_red"), "a dress nobody has thought of yet");
    }

    @Test
    void nothingElseHasOne() {
        for (String asset : List.of("hcm:wings_fairy", "hcm:shoes_ruby", "hcm:unicorn", "hcm:dress_",
                "hcm:dress___wings_fairy", "minecraft:dress_pink", "minecraft:diamond", "other:dress_pink")) {
            assertNull(DressSkirt.skirtOf(Identifier.parse(asset)), asset);
        }
        assertNull(DressSkirt.skirtOf(null));
        assertNull(DressSkirt.skirt(ItemStack.EMPTY, ItemStack.EMPTY));
        assertNull(DressSkirt.skirt(null, null));
        assertNull(DressSkirt.skirt(new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Items.PAPER)));
        ItemStack noAsset = new ItemStack(Items.PAPER);
        noAsset.set(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.CHEST).build());
        assertNull(DressSkirt.skirt(noAsset, ItemStack.EMPTY));
    }

    @Test
    void eitherHalfOfADressIsEnough() {
        ItemStack chest = worn(Items.PAPER, EquipmentSlot.CHEST, "hcm:dress_pink");
        ItemStack legs = worn(Items.PAPER, EquipmentSlot.LEGS, "hcm:dress_green");
        assertEquals("hcm:skirt_pink", DressSkirt.skirt(chest, new ItemStack(Items.NETHERITE_LEGGINGS)).toString(),
                "a skirt over real leggings");
        assertEquals("hcm:skirt_green", DressSkirt.skirt(new ItemStack(Items.IRON_CHESTPLATE), legs).toString(),
                "and under a real chestplate");
        assertEquals("hcm:skirt_pink", DressSkirt.skirt(chest, legs).toString(), "one skirt, never two");
        assertEquals("hcm:skirt_pink",
                DressSkirt.skirt(worn(Items.DIAMOND_CHESTPLATE, EquipmentSlot.CHEST, "hcm:dress_pink"), null).toString(),
                "armour drawn as a dress is a dress");
    }

    // ---- how it hangs -------------------------------------------------------------------------

    @Test
    void standingItIsWhereThePackModelledIt() {
        Matrix4f skirt = skirtToModel(new AvatarRenderState());
        near(new Vector3f(0.0F, 10.0F, 0.0F), skirt.transformPosition(new Vector3f()));
        near(new Vector3f(0.0F, 20.0F, 0.0F), skirt.transformPosition(new Vector3f(0.0F, -10.0F, 0.0F)));
        near(new Vector3f(0.0F, 20.0F, -8.0F), skirt.transformPosition(new Vector3f(0.0F, -10.0F, -8.0F)));
    }

    /** The point of it all: the thighs and knees of somebody walking or running stay under the cloth. */
    @Test
    void theLegsStayUnderItWalkingAndRunning() {
        for (float speed : new float[]{0.0F, 0.3F, 0.86F, 1.0F}) {
            for (float step = 0.0F; step < 9.5F; step += 0.25F) {
                AvatarRenderState state = new AvatarRenderState();
                state.walkAnimationSpeed = speed * SkirtPose.STEP;
                state.walkAnimationPos = step;
                assertTrue(outside(state, 10.0F) <= 0.5F, "at speed " + speed + ", step " + step + ": "
                        + outside(state, 10.0F));
            }
        }
        AvatarRenderState asTheGameDoesIt = new AvatarRenderState();
        asTheGameDoesIt.walkAnimationSpeed = 1.0F;
        assertTrue(outside(asTheGameDoesIt, 10.0F) > 1.0F, "with the game's own steps they would not");
    }

    @Test
    void theLegsStayUnderItSneaking() {
        for (float step = 0.0F; step < 9.5F; step += 0.5F) {
            AvatarRenderState state = new AvatarRenderState();
            state.isCrouching = true;
            state.walkAnimationSpeed = 0.26F * SkirtPose.STEP;
            state.walkAnimationPos = step;
            assertTrue(outside(state, 10.0F) <= 0.5F, "step " + step + ": " + outside(state, 10.0F));
        }
    }

    @Test
    void itGivesWaySoftly() {
        SkirtPose before = SkirtPose.of(0.0F, 0.0F, 0.0F, false, 0.0F, 0.0F, 0.5F);
        assertEquals(1.0F, before.depth(), 1.0E-6F);
        for (float leg = 0.02F; leg < 1.6F; leg += 0.02F) {
            SkirtPose now = SkirtPose.of(0.0F, leg, -leg, false, 0.0F, 0.0F, 0.5F);
            assertTrue(now.depth() >= before.depth() && now.depth() - before.depth() < 0.05F, "no jerk at " + leg);
            assertEquals(now, SkirtPose.of(0.0F, -leg, leg, false, 0.0F, 0.0F, 0.5F), "whichever leg leads");
            before = now;
        }
        assertTrue(before.depth() < 1.75F, "and never becomes a tent: " + before.depth());
    }

    @Test
    void sittingItIsTheOneSpreadOverTheLap() {
        AvatarRenderState state = new AvatarRenderState();
        state.isPassenger = true;
        SkirtPose sitting = SkirtPose.of(model(state), state);
        assertTrue(sitting.seated());
        assertEquals(new SkirtPose(true, 0.0F, 0.0F, 1.0F, 1.0F), sitting, "still, whatever the legs do");
        assertFalse(SkirtPose.of(model(new AvatarRenderState()), new AvatarRenderState()).seated());
    }

    @Test
    void lyingItIsPressedFlat() {
        AvatarRenderState swimming = new AvatarRenderState();
        swimming.swimAmount = 1.0F;
        AvatarRenderState gliding = new AvatarRenderState();
        gliding.isFallFlying = true;
        gliding.fallFlyingTimeInTicks = 20.0F;
        AvatarRenderState sleeping = new AvatarRenderState();
        sleeping.pose = Pose.SLEEPING;
        for (AvatarRenderState state : List.of(swimming, gliding, sleeping)) {
            SkirtPose pose = SkirtPose.of(model(state), state);
            assertTrue(pose.depth() < 0.7F && pose.width() < 1.0F, pose.toString());
        }
        AvatarRenderState diving = new AvatarRenderState();
        diving.swimAmount = 0.5F;
        float half = SkirtPose.of(model(diving), diving).depth();
        assertTrue(half > 0.7F && half < 1.0F, "on the way down, half way: " + half);
    }

    @Test
    void aHiddenBodyHidesIt() {
        AvatarRenderState state = new AvatarRenderState();
        PlayerModel model = model(state);
        SkirtPose hang = SkirtPose.of(model, state);
        assertTrue(DressSkirt.Layer.place(model, hang, new PoseStack()));
        model.body.visible = false;
        assertFalse(DressSkirt.Layer.place(model, hang, new PoseStack()));
    }

    // ---- how its wearer moves -----------------------------------------------------------------

    /** One test, as it drives the one switch the game uses, and ends with it off as a failure would leave it. */
    @Test
    void onlyAWearerOfASkirtThatIsDrawnMovesDifferently() {
        AvatarRenderState dressed = moving("hcm:dress_pink__wings_fairy");
        DressSkirt.makeRoom(List.of(dressed));
        assertEquals(1.0F, dressed.walkAnimationSpeed, "not before a skirt was drawn");

        DressSkirt.SWITCH.drew();
        DressSkirt.makeRoom(List.of(dressed));
        assertEquals(SkirtPose.STEP, dressed.walkAnimationSpeed, "smaller steps");
        assertTrue(dressed.elytraRotX > 0.5F && dressed.elytraRotZ < -0.5F, "wings over the skirt");
        assertTrue(6.0F + dressed.capeLean / 2.0F + dressed.capeFlap >= 21.0F, "and a cape");

        AvatarRenderState plain = moving("minecraft:diamond");
        DressSkirt.makeRoom(plain);
        assertEquals(1.0F, plain.walkAnimationSpeed);
        assertEquals(0.26F, plain.elytraRotX);
        assertEquals(0.0F, plain.capeFlap);
        AvatarRenderState invisible = moving("hcm:dress_pink");
        invisible.isInvisible = true;
        DressSkirt.makeRoom(invisible);
        assertEquals(1.0F, invisible.walkAnimationSpeed);
        AvatarRenderState noWings = moving("hcm:dress_pink");
        DressSkirt.makeRoom(noWings);
        assertEquals(0.26F, noWings.elytraRotX, "an elytra of one's own is left alone");

        DressSkirt.SWITCH.fail("testing", new IllegalStateException("no"));
        AvatarRenderState after = moving("hcm:dress_pink");
        DressSkirt.makeRoom(after);
        assertEquals(1.0F, after.walkAnimationSpeed, "off is off");
    }

    // ---- never in the way ---------------------------------------------------------------------

    @Test
    void aFailureWhileDrawingSwitchesItOffAndNothingElse() {
        // No game is running here, so drawing is bound to fail.
        WornPieceSwitch skirts = new WornPieceSwitch("skirts");
        PlayerModel model = model(new AvatarRenderState());
        DressSkirt.Layer layer = new DressSkirt.Layer(() -> model, null, skirts);
        PoseStack pose = new PoseStack();
        pose.translate(1.0F, 2.0F, 3.0F);
        Matrix4f before = new Matrix4f(pose.last().pose());

        layer.submit(pose, null, 0, new AvatarRenderState(), 0.0F, 0.0F);
        layer.submit(pose, null, 0, moving("minecraft:diamond"), 0.0F, 0.0F);
        assertTrue(skirts.isOn(), "other clothes need nothing");
        AvatarRenderState dressed = moving("hcm:dress_pink");
        dressed.isInvisible = true;
        layer.submit(pose, null, 0, dressed, 0.0F, 0.0F);
        assertTrue(skirts.isOn(), "nor does an invisible player");

        dressed.isInvisible = false;
        layer.submit(pose, null, 0, dressed, 0.0F, 0.0F);
        assertFalse(skirts.isOn());
        assertTrue(pose.isEmpty());
        assertEquals(before, pose.last().pose());
        layer.submit(pose, null, 0, dressed, 0.0F, 0.0F);
        assertTrue(UnicornHorn.SWITCH.isOn(), "the horn is another matter");
    }

    // ---- helpers ------------------------------------------------------------------------------

    private static String skirt(String asset) {
        Identifier skirt = DressSkirt.skirtOf(Identifier.parse(asset));
        assertNotNull(skirt, asset);
        return skirt.toString();
    }

    private static ItemStack worn(Item base, EquipmentSlot slot, String asset) {
        ItemStack stack = new ItemStack(base);
        stack.set(DataComponents.EQUIPPABLE, Equippable.builder(slot)
                .setAsset(ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.parse(asset))).build());
        return stack;
    }

    private static AvatarRenderState moving(String chest) {
        AvatarRenderState state = new AvatarRenderState();
        state.chestEquipment = worn(Items.PAPER, EquipmentSlot.CHEST, chest);
        state.walkAnimationSpeed = 1.0F;
        state.elytraRotX = 0.26F;
        state.elytraRotZ = -0.26F;
        return state;
    }

    /** The game's own player model, posed for {@code state}. */
    private static PlayerModel model(AvatarRenderState state) {
        PlayerModel model = new PlayerModel(LayerDefinitions.createRoots().get(ModelLayers.PLAYER).bakeRoot(), false);
        model.setupAnim(state);
        return model;
    }

    /** From the skirt's model (its middle at zero) to the player's, both in sixteenths. */
    private static Matrix4f skirtToModel(AvatarRenderState state) {
        PlayerModel model = model(state);
        PoseStack pose = new PoseStack();
        assertTrue(DressSkirt.Layer.place(model, SkirtPose.of(model, state), pose));
        return new Matrix4f().scale(16.0F).mul(pose.last().pose()).scale(1.0F / 16.0F);
    }

    /**
     * How far, in sixteenths, a leg in its painted legging, or the foot in its shoe, sticks out of
     * the skirt at most, looking no further than {@code depth} below the waist.
     */
    private static float outside(AvatarRenderState state, float depth) {
        PlayerModel model = model(state);
        Matrix4f toSkirt = skirtToModel(state).invert();
        float[] most = {0.0F};
        for (ModelPart leg : List.of(model.leftLeg, model.rightLeg)) {
            PoseStack pose = new PoseStack();
            model.root().translateAndRotate(pose);
            leg.translateAndRotate(pose);
            Matrix4f legToModel = new Matrix4f().scale(16.0F).mul(pose.last().pose()).scale(1.0F / 16.0F);
            Consumer<Vector3f> look = corner -> {
                Vector3f at = toSkirt.transformPosition(legToModel.transformPosition(corner));
                float down = -at.y;
                if (down > 1.5F && down < depth) {
                    float reach = (float) Math.pow(Math.pow(Math.abs(at.x) / along(down, HALF_WIDTH), ROUND)
                            + Math.pow(Math.abs(at.z) / along(down, HALF_DEPTH), ROUND), 1.0 / ROUND);
                    most[0] = Math.max(most[0], (reach - 1.0F) * along(down, HALF_DEPTH));
                }
            };
            for (float y = 0.0F; y <= 13.0F; y += 0.25F) {
                float half = y > 9.0F ? 3.0F : 2.5F;
                for (float side : new float[]{-half, half}) {
                    look.accept(new Vector3f(side, y, -half));
                    look.accept(new Vector3f(side, y, half));
                }
            }
        }
        return most[0];
    }

    private static float along(float down, float[] half) {
        for (int i = 1; i < DOWN.length; i++) {
            if (down <= DOWN[i]) {
                return half[i - 1] + (half[i] - half[i - 1]) * (down - DOWN[i - 1]) / (DOWN[i] - DOWN[i - 1]);
            }
        }
        return half[half.length - 1];
    }

    private static void near(Vector3f expected, Vector3f actual) {
        assertTrue(expected.distance(actual) < 0.01F, "expected " + expected + " but was " + actual);
    }
}
