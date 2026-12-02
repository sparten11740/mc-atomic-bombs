package dev.atomicbombs.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

/**
 * The bouncer: a heavy ball of a bomb. It can only change course at the moment it hits the ground; each bounce
 * launches it on an arc toward where the target will be when it comes down, so in the air it is committed and a
 * well-timed sidestep makes it overshoot. Walls and ceilings bounce it back, so it ricochets around buildings and
 * caves instead of getting stuck. Without a target it hops on the spot.
 */
public final class BounceMotor implements SeekerMotor {
    /** Ticks each hop is in the air when it lands at the height it left from. */
    private static final int FLIGHT_TICKS = 18;
    /** Horizontal speed cap (blocks per tick): at most about 11 blocks per hop. */
    private static final double MAX_HOP_SPEED = 0.6;
    /** The least upward speed a hop leaves with, so even a hop downhill clears the ground. */
    private static final double MIN_LAUNCH = 0.45;
    /** Enough to clear about 10 blocks of height. */
    private static final double MAX_LAUNCH = 1.3;
    /** The upward speed of a hop on the spot, without a target. */
    private static final double IDLE_HOP = 0.42;
    /** The share of its speed a wall sends back. */
    private static final double WALL_BOUNCE = 0.7;
    /** The share of its upward speed a ceiling sends back down. */
    private static final double CEILING_BOUNCE = 0.5;
    /** The share of its velocity it keeps each tick in water. */
    private static final double WATER_DRAG = 0.85;
    /** How far short of its intended move it may fall on an axis before that counts as hitting something. */
    private static final double COLLISION_EPSILON = 1.0E-4;

    /** Its velocity in blocks per tick, set at each touchdown and bounced by walls and ceilings in between. */
    private Vec3 velocity = Vec3.ZERO;

    /** Moves it one tick along its arc, bouncing off what it hits and launching the next hop when it lands. */
    @Override
    public void tick(SeekerBomb bomb, ServerLevel level) {
        Vec3 motion = velocity.add(0.0, -SeekerBomb.GRAVITY, 0.0);
        if (bomb.isInWater()) {
            motion = motion.scale(WATER_DRAG);
        }
        Vec3 before = bomb.position();
        bomb.move(MoverType.SELF, motion);
        Vec3 moved = bomb.position().subtract(before);
        double vx = motion.x;
        double vy = motion.y;
        double vz = motion.z;
        boolean wall = false;
        if (Math.abs(moved.x - motion.x) > COLLISION_EPSILON) {
            vx = -motion.x * WALL_BOUNCE;
            wall = true;
        }
        if (Math.abs(moved.z - motion.z) > COLLISION_EPSILON) {
            vz = -motion.z * WALL_BOUNCE;
            wall = true;
        }
        if (Math.abs(moved.y - motion.y) > COLLISION_EPSILON) {
            if (motion.y < 0.0) {
                // Touchdown: the one moment it can steer.
                Vec3 launch = launch(bomb);
                vx = launch.x;
                vy = launch.y;
                vz = launch.z;
                clang(bomb, level, 0.9F);
            } else {
                vy = -motion.y * CEILING_BOUNCE;
                wall = true;
            }
        }
        if (wall) {
            clang(bomb, level, 0.5F);
        }
        velocity = new Vec3(vx, vy, vz);
        orient(bomb);
    }

    /** Always: a countdown waits for it to be on the ground anyway. */
    @Override
    public boolean canDetonate() {
        return true;
    }

    /** Drops the old hop: the next touchdown launches it at wherever the target is by then. */
    @Override
    public void reset() {
        velocity = Vec3.ZERO;
    }

    /**
     * The velocity that lands it on the target's predicted position after {@link #FLIGHT_TICKS}, capped so one hop
     * covers at most about 11 blocks and climbs at most about 10. Motion is integrated per tick (gravity, then the
     * move), so after T ticks the climb is {@code vy*T - g*T*(T+1)/2}.
     */
    private static Vec3 launch(SeekerBomb bomb) {
        LivingEntity target = bomb.target();
        if (target == null) {
            return new Vec3(0.0, IDLE_HOP, 0.0);
        }
        Vec3 aim = bomb.predict(target, FLIGHT_TICKS);
        double hx = (aim.x - bomb.getX()) / FLIGHT_TICKS;
        double hz = (aim.z - bomb.getZ()) / FLIGHT_TICKS;
        double horizontal = Math.hypot(hx, hz);
        if (horizontal > MAX_HOP_SPEED) {
            hx *= MAX_HOP_SPEED / horizontal;
            hz *= MAX_HOP_SPEED / horizontal;
        }
        double climb = aim.y - bomb.getY();
        double vy = (climb + SeekerBomb.GRAVITY * FLIGHT_TICKS * (FLIGHT_TICKS + 1) / 2.0) / FLIGHT_TICKS;
        return new Vec3(hx, Math.clamp(vy, MIN_LAUNCH, MAX_LAUNCH), hz);
    }

    /** Nose first along the arc; a hop straight up keeps it level. */
    private void orient(SeekerBomb bomb) {
        double horizontal = Math.hypot(velocity.x, velocity.z);
        if (horizontal > 0.03) {
            bomb.setYRot((float) (Mth.atan2(-velocity.x, velocity.z) * Mth.RAD_TO_DEG));
            bomb.setXRot((float) (-Mth.atan2(velocity.y, horizontal) * Mth.RAD_TO_DEG));
        } else {
            bomb.levelOut(SeekerBomb.LEVELING);
        }
    }

    /** A steel casing on stone: a clang with a bit of spring in it. */
    private static void clang(SeekerBomb bomb, ServerLevel level, float volume) {
        level.playSound(null, bomb, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, volume * 0.3F, 1.7F + level.getRandom().nextFloat() * 0.2F);
        //? if >=26.4 {
        /*level.playSound(null, bomb, SoundEvents.SLIME_BLOCK.fallSound().orElseThrow(), SoundSource.BLOCKS,
            volume, 0.8F);
        *///?} else {
        level.playSound(null, bomb, SoundEvents.SLIME_BLOCK_FALL, SoundSource.BLOCKS, volume, 0.8F);
        //?}
    }
}
