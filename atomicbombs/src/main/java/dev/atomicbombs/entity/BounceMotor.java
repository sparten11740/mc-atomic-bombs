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
    private static final double GRAVITY = 0.08;
    /** Ticks each hop is in the air when it lands at the height it left from. */
    private static final int FLIGHT_TICKS = 18;
    /** Horizontal speed cap (blocks per tick): at most about 11 blocks per hop. */
    private static final double MAX_HOP_SPEED = 0.6;
    private static final double MIN_LAUNCH = 0.45;
    /** Enough to clear about 10 blocks of height. */
    private static final double MAX_LAUNCH = 1.3;
    private static final double IDLE_HOP = 0.42;
    private static final double WALL_BOUNCE = 0.7;
    private static final double CEILING_BOUNCE = 0.5;
    private static final double WATER_DRAG = 0.85;
    private static final double COLLISION_EPSILON = 1.0E-4;

    private Vec3 velocity = Vec3.ZERO;

    @Override
    public void tick(SeekerBomb bomb, ServerLevel level) {
        Vec3 v = velocity.add(0.0, -GRAVITY, 0.0);
        if (bomb.isInWater()) {
            v = v.scale(WATER_DRAG);
        }
        Vec3 before = bomb.position();
        bomb.move(MoverType.SELF, v);
        Vec3 moved = bomb.position().subtract(before);
        double vx = v.x;
        double vy = v.y;
        double vz = v.z;
        boolean wall = false;
        if (Math.abs(moved.x - v.x) > COLLISION_EPSILON) {
            vx = -v.x * WALL_BOUNCE;
            wall = true;
        }
        if (Math.abs(moved.z - v.z) > COLLISION_EPSILON) {
            vz = -v.z * WALL_BOUNCE;
            wall = true;
        }
        if (Math.abs(moved.y - v.y) > COLLISION_EPSILON) {
            if (v.y < 0.0) {
                // Touchdown: the one moment it can steer.
                Vec3 launch = launch(bomb);
                vx = launch.x;
                vy = launch.y;
                vz = launch.z;
                clang(bomb, level, 0.9F);
            } else {
                vy = -v.y * CEILING_BOUNCE;
                wall = true;
            }
        }
        if (wall) {
            clang(bomb, level, 0.5F);
        }
        velocity = new Vec3(vx, vy, vz);
        orient(bomb);
    }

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
        double vy = (climb + GRAVITY * FLIGHT_TICKS * (FLIGHT_TICKS + 1) / 2.0) / FLIGHT_TICKS;
        return new Vec3(hx, Mth.clamp(vy, MIN_LAUNCH, MAX_LAUNCH), hz);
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
        level.playSound(null, bomb, SoundEvents.SLIME_BLOCK_FALL, SoundSource.BLOCKS, volume, 0.8F);
    }
}
