package dev.atomicbombs.detonation.blast;

import dev.atomicbombs.detonation.BlastScale;
import dev.atomicbombs.detonation.LevelTasks;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.util.WorldBounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Hurls chunks of the ground from around the crater's edge as falling blocks. They arc outward, hurt whatever
 * they land on and pile up as rubble beyond the rim.
 */
public final class BlastDebris {
    private static final int THROW_TICKS = 40;
    private static final int PIECES_PER_TICK = 5;
    private static final int MAX_PIECES_PER_BLAST = 320;
    private static final int MAX_ACTIVE = 4;
    private static final LevelTasks<Throw> THROWS = LevelTasks.concurrent(MAX_ACTIVE);

    private BlastDebris() {
    }

    /** How many are running in a level. */
    public static int running(ServerLevel level) {
        return THROWS.count(level);
    }

    public static void start(ServerLevel level, Vec3 center, NukeSettings settings) {
        THROWS.add(level, new Throw(center, settings));
    }

    private static final class Throw implements LevelTasks.Task {
        private final Vec3 center;
        private final double craterRadius;
        private final int piecesPerTick;
        private final int maxPieces;
        private final double scale;
        private int age;
        private int pieces;

        private Throw(Vec3 center, NukeSettings settings) {
            this.center = center;
            this.scale = settings.yield();
            this.craterRadius = settings.scale((double) BlastScale.CRATER_RADIUS);
            // Bigger blasts throw more, but the entity count is capped: these are real entities with physics.
            double budget = Math.min(2.0, scale);
            this.piecesPerTick = (int) Math.ceil(PIECES_PER_TICK * budget);
            this.maxPieces = (int) (MAX_PIECES_PER_BLAST * budget / 2.0);
        }

        @Override
        public boolean tick(ServerLevel level) {
            age++;
            RandomSource random = level.getRandom();
            for (int i = 0; i < piecesPerTick && pieces < maxPieces; i++) {
                // Sample the ground around the crater's edge: inside it is vapour, and for big yields the bowl is
                // cut out in the very first tick, so there would be nothing left there to throw.
                double distance = craterRadius * (0.85 + 0.4 * random.nextDouble());
                double angle = random.nextDouble() * Mth.TWO_PI;
                double x = center.x + Math.cos(angle) * distance;
                double z = center.z + Math.sin(angle) * distance;
                BlockPos probe = BlockPos.containing(x, center.y, z);
                if (!level.isLoaded(probe)) {
                    continue;
                }
                int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING, probe.getX(), probe.getZ());
                BlockPos pos = new BlockPos(probe.getX(), surface - 1, probe.getZ());
                // Whatever the ground's height there: a blast on a hilltop throws the hill.
                if (pos.getY() <= WorldBounds.minY(level)) {
                    continue;
                }
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                    || !state.isSolidRender(level, pos) || state.getDestroySpeed(level, pos) < 0) {
                    continue;
                }
                FallingBlockEntity falling = FallingBlockEntity.fall(level, pos, state);
                double outward = (0.7 + 0.9 * random.nextDouble()) * Math.sqrt(scale);
                double upward = 0.9 + 1.1 * random.nextDouble();
                falling.setDeltaMovement(Math.cos(angle) * outward, upward, Math.sin(angle) * outward);
                falling.setHurtsEntities(2.0F, 40);
                falling.dropItem = false;
                pieces++;
            }
            return age >= THROW_TICKS || pieces >= maxPieces;
        }
    }
}
