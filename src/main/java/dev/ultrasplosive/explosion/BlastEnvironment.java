package dev.ultrasplosive.explosion;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * What ground zero is made of, measured once at detonation.
 *
 * @param waterFraction  share of the surface around ground zero that is water, 0 (dry land) to 1 (open sea).
 * @param submergedDepth blocks of water straight above the detonation point; 0 when the bomb sits in air.
 */
public record BlastEnvironment(double waterFraction, int submergedDepth) {
    public static final BlastEnvironment DRY = new BlastEnvironment(0.0, 0);
    private static final int SAMPLES = 64;
    private static final double SAMPLE_RADIUS = 0.5;
    private static final int MAX_DEPTH = 64;
    private static final double CRATER_RADIUS = 60.0;

    public static BlastEnvironment measure(ServerLevel level, Vec3 center, NukeSettings settings) {
        double radius = settings.scale(CRATER_RADIUS) * SAMPLE_RADIUS;
        int wet = 0;
        int counted = 0;
        for (int i = 0; i < SAMPLES; i++) {
            // Sunflower spread for an even sample of the disc.
            double distance = radius * Math.sqrt((i + 0.5) / SAMPLES);
            double angle = i * 2.399963;
            BlockPos probe = BlockPos.containing(center.x + Math.cos(angle) * distance, center.y, center.z + Math.sin(angle) * distance);
            if (!level.isLoaded(probe)) {
                continue;
            }
            counted++;
            int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING, probe.getX(), probe.getZ());
            if (level.getFluidState(new BlockPos(probe.getX(), surface - 1, probe.getZ())).is(FluidTags.WATER)) {
                wet++;
            }
        }
        int depth = 0;
        BlockPos.MutableBlockPos up = BlockPos.containing(center).mutable();
        while (depth < MAX_DEPTH && level.isLoaded(up) && level.getFluidState(up).is(FluidTags.WATER)) {
            depth++;
            up.move(0, 1, 0);
        }
        return new BlastEnvironment(counted == 0 ? 0.0 : Mth.clamp(wet / (double) counted, 0.0, 1.0), depth);
    }

    public boolean wet() {
        return waterFraction > 0.15;
    }

    public boolean submerged() {
        return submergedDepth > 0;
    }
}
