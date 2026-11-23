package dev.atomicbombs.entity;

import dev.atomicbombs.util.WorldBounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The burrower: drills in nose first and tunnels {@link #DEPTH} blocks under the surface (under the sea bed too),
 * given away only by the dirt it throws up and a rumble. It steers with a limited turn rate, so it swings wide and
 * loops back when the target dodges. Right under the target it stops and winds up for a moment (a burst of debris
 * and a dig sound: the warning), then bursts out of the ground. If nothing is within reach once it is out, it waits a
 * moment and dives again. It cannot go off until it is all the way out.
 */
public final class BurrowMotor implements SeekerMotor {
    private static final double DEPTH = 1.6;
    private static final double DIVE_SPEED = 0.07;
    private static final double TOP_SPEED = 0.32;
    private static final double ACCELERATION = 0.02;
    private static final float TURN_DEGREES = 5.0F;
    /** Slows down while badly misaligned, so its turning circle tightens instead of orbiting the target. */
    private static final double MISALIGNED_SPEED = 0.35;
    private static final double MAX_CLIMB = 0.4;
    private static final double AMBUSH_RANGE = 1.6;
    private static final int WINDUP_TICKS = 16;
    private static final double EMERGE_SPEED = 0.35;
    private static final double POP = 0.45;
    private static final int SURFACED_TICKS = 30;
    private static final double GRAVITY = 0.08;
    /** The share of its pitch it keeps each tick as it tips level after diving in or bursting out. */
    private static final float LEVELING = 0.8F;
    /** How far above the ground it may be and still count as standing on it. */
    private static final double GROUND_SLACK = 0.05;

    private enum Phase {
        DIVE, TUNNEL, WINDUP, EMERGE, SURFACED
    }

    private Phase phase = Phase.DIVE;
    private double speed;
    private int timer;
    private double fall;

    @Override
    public void tick(SeekerBomb bomb, ServerLevel level) {
        switch (phase) {
            case DIVE -> dive(bomb, level);
            case TUNNEL -> tunnel(bomb, level);
            case WINDUP -> windup(bomb, level);
            case EMERGE -> emerge(bomb, level);
            case SURFACED -> surfaced(bomb);
        }
    }

    @Override
    public boolean canDetonate() {
        // Not while emerging: a countdown would freeze it half-buried, where it cannot be defused.
        return phase == Phase.SURFACED;
    }

    private void dive(SeekerBomb bomb, ServerLevel level) {
        double surface = surfaceY(level, bomb.getX(), bomb.getZ());
        if (bomb.getY() > surface + GROUND_SLACK) {
            // Over a drop (a ledge, a crater): fall to the ground first instead of drilling down through the air.
            bomb.noPhysics = false;
            fall = bomb.onGround() ? 0.0 : fall - GRAVITY;
            bomb.move(MoverType.SELF, new Vec3(0.0, fall, 0.0));
            return;
        }
        bomb.noPhysics = true;
        bomb.setXRot(60.0F);
        bomb.setPos(bomb.getX() - Mth.sin(bomb.getYRot() * Mth.DEG_TO_RAD) * 0.03, bomb.getY() - DIVE_SPEED,
            bomb.getZ() + Mth.cos(bomb.getYRot() * Mth.DEG_TO_RAD) * 0.03);
        if (bomb.tickCount % 2 == 0) {
            debris(bomb, level, 6, 0.25);
        }
        if (bomb.tickCount % 6 == 0) {
            rumble(bomb, level, 0.8F);
        }
        if (bomb.getY() <= surface - DEPTH) {
            speed = 0.0;
            phase = Phase.TUNNEL;
        }
    }

    private void tunnel(SeekerBomb bomb, ServerLevel level) {
        bomb.levelOut(LEVELING);
        LivingEntity target = bomb.target();
        double wanted = 0.0;
        if (target != null) {
            double dx = target.getX() - bomb.getX();
            double dz = target.getZ() - bomb.getZ();
            if (dx * dx + dz * dz < AMBUSH_RANGE * AMBUSH_RANGE) {
                timer = WINDUP_TICKS;
                speed = 0.0;
                phase = Phase.WINDUP;
                level.playSound(null, bomb, SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 1.2F, 1.4F);
                return;
            }
            float yaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
            float difference = Mth.wrapDegrees(yaw - bomb.getYRot());
            bomb.setYRot(bomb.getYRot() + Mth.clamp(difference, -TURN_DEGREES, TURN_DEGREES));
            wanted = TOP_SPEED * Math.max(MISALIGNED_SPEED, Math.cos(difference * Mth.DEG_TO_RAD));
        }
        speed += Mth.clamp(wanted - speed, -ACCELERATION, ACCELERATION);
        double x = bomb.getX() - Mth.sin(bomb.getYRot() * Mth.DEG_TO_RAD) * speed;
        double z = bomb.getZ() + Mth.cos(bomb.getYRot() * Mth.DEG_TO_RAD) * speed;
        double depth = Math.max(surfaceY(level, x, z) - DEPTH, WorldBounds.minY(level) + 1.0);
        double y = bomb.getY() + Mth.clamp(depth - bomb.getY(), -MAX_CLIMB, MAX_CLIMB);
        bomb.setPos(x, y, z);
        if (speed > 0.05) {
            if (bomb.tickCount % 2 == 0) {
                debris(bomb, level, 3, 0.15);
            }
            if (bomb.tickCount % 7 == 0) {
                rumble(bomb, level, 0.6F);
            }
        }
    }

    private void windup(SeekerBomb bomb, ServerLevel level) {
        debris(bomb, level, 10, 0.45);
        if (timer % 4 == 0) {
            rumble(bomb, level, 1.2F);
        }
        if (--timer <= 0) {
            phase = Phase.EMERGE;
            level.playSound(null, bomb, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 1.0F, 0.6F);
        }
    }

    private void emerge(SeekerBomb bomb, ServerLevel level) {
        bomb.setXRot(-70.0F);
        bomb.setPos(bomb.getX(), bomb.getY() + EMERGE_SPEED, bomb.getZ());
        debris(bomb, level, 8, 0.3);
        if (bomb.getY() >= surfaceY(level, bomb.getX(), bomb.getZ())) {
            rumble(bomb, level, 1.5F);
            bomb.noPhysics = false;
            fall = POP;
            timer = SURFACED_TICKS;
            phase = Phase.SURFACED;
        }
    }

    private void surfaced(SeekerBomb bomb) {
        fall = bomb.onGround() ? 0.0 : fall - GRAVITY;
        bomb.move(MoverType.SELF, new Vec3(0.0, fall, 0.0));
        bomb.levelOut(LEVELING);
        if (--timer <= 0) {
            phase = Phase.DIVE;
        }
    }

    /** The height a mob would stand at in this column: on top of the highest solid block, under any water. */
    private static double surfaceY(ServerLevel level, double x, double z) {
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR, Mth.floor(x), Mth.floor(z));
    }

    /** Bits of whatever it is digging through, thrown up from the surface above it. */
    private static void debris(SeekerBomb bomb, ServerLevel level, int count, double spread) {
        BlockState ground = groundAbove(bomb, level);
        if (ground.isAir()) {
            return;
        }
        double y = surfaceY(level, bomb.getX(), bomb.getZ());
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), bomb.getX(), y + 0.1, bomb.getZ(),
            count, spread, 0.05, spread, 0.1);
    }

    private static void rumble(SeekerBomb bomb, ServerLevel level, float volume) {
        BlockState ground = groundAbove(bomb, level);
        if (!ground.isAir()) {
            float pitch = 0.5F + level.getRandom().nextFloat() * 0.2F;
            level.playSound(null, bomb, ground.getSoundType().getBreakSound(), SoundSource.BLOCKS, volume, pitch);
        }
    }

    private static BlockState groundAbove(SeekerBomb bomb, ServerLevel level) {
        int surface = (int) surfaceY(level, bomb.getX(), bomb.getZ());
        return level.getBlockState(BlockPos.containing(bomb.getX(), surface - 1, bomb.getZ()));
    }
}
