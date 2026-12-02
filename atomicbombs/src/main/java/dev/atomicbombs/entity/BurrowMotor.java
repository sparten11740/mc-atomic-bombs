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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The burrower: drills in nose first and tunnels {@link #DEPTH} blocks under the surface (under the sea bed too),
 * given away only by the dirt it throws up and a rumble. It steers with a limited turn rate, so it swings wide and
 * loops back when the target dodges. Right under the target it stops and winds up for a moment (a burst of debris
 * and a dig sound: the warning), then bursts out of the ground. If nothing is within reach once it is out, it waits a
 * moment and dives again. It cannot go off until it is all the way out.
 */
public final class BurrowMotor implements SeekerMotor {
    /** How far under the surface it tunnels, in blocks: deep enough to pass under the target's feet unseen. */
    private static final double DEPTH = 1.6;
    /** How fast it drills down, in blocks per tick. */
    private static final double DIVE_SPEED = 0.07;
    /** Its fastest speed underground, in blocks per tick. */
    private static final double TOP_SPEED = 0.32;
    /** How much its speed may change each tick, so it gathers speed and slows down rather than lurching. */
    private static final double ACCELERATION = 0.02;
    /** How far it may turn each tick, in degrees; the limit that makes it swing wide when the target dodges. */
    private static final float TURN_DEGREES = 5.0F;
    /** Slows down while badly misaligned, so its turning circle tightens instead of orbiting the target. */
    private static final double MISALIGNED_SPEED = 0.35;
    /** How far it may rise or sink each tick to keep its depth under uneven ground. */
    private static final double MAX_CLIMB = 0.4;
    /** How close it has to be to right under the target, across the ground, to stop and come up. */
    private static final double AMBUSH_RANGE = 1.6;
    /** How long it winds up before bursting out, the target's warning. */
    private static final int WINDUP_TICKS = 16;
    /** How fast it rises out of the ground, in blocks per tick. */
    private static final double EMERGE_SPEED = 0.35;
    /** The upward speed it leaves the ground with, so it hops clear before landing. */
    private static final double POP = 0.45;
    /** How long it waits above ground for a target to come near before diving again. */
    private static final int SURFACED_TICKS = 30;
    /** The share of its pitch it keeps each tick as it tips level after diving in or bursting out. */
    private static final float LEVELING = 0.8F;
    /** How far above the ground it may be and still count as standing on it. */
    private static final double GROUND_SLACK = 0.05;

    /** Where it is in its cycle: drilling in, tunnelling, winding up under the target, coming out, and out. */
    private enum Phase {
        DIVE, TUNNEL, WINDUP, EMERGE, SURFACED
    }

    /** Where it is in its cycle. */
    private Phase phase = Phase.DIVE;
    /** Its speed underground, in blocks per tick. */
    private double speed;
    /** Ticks left of the wind-up or of the wait above ground. */
    private int timer;
    /** Its falling speed while it drops onto the ground: over a ledge before diving, or after bursting out. */
    private double fall;

    /** Moves it one tick through its current phase. */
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

    /** Only once it is all the way out of the ground. */
    @Override
    public boolean canDetonate() {
        // Not while emerging: a countdown would freeze it half-buried, where it cannot be defused.
        return phase == Phase.SURFACED;
    }

    /** Drills down nose first to its depth, after dropping onto the ground if it is not on it. */
    private void dive(SeekerBomb bomb, ServerLevel level) {
        double surface = surfaceY(level, bomb.getX(), bomb.getZ());
        if (bomb.getY() > surface + GROUND_SLACK) {
            // Over a drop (a ledge, a crater): fall to the ground first instead of drilling down through the air.
            bomb.noPhysics = false;
            fall = bomb.fall(fall);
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

    /** Steers toward the target at its depth, and winds up once right under it; slows to a halt without one. */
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
            bomb.setYRot(bomb.getYRot() + Math.clamp(difference, -TURN_DEGREES, TURN_DEGREES));
            wanted = TOP_SPEED * Math.max(MISALIGNED_SPEED, Math.cos(difference * Mth.DEG_TO_RAD));
        }
        speed += Math.clamp(wanted - speed, -ACCELERATION, ACCELERATION);
        double x = bomb.getX() - Mth.sin(bomb.getYRot() * Mth.DEG_TO_RAD) * speed;
        double z = bomb.getZ() + Mth.cos(bomb.getYRot() * Mth.DEG_TO_RAD) * speed;
        double depth = Math.max(surfaceY(level, x, z) - DEPTH, WorldBounds.minY(level) + 1.0);
        double y = bomb.getY() + Math.clamp(depth - bomb.getY(), -MAX_CLIMB, MAX_CLIMB);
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

    /** Throws up debris and rumbles for a moment before it comes out. */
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

    /** Rises nose up until it is out, then pops clear of the ground. */
    private void emerge(SeekerBomb bomb, ServerLevel level) {
        bomb.setXRot(-70.0F);
        bomb.setPos(bomb.getX(), bomb.getY() + EMERGE_SPEED, bomb.getZ());
        debris(bomb, level, 8, 0.3);
        if (bomb.getY() >= emergeY(bomb, level)) {
            rumble(bomb, level, 1.5F);
            bomb.noPhysics = false;
            fall = POP;
            timer = SURFACED_TICKS;
            phase = Phase.SURFACED;
        }
    }

    /** Lands and levels out, then dives again if no target came near enough to set off its countdown. */
    private void surfaced(SeekerBomb bomb) {
        fall = bomb.fall(fall);
        bomb.levelOut(LEVELING);
        if (--timer <= 0) {
            phase = Phase.DIVE;
        }
    }

    /**
     * The height a mob would stand at in this column: on top of the highest solid block, under any water and any
     * canopy, so it tunnels under the woods rather than through the treetops.
     */
    private static double surfaceY(ServerLevel level, double x, double z) {
        int blockX = Mth.floor(x);
        int blockZ = Mth.floor(z);
        return Math.min(level.getHeight(Heightmap.Types.OCEAN_FLOOR, blockX, blockZ),
            level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, blockX, blockZ));
    }

    /** How high it comes up under its target: to the surface, or lower to the target's own feet, in a house or a cave. */
    private static double emergeY(SeekerBomb bomb, ServerLevel level) {
        double surface = surfaceY(level, bomb.getX(), bomb.getZ());
        LivingEntity target = bomb.target();
        return target != null ? Math.min(surface, target.getY()) : surface;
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

    /** The break sound of whatever it is digging through, low and a little varied. */
    private static void rumble(SeekerBomb bomb, ServerLevel level, float volume) {
        BlockState ground = groundAbove(bomb, level);
        if (!ground.isAir()) {
            float pitch = 0.5F + level.getRandom().nextFloat() * 0.2F;
            //? if >=26.4 {
            /*ground.getSounds(level).breakSound()
                .ifPresent(sound -> level.playSound(null, bomb, sound, SoundSource.BLOCKS, volume, pitch));
            *///?} else {
            level.playSound(null, bomb, ground.getSoundType().getBreakSound(), SoundSource.BLOCKS, volume, pitch);
            //?}
        }
    }

    /** The top block of the ground above it, which its debris and rumble are made of. */
    private static BlockState groundAbove(SeekerBomb bomb, ServerLevel level) {
        int surface = (int) surfaceY(level, bomb.getX(), bomb.getZ());
        return level.getBlockState(BlockPos.containing(bomb.getX(), surface - 1, bomb.getZ()));
    }
}
