package dev.ultrasplosive.explosion;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import com.mojang.logging.LogUtils;
import dev.ultrasplosive.network.BlastFogPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

public final class CraterDestruction {
    private static final int RADIUS = 60;
    private static final int RIM_RADIUS = 68;
    private static final int DEPTH = 30;
        private static final int UPWARD_HEIGHT = 36;
    private static final int BLOCK_CHECKS_PER_TICK = 8192;
    private static final int BLOCK_REMOVALS_PER_TICK = 4096;
    private static final double WAVE_BLOCKS_PER_TICK = RIM_RADIUS / 20.0;
    private static final long WORK_BUDGET_NANOS = 25_000_000L;
    private static final int UPDATE_FLAGS = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<Column> COLUMNS = createColumns();
    private static final Map<ServerLevel, ArrayDeque<Crater>> ACTIVE = new IdentityHashMap<>();

    private CraterDestruction() {
    }

    public static void start(ServerLevel level, BlockPos center) {
        ACTIVE.computeIfAbsent(level, ignored -> new ArrayDeque<>()).add(new Crater(center.immutable()));
                sendFog(level, center, true);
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
            sendFog(level, crater.center, false);
            LOGGER.info("Nuke crater at {} finished: {} blocks removed, {} rim blocks placed, {} unloaded positions skipped, {} unbreakable blocks preserved",
                crater.center, crater.removedBlocks, crater.rimBlocks, crater.unloadedPositions, crater.unbreakableBlocks);
            queue.remove();
        }
        if (queue.isEmpty()) {
            ACTIVE.remove(level);
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ACTIVE.remove(level);
        }
    }

    private static void sendFog(ServerLevel level, BlockPos center, boolean active) {
        BlastFogPayload payload = new BlastFogPayload(center.getX(), center.getY(), center.getZ(), active);
        for (ServerPlayer player : level.players()) {
            if (player.position().distanceToSqr(center.getCenter()) <= 192.0 * 192.0) {
                PacketDistributor.sendToPlayer(player, payload);
            }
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
        private int y = Integer.MAX_VALUE;
        private int removedBlocks;
        private int rimBlocks;
        private int unloadedPositions;
        private int unbreakableBlocks;

        private Crater(BlockPos center) {
            this.center = center;
        }

        private boolean advance(ServerLevel level) {
            double waveRadius = Math.min(RIM_RADIUS, ++waveTicks * WAVE_BLOCKS_PER_TICK);
            long deadline = System.nanoTime() + WORK_BUDGET_NANOS;
            int checked = 0;
            int changed = 0;
            while (columnIndex < COLUMNS.size()
                && checked < BLOCK_CHECKS_PER_TICK
                && changed < BLOCK_REMOVALS_PER_TICK) {
                if ((checked & 63) == 0 && System.nanoTime() >= deadline) {
                    break;
                }
                Column column = COLUMNS.get(columnIndex);
                if (column.distanceSquared() > waveRadius * waveRadius) {
                    break;
                }

                if (column.distanceSquared() > RADIUS * RADIUS) {
                    if (changed + 6 > BLOCK_REMOVALS_PER_TICK) {
                        break;
                    }
                    int raised = raiseRim(level, column);
                    changed += raised;
                    rimBlocks += raised;
                    columnIndex++;
                    checked++;
                    continue;
                }

                double falloff = 1.0 - column.distanceSquared() / (double) (RADIUS * RADIUS);
                int depth = (int) Math.round(DEPTH * falloff);
                if (y == Integer.MAX_VALUE) {
                    y = center.getY() + Math.max(3, (int) Math.round(UPWARD_HEIGHT * falloff));
                }
                if (y < center.getY() - depth) {
                    columnIndex++;
                    y = Integer.MAX_VALUE;
                    continue;
                }

                BlockPos pos = new BlockPos(center.getX() + column.dx(), y, center.getZ() + column.dz());
                if (pos.getY() >= level.getMinBuildHeight()
                    && pos.getY() < level.getMaxBuildHeight()
                    && level.getWorldBorder().isWithinBounds(pos)) {
                    if (!level.isLoaded(pos)) {
                        unloadedPositions++;
                    } else {
                        BlockState state = level.getBlockState(pos);
                        if (!state.isAir()) {
                            if (state.getDestroySpeed(level, pos) < 0) {
                                unbreakableBlocks++;
                            } else if (level.setBlock(pos, Blocks.AIR.defaultBlockState(), UPDATE_FLAGS)) {
                                changed++;
                                removedBlocks++;
                            }
                        }
                    }
                }
                y--;
                checked++;
            }
            if (waveTicks % 200 == 0 && columnIndex < COLUMNS.size()) {
                LOGGER.info("Nuke crater at {} progress: {} / {} columns, {} blocks removed",
                    center, columnIndex, COLUMNS.size(), removedBlocks);
            }
            return columnIndex == COLUMNS.size();
        }

        private int raiseRim(ServerLevel level, Column column) {
            double distance = Math.sqrt(column.distanceSquared());
            int maxHeight = distance < RADIUS + 2 ? 5 : distance < RADIUS + 5 ? 3 : 1;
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
