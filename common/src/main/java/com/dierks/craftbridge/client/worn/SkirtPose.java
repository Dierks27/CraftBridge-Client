package com.dierks.craftbridge.client.worn;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Pose;
import org.joml.Matrix4f;

/**
 * How a skirt hangs from a player's body in one picture. The skirt is one stiff model, so it gives
 * way as a whole: it leans to where the legs are, grows deeper from front to back as they part,
 * sways a little with the step, and is pressed flatter where a player lies in the air, in the
 * water or in bed.
 *
 * @param seated a player sitting on something: the skirt spread over the lap, another model
 * @param lean   the skirt's own turn at the waist, in radians: positive swings the hem forward
 * @param sway   its turn to the side, in radians
 * @param width  its size from side to side, 1 as modelled
 * @param depth  its size from front to back, 1 as modelled
 */
public record SkirtPose(boolean seated, float lean, float sway, float width, float depth) {

    /**
     * Where the skirt's middle is on the body part, in sixteenths down from the neck: the server's
     * pack models a skirt around the middle of the waist, right under the painted sash.
     */
    static final float WAIST = 10.0F;

    /**
     * How long a step in a skirt is, as a part of the game's own. The game swings a running
     * player's legs 80 degrees each way, and nothing a skirt could cover does that; in smaller
     * steps the knees stay under the cloth.
     */
    static final float STEP = 0.45F;

    /** The part of the way from the body's direction to the legs' that the skirt hangs. */
    private static final float HANG = 0.8F;
    /** How much deeper the skirt gets as the legs part, by the slope of the leading leg. */
    private static final float GIVE = 1.35F;
    /** More than any step does: past it the legs show rather than the skirt becoming a tent. */
    private static final float WIDEST_STEP = 0.8F;
    private static final float SWAY = 0.05F;
    /** A skirt pressed flat: under a swimmer, a glider and a sleeper. */
    private static final float FLAT_WIDTH = 0.85F;
    private static final float FLAT_DEPTH = 0.62F;

    /** For {@code model}, which the renderer has just posed for {@code state}. */
    static SkirtPose of(HumanoidModel<?> model, AvatarRenderState state) {
        return of(model.body.xRot, model.leftLeg.xRot, model.rightLeg.xRot, state.isPassenger, flat(state),
                state.walkAnimationPos, state.walkAnimationSpeed);
    }

    /**
     * @param body  the body part's lean; it and the legs' in radians, forward negative for a leg
     * @param flat  from 0, upright, to 1, lying in the air, in the water or in bed
     * @param step  where in its stride the player is, and {@code pace} how much of one it makes
     */
    static SkirtPose of(float body, float leftLeg, float rightLeg, boolean sitting, float flat, float step,
                        float pace) {
        if (sitting) {
            return new SkirtPose(true, 0.0F, 0.0F, 1.0F, 1.0F);
        }
        float legs = (leftLeg + rightLeg) / 2.0F;
        float apart = Math.min(Math.abs(leftLeg - rightLeg) / 2.0F, WIDEST_STEP);
        float lean = (legs - body) * HANG;
        float sway = (float) Math.sin(step * 0.6662F) * SWAY * Math.min(pace, 1.0F) * (1.0F - flat);
        // Rounded at the start, so that it opens softly and not with a jerk at every step.
        float depth = (float) Math.hypot(1.0, GIVE * Math.tan(apart));
        return new SkirtPose(false, lean, sway, mix(flat, 1.0F, FLAT_WIDTH), mix(flat, depth, FLAT_DEPTH));
    }

    private static float flat(AvatarRenderState state) {
        if (state.hasPose(Pose.SLEEPING) || state.isAutoSpinAttack) {
            return 1.0F;
        }
        float gliding = state.isFallFlying ? state.fallFlyingScale() : 0.0F;
        return Math.min(1.0F, Math.max(gliding, state.swimAmount));
    }

    private static float mix(float t, float from, float to) {
        return from + (to - from) * t;
    }

    /** From the body part's space to the skirt model's: its middle at the waist, its up up the body. */
    Matrix4f onBody() {
        return new Matrix4f().translate(0.0F, WAIST / 16.0F, 0.0F).rotateZ(sway).rotateX(lean)
                // A living model is drawn upside down (x and y negated); this turns the skirt upright.
                .scale(-width, -1.0F, depth);
    }
}
