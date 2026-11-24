package dev.atomicbombs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.block.SundialBlock;
import dev.atomicbombs.block.SundialBlockEntity;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;

/**
 * How Sundial is drawn, shared by each version's SundialRenderer: which models, where they sit, how the rings turn
 * and what the countdown displays show. The models come from tools/sundial.bbmodel (see export_nuke_models.mjs),
 * whose model space is true size: the anchor block is x 0..16, z 112..128 px, and the sphere stands on a vertical axis
 * at x 64, z 64. The models are written shrunk to fit Minecraft's model bounds; these transforms undo that.
 */
public final class SundialModels {
    /** The frame, catwalks, console and countdown displays; the hull is drawn apart, since Gnomon bursts it first. */
    public static final ResourceLocation BOMB = model("sundial");
    /** The sphere's hull and all bolted to it, gone the instant Gnomon goes off inside it. */
    public static final ResourceLocation HULL = model("sundial_hull");
    /** The rings that turn when armed, the upper one and the lower one, each with the overlay of its lamps lit. */
    public static final List<Ring> RINGS = List.of(
        new Ring(model("sundial_ring_upper"), model("sundial_ring_upper_lit"), 104.0F, 1.0F),
        new Ring(model("sundial_ring_lower"), model("sundial_ring_lower_lit"), 47.0F, -1.3F));
    /**
     * The countdown's lit digits by place, the tens and then the ones, each indexed by digit: one lays its digit over
     * the screens on both of the bomb's countdown displays.
     */
    public static final List<List<ResourceLocation>> COUNTDOWN_DIGITS = List.of(digits("tens"), digits("ones"));
    /** Baked on their own, since no block state uses them. */
    public static final List<ResourceLocation> ALL = Stream.of(
        List.of(BOMB, HULL, RINGS.get(0).model(), RINGS.get(0).litModel(), RINGS.get(1).model(), RINGS.get(1).litModel()),
        COUNTDOWN_DIGITS.get(0), COUNTDOWN_DIGITS.get(1)).flatMap(List::stream).toList();
    /** How far away the bomb is still drawn, in blocks, further than a block entity's usual: it is a landmark. */
    public static final int VIEW_DISTANCE = 256;
    /** How much the models are shrunk; must match SUNDIAL_SHRINK in export_nuke_models.mjs. */
    private static final float SHRINK = 0.25F;
    /** How far up the shrunk bomb model is moved, in model px; must match SUNDIAL_OFFSET there. */
    private static final float OFFSET_Y = 16.0F;
    /** Where the anchor block starts along z, in model px. */
    private static final float ANCHOR_Z = 112.0F;
    /** Where the sphere's vertical axis stands along x, in model px. */
    private static final float AXIS_X = 64.0F;
    /** Where the sphere's vertical axis stands along z, in model px. */
    private static final float AXIS_Z = 64.0F;
    /**
     * Ring speed in degrees per tick at the start of the countdown. Much faster than the speed at its end and a frame
     * turns the ring so far that it seems to judder or run backwards rather than spin.
     */
    private static final float RING_SPEED_START = 1.5F;
    /** Ring speed in degrees per tick at the end of the countdown. */
    private static final float RING_SPEED_END = 9.0F;
    /** Lamp blink period in ticks at the start of the countdown: a slow warning beat, never a strobe. */
    private static final float BLINK_START = 40.0F;
    /** Lamp blink period in ticks at the end of the countdown. */
    private static final float BLINK_END = 14.0F;

    /**
     * A turning ring: the ring itself, the overlay of its lamps lit, its middle height in model px, and how fast and
     * which way it turns relative to the others.
     */
    public record Ring(ResourceLocation model, ResourceLocation litModel, float height, float spin) {
    }

    private SundialModels() {
    }

    /** The id of one of Sundial's block models. */
    private static ResourceLocation model(String name) {
        return AtomicBombs.id("block/" + name);
    }

    /** The lit digit models for one place of the countdown, indexed by digit. */
    private static List<ResourceLocation> digits(String place) {
        return IntStream.rangeClosed(0, 9).mapToObj(digit -> model("sundial_countdown_" + place + "_" + digit)).toList();
    }

