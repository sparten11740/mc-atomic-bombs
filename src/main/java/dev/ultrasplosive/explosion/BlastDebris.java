package dev.ultrasplosive.explosion;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Hurls chunks of the ground from around the crater's edge as falling blocks. They arc outward, hurt whatever
 * they land on and pile up as rubble beyond the rim.
 */
public final class BlastDebris {
    private static final int THROW_TICKS = 40;
    private static final int PIECES_PER_TICK = 5;
    private static final int MAX_PIECES_PER_BLAST = 320;
    private static final double CRATER_RADIUS = 60.0;
    private static final int MAX_ACTIVE = 4;
    private static final Map<ServerLevel, List<Throw>> ACTIVE = new IdentityHashMap<>();

    private BlastDebris() {
    }

    public static void start(ServerLevel level, Vec3 center, NukeSettings settings) {
        List<Throw> throwsInLevel = ACTIVE.computeIfAbsent(level, ignored -> new ArrayList<>());
        if (throwsInLevel.size() < MAX_ACTIVE) {
            throwsInLevel.add(new Throw(center, settings));
        }
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        List<Throw> throwsInLevel = ACTIVE.get(level);
        if (throwsInLevel == null) {
            return;
        }
        for (Iterator<Throw> iterator = throwsInLevel.iterator(); iterator.hasNext();) {
            if (iterator.next().tick(level)) {
                iterator.remove();
            }
        }
        if (throwsInLevel.isEmpty()) {
            ACTIVE.remove(level);
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ACTIVE.remove(level);
        }
    }

    private static final class Throw {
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
            this.craterRadius = settings.scale(CRATER_RADIUS);
            // Bigger blasts throw more, but the entity count is capped: these are real entities with physics.
            double budget = Math.min(2.0, scale);
            this.piecesPerTick = (int) Math.ceil(PIECES_PER_TICK * budget);
            this.maxPieces = (int) (MAX_PIECES_PER_BLAST * budget / 2.0);
        }

        private boolean tick(ServerLevel level) {
            age++;
            RandomSource random = level.random;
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
                if (Math.abs(pos.getY() - center.y) > 24 || pos.getY() <= level.getMinBuildHeight()) {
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
