package dev.ultrasplosive.explosion;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

public final class CraterDestruction {
    private static final int RADIUS = 30;
    private static final int RIM_RADIUS = 34;
    private static final int DEPTH = 10;
    private static final int BLOCK_CHECKS_PER_TICK = 512;
    private static final int BLOCK_REMOVALS_PER_TICK = 256;
    private static final double WAVE_BLOCKS_PER_TICK = 0.5;
    private static final int UPDATE_FLAGS = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;
    private static final List<Column> COLUMNS = createColumns();
    private static final Map<ServerLevel, ArrayDeque<Crater>> ACTIVE = new IdentityHashMap<>();

    private CraterDestruction() {
    }

    public static void start(ServerLevel level, BlockPos center) {
        ACTIVE.computeIfAbsent(level, ignored -> new ArrayDeque<>()).add(new Crater(center.immutable()));
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ArrayDeque<Crater> queue = ACTIVE.get(level);
        if (queue == null) {
            return;
        }

        Crater crater = queue.peek();
        if (crater != null && crater.advance(level)) {
            queue.remove();
        }
        if (queue.isEmpty()) {
            ACTIVE.remove(level);
        }
    }

    private static List<Column> createColumns() {
        List<Column> columns = new ArrayList<>();
        for (int dx = -RIM_RADIUS; dx <= RIM_RADIUS; dx++) {
            for (int dz = -RIM_RADIUS; dz <= RIM_RADIUS; dz++) {
                int distanceSquared = dx * dx + dz * dz;
                if (distanceSquared <= RIM_RADIUS * RIM_RADIUS) {
                    columns.add(new Column(dx, dz, distanceSquared));
                }
            }
        }
        columns.sort(Comparator.comparingInt(Column::distanceSquared));
        return List.copyOf(columns);
    }

    private record Column(int dx, int dz, int distanceSquared) {
    }

    private static final class Crater {
        private final BlockPos center;
        private int columnIndex;
        private int waveTicks;
        private int y;

        private Crater(BlockPos center) {
            this.center = center;
            this.y = center.getY() + 3;
        }

        private boolean advance(ServerLevel level) {
            double waveRadius = Math.min(RIM_RADIUS, ++waveTicks * WAVE_BLOCKS_PER_TICK);
            int checked = 0;
            int changed = 0;
            while (columnIndex < COLUMNS.size()
                && checked < BLOCK_CHECKS_PER_TICK
                && changed < BLOCK_REMOVALS_PER_TICK) {
                Column column = COLUMNS.get(columnIndex);
                if (column.distanceSquared() > waveRadius * waveRadius) {
                    break;
                }

                if (column.distanceSquared() > RADIUS * RADIUS) {
                    if (changed + 4 > BLOCK_REMOVALS_PER_TICK) {
                        break;
                    }
                    changed += raiseRim(level, column);
                    columnIndex++;
                    checked++;
                    continue;
                }

                int depth = (int) Math.round(DEPTH * (1.0 - column.distanceSquared() / (double) (RADIUS * RADIUS)));
                if (y < center.getY() - depth) {
                    columnIndex++;
                    y = center.getY() + 3;
                    continue;
                }

                BlockPos pos = center.offset(column.dx(), y, column.dz());
                if (pos.getY() >= level.getMinBuildHeight()
                    && pos.getY() < level.getMaxBuildHeight()
                    && level.isLoaded(pos)
                    && level.getWorldBorder().isWithinBounds(pos)) {
                    BlockState state = level.getBlockState(pos);
                    if (!state.isAir() && state.getDestroySpeed(level, pos) >= 0) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), UPDATE_FLAGS);
                        changed++;
                    }
                }
                y--;
                checked++;
            }
            return columnIndex == COLUMNS.size();
        }

        private int raiseRim(ServerLevel level, Column column) {
            double distance = Math.sqrt(column.distanceSquared());
            int maxHeight = distance < 31.5 ? 3 : distance < 33.0 ? 2 : 1;
            int variation = Math.floorMod(center.getX() * 31 + center.getZ() * 17 + column.dx() * 11 + column.dz() * 7, 5) == 0 ? 1 : 0;
            int height = Math.max(1, maxHeight - variation);

            for (int surfaceY = center.getY() + 2; surfaceY >= center.getY() - 5; surfaceY--) {
                BlockPos surface = new BlockPos(center.getX() + column.dx(), surfaceY, center.getZ() + column.dz());
                if (!level.isLoaded(surface) || !level.getWorldBorder().isWithinBounds(surface)) {
                    return 0;
                }
                BlockState top = level.getBlockState(surface);
                if (!isTerrain(top) || !top.isSolidRender(level, surface) || top.getDestroySpeed(level, surface) < 0) {
                    continue;
                }

                for (int step = 1; step <= height; step++) {
                    BlockPos destination = surface.above(step);
                    if (destination.getY() >= level.getMaxBuildHeight() || !level.isLoaded(destination)
                        || !level.getWorldBorder().isWithinBounds(destination)) {
                        return 0;
                    }
                    BlockState existing = level.getBlockState(destination);
                    if (!existing.isAir() && (!existing.canBeReplaced() || !existing.getFluidState().isEmpty() || existing.hasBlockEntity())) {
                        return 0;
                    }
                }

                BlockState below = level.getBlockState(surface.below());
                BlockState fill = isTerrain(below) ? below : Blocks.DIRT.defaultBlockState();
                level.setBlock(surface, fill, UPDATE_FLAGS);
                for (int step = 1; step < height; step++) {
                    level.setBlock(surface.above(step), fill, UPDATE_FLAGS);
                }
                level.setBlock(surface.above(height), top, UPDATE_FLAGS);
                return height + 1;
            }
            return 0;
        }
    }

    private static boolean isTerrain(BlockState state) {
        return state.is(BlockTags.DIRT)
            || state.is(BlockTags.BASE_STONE_OVERWORLD)
            || state.is(BlockTags.SAND)
            || state.is(BlockTags.TERRACOTTA)
            || state.is(Blocks.GRAVEL)
            || state.is(Blocks.SNOW_BLOCK);
    }
}