    /**
     * The animation state for a frame: which way the bomb faces, how far the rings have turned, whether their lamps
     * are lit, the seconds left that the countdown displays show, and whether Gnomon is bursting it. Safe, the rings
     * stand still and dark and the displays are blank (secondsLeft is -1). In the second after Gnomon has gone off
     * inside it the hull is gone, its fireball (GnomonBurst) lighting up what still stands, until Sundial follows.
     */
    public record Pose(Direction facing, float ringAngle, boolean lampsLit, int secondsLeft, boolean bursting) {
    }

    /** The bomb's pose at a game time, in ticks with the frame's fraction; a double, as a float loses the fraction past ~10 days. */
    public static Pose pose(SundialBlockEntity entity, double time) {
        Direction facing = entity.getBlockState().getValue(SundialBlock.FACING);
        if (entity.hasFired()) {
            return new Pose(facing, 0.0F, true, 0, true);
        }
        if (!entity.isArmed()) {
            return new Pose(facing, 0.0F, false, -1, false);
        }
        long whole = (long) Math.floor(time);
        long ticksLeft = entity.remainingTicks(whole);
        float remaining = Math.max(0.0F, ticksLeft - (float) (time - whole));
        float countdown = entity.countdownTicks();
        float elapsed = countdown - remaining;
        float progress = elapsed / countdown;
        float blink = BLINK_START + (BLINK_END - BLINK_START) * progress;
        int secondsLeft = Math.min(99, entity.remainingSeconds(whole));
        return new Pose(facing, ringAngle(elapsed, progress), (elapsed % blink) < blink / 2.0F, secondsLeft, false);
    }

    /** How far the rings have turned after some ticks of the countdown, that far through it. */
    private static float ringAngle(float elapsed, float progress) {
        // The speed climbs linearly over the countdown, so the angle is its integral.
        return (RING_SPEED_START * elapsed + (RING_SPEED_END - RING_SPEED_START) * progress * elapsed / 2.0F) % 360.0F;
    }

    /** The lit digits to draw over the countdown displays, placed like the bomb: the tens and the ones, or none. */
    public static List<ResourceLocation> countdownDigits(Pose pose) {
        int seconds = pose.secondsLeft();
        if (seconds < 0) {
            return List.of();
        }
        return List.of(COUNTDOWN_DIGITS.get(0).get(seconds / 10 % 10), COUNTDOWN_DIGITS.get(1).get(seconds % 10));
    }

    /** Turns the pose stack from the anchor block's corner to the bomb's own frame (as if facing north). */
    public static void faceAnchor(PoseStack poseStack, Pose pose) {
        // Facing north draws the model as it is; the others turn it about the anchor block's centre.
        float degrees = (pose.facing().toYRot() + 180.0F) % 360.0F;
        poseStack.translate(0.5F, 0.0F, 0.5F);
        poseStack.mulPose(Axis.YP.rotationDegrees(-degrees));
        poseStack.translate(-0.5F, 0.0F, -0.5F);
    }

    /** From the anchor's frame to the shrunk bomb model's. */
    public static void placeBomb(PoseStack poseStack) {
        poseStack.translate(0.0F, OFFSET_Y / 16.0F, -ANCHOR_Z / 16.0F);
        poseStack.scale(1.0F / SHRINK, 1.0F / SHRINK, 1.0F / SHRINK);
    }

    /** From the anchor's frame to a ring's: on the axis at its height, turned about the axis. */
    public static void placeRing(PoseStack poseStack, Ring ring, Pose pose) {
        poseStack.translate(AXIS_X / 16.0F, ring.height() / 16.0F, (AXIS_Z - ANCHOR_Z) / 16.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(pose.ringAngle() * ring.spin()));
        poseStack.scale(1.0F / SHRINK, 1.0F / SHRINK, 1.0F / SHRINK);
        // The ring model is centred on its block.
        poseStack.translate(-0.5F, -0.5F, -0.5F);
    }

    /** The whole bomb, whichever way it faces: every block within its size of the anchor. */
    public static AABB bounds(BlockPos anchor) {
        int reach = Math.max(SundialBlock.SEGMENTS, SundialBlock.COLUMNS);
        return new AABB(anchor).inflate(reach, 0, reach).expandTowards(0, SundialBlock.LAYERS, 0);
    }
}
