package com.dierks.craftbridge.client.worn;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Pose;
import org.joml.Matrix4f;

/**
 * How a skirt hangs from a player's body in one picture. The skirt is one stiff model, so it gives
 * way as a whole: it leans to where the legs are, grows deeper from front to back as they part,
 * swings and turns a little with the step and trails behind a runner. It is drawn up a little on
 * somebody sneaking, and pressed flatter where a player lies in the air, in the water or in bed.
 * Its waistband is a model of its own, and always sits on the body as modelled.
 *
 * @param seated a player sitting on something: the skirt spread over the lap, another model
 * @param lean   the skirt's own turn at the waist, in radians: positive swings the hem backward
 * @param sway   its turn to the side, in radians
 * @param twist  its turn about the body, in radians
 * @param width  its size from side to side, 1 as modelled
 * @param height its length, 1 as modelled
 * @param depth  its size from front to back, 1 as modelled
 * @param back   how far behind the middle of the waist it hangs, in sixteenths
 */
public record SkirtPose(boolean seated, float lean, float sway, float twist, float width, float height, float depth,
                        float back) {

    /**
     * Where the middle of the skirt's models is on the body part, in sixteenths down from the
     * neck: the server's pack models them around the middle of the waist, at the painted sash.
     */
    static final float WAIST = 10.0F;

    /**
     * How long a step in a skirt is, as a part of the game's own. The game swings a running
     * player's legs 80 degrees each way, and nothing a skirt could cover does that; in smaller
     * steps the knees stay under the cloth.
     */
    static final float STEP = 0.37F;

    /** Sitting on an animal or a seat: the lap's model says it all. */
    private static final SkirtPose LAP = new SkirtPose(true, 0, 0, 0, 1, 1, 1, 0);
    /** Sitting between a boat's sides, which are 17 sixteenths apart: tucked in. */
    private static final SkirtPose TUCKED_IN = new SkirtPose(true, 0, 0, 0, 0.86F, 0.62F, 0.95F, 0);

    /** The part of the way from the body's direction to the legs' that the skirt hangs. */
    private static final float HANG = 0.92F;
    /** How much deeper the skirt gets as the legs part, by the slope of the leading leg. */
    private static final float GIVE = 1.5F;
    /** More than any step does: past it the legs show rather than the skirt becoming a tent. */
    private static final float WIDEST_STEP = 0.7F;
    /** In full stride: how far the hem swings to the sides, turns with the hips and trails behind. */
    private static final float SWAY = 0.1F;
    private static final float TWIST = 0.09F;
    private static final float TRAIL = 0.06F;
    /** And how little it moves with the breath of somebody standing still. */
    private static final float IDLE = 0.012F;
    /** Sneaking brings the waist nearer to the ground, and pushes the bodice's back out over it. */
    private static final float SNEAK_HEIGHT = 0.84F;
    private static final float SNEAK_DEPTH = 1.35F;
    private static final float SNEAK_BACK = 0.9F;
    /** A skirt pressed flat: under a swimmer, a glider and a sleeper. */
    private static final float FLAT_WIDTH = 0.85F;
    private static final float FLAT_DEPTH = 0.62F;

    /**
     * For {@code model}, which the renderer has just posed for {@code state}.
     *
     * @param inBoat whether a sitting player sits between the sides of a boat
     */
    static SkirtPose of(HumanoidModel<?> model, AvatarRenderState state, boolean inBoat) {
        if (state.isPassenger) {
            return inBoat ? TUCKED_IN : LAP;
        }
        return of(model.body.xRot, model.leftLeg.xRot, model.rightLeg.xRot, state.isCrouching, flat(state),
                state.walkAnimationPos, state.walkAnimationSpeed, state.ageInTicks);
    }

    /**
     * @param body  the body part's lean; it and the legs' in radians, forward negative for a leg
     * @param flat  from 0, upright, to 1, lying in the air, in the water or in bed
     * @param step  where in its stride the player is, and {@code pace} how much of one it makes
     * @param age   the time, in ticks
     */
    static SkirtPose of(float body, float leftLeg, float rightLeg, boolean sneaking, float flat, float step,
                        float pace, float age) {
        float upright = 1.0F - flat;
        float stride = Math.min(pace / STEP, 1.0F) * upright;
        float apart = Math.min(Math.abs(leftLeg - rightLeg) / 2.0F, WIDEST_STEP);
        // The legs' own rhythm: apart where the cosine is 1 or -1, passing each other at 0.
        float beat = step * 0.6662F;
        float lean = ((leftLeg + rightLeg) / 2.0F - body) * HANG
                + (sneaking ? 0.0F : TRAIL * stride * stride * stride)
                + (float) Math.sin(age * 0.05F) * IDLE * upright;
        float sway = (float) Math.sin(beat) * SWAY * stride + (float) Math.sin(age * 0.067F) * IDLE * upright;
        float twist = (float) Math.cos(beat) * TWIST * stride;
        // Rounded at the start, so that it opens softly and not with a jerk at every step.
        float depth = (float) Math.hypot(1.0, GIVE * Math.tan(apart)) * (sneaking ? SNEAK_DEPTH : 1.0F);
        return new SkirtPose(false, lean, sway, twist, mix(flat, 1.0F, FLAT_WIDTH),
                sneaking ? SNEAK_HEIGHT : 1.0F, mix(flat, depth, FLAT_DEPTH), sneaking ? SNEAK_BACK : 0.0F);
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
        return new Matrix4f().translate(0.0F, WAIST / 16.0F, back / 16.0F)
                .rotateZ(sway).rotateX(lean).rotateY(twist)
                // A living model is drawn upside down (x and y negated); this turns the skirt upright.
                .scale(-width, -height, depth);
    }

    /** The same for the waistband, which sits firmly on the body. */
    static Matrix4f bandOnBody() {
        return new Matrix4f().translate(0.0F, WAIST / 16.0F, 0.0F).scale(-1.0F, -1.0F, 1.0F);
    }
}
