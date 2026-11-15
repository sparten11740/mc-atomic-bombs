package dev.atomicbombs.detonation.terrain;

import com.mojang.logging.LogUtils;
import dev.atomicbombs.detonation.BlastChunks;
import dev.atomicbombs.detonation.BlastSavedData;
import dev.atomicbombs.detonation.BlastScale;
import dev.atomicbombs.detonation.LevelTasks;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.network.BlastFogPayload;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.util.Nbt;
import dev.atomicbombs.util.WorldBounds;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Digs the crater over several ticks as an expanding wave from ground zero, raises a rim of displaced terrain
 * around it and fuses sand into glass: the bowl's surface, the rim and a fading ring beyond it, the way desert
 * tests left trinitite behind.
 */
public final class CraterDestruction {
    // Sizes for yield 1.0; everything scales with NukeSettings.yield.
    private static final int RADIUS = BlastScale.CRATER_RADIUS;
    private static final int RIM_WIDTH = 8;
    private static final int GLAZE_WIDTH = 18;
    /**
     * Beyond the glass, the thermal pulse scorches the ground: grass to bare dirt, plants and snow gone, leaves
     * stripped, thinning with distance. Ground the fireball could not see keeps its cover, which leaves the
     * silhouettes of trunks, walls and rocks printed on the land, the way shadows were burned into Hiroshima.
     */
    private static final int SCORCH_WIDTH = 28;
    private static final int DEPTH = BlastScale.CRATER_DEPTH;
    private static final int UPWARD_HEIGHT = 36;
    private static final int BLOCK_CHECKS_PER_TICK = 8192;
    private static final int BLOCK_REMOVALS_PER_TICK = 4096;
    private static final int WAVE_TICKS = 20;
    /** How long a crater waits for its ground to load, and how often it looks. */
    private static final int MAX_FOOTPRINT_WAIT_TICKS = 20 * 30;
    private static final int FOOTPRINT_CHECK_TICKS = 10;
    /**
     * Craters at least this wide are not dug block by block along the wave; the bowl is cut out of the chunk
     * sections directly, a few chunks per tick nearest first (a yield-3 crater is ten million blocks, which the
     * animated path would take minutes over). The rim and glass still follow as a wave, with a bigger block budget.
     * The regular Fat Man (NukeSettings.DEFAULT) is sized to stay just short of it.
     */
    private static final int INSTANT_RADIUS = 80;
    private static final int INSTANT_BUDGET_MULTIPLIER = 4;
    /** Chunks cut per tick at most; the time budget usually stops it sooner. */
    private static final int INSTANT_CHUNKS_PER_TICK = 24;
    /**
     * A cut chunk is resent this many ticks later, once the light engine has caught up on it, so players get it
     * with settled light in one packet instead of a dark chunk followed by a stream of light updates.
     */
    private static final int INSTANT_RESEND_DELAY_TICKS = 4;
    // Ground zero is molten: magma covers most of the floor at the centre and thins out toward half the radius,
    // with a few lava pools in the deepest part. Shares are per thousand floor blocks.
    private static final double MAGMA_EXTENT = 0.5;
    private static final int MAGMA_SHARE_AT_CENTER = 450;
    private static final double LAVA_EXTENT = 0.2;
    private static final int LAVA_SHARE = 25;
    /** Wall time per tick, whatever the crater size: larger craters get more blocks per tick, never more time. */
    private static final long WORK_BUDGET_NANOS = 15_000_000L;
    private static final int UPDATE_FLAGS = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;
    /**
     * Inside the bowl a removed block's neighbours are removed too, a tick or two later, so telling them about it
     * is wasted work. Only the bowl's outer wall and each column's top block notify their neighbours, so the
     * terrain around the crater (water, sand, torches on the edge) still reacts.
     */
    private static final int INTERIOR_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final Logger LOGGER = LogUtils.getLogger();
    /**
     * Columns around ground zero, nearest first, each packed as two signed 16-bit offsets. One table serves every
     * crater: a smaller crater uses its front part. It only grows, to the largest crater seen.
     */
    private static int[] columnOrder = new int[0];
    private static int columnOrderRadius = -1;
    /** Craters are dug one after another: each gets the whole work budget while it runs. */
    private static final LevelTasks<Crater> CRATERS = LevelTasks.queued();

    private CraterDestruction() {
    }

    /** How many are running in a level. */
    public static int running(ServerLevel level) {
        return CRATERS.count(level);
    }

    /** How far from ground zero a crater changes the ground: to the outer edge of its scorch band. */
    public static int reach(NukeSettings settings) {
        return settings.scale(RADIUS) + settings.scale(RIM_WIDTH) + settings.scale(GLAZE_WIDTH) + settings.scale(SCORCH_WIDTH);
    }

    public static void start(ServerLevel level, BlockPos center, NukeSettings settings) {
        Crater crater = new Crater(center.immutable(), settings);
        crater.fogNearby(level);
        CRATERS.add(level, crater);
    }

    /** The level's craters still being dug, for {@link BlastSavedData}. */
    public static ListTag save(ServerLevel level) {
        ListTag list = new ListTag();
        for (Crater crater : CRATERS.in(level)) {
            list.add(crater.save());
        }
        return list;
    }

    public static void load(ServerLevel level, List<CompoundTag> list) {
        for (CompoundTag tag : list) {
            CRATERS.add(level, Crater.load(tag));
        }
    }


    /** The shared column table, grown to cover `radius` if it does not already. */
    private static int[] columnOrder(int radius) {
        if (radius > columnOrderRadius) {
            long[] keyed = new long[(2 * radius + 1) * (2 * radius + 1)];
            int count = 0;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    int distanceSquared = dx * dx + dz * dz;
                    if (distanceSquared <= radius * radius) {
                        keyed[count++] = (long) distanceSquared << 32 | ((dx & 0xFFFF) << 16 | (dz & 0xFFFF)) & 0xFFFFFFFFL;
                    }
                }
            }
            Arrays.sort(keyed, 0, count);
            int[] order = new int[count];
            for (int i = 0; i < count; i++) {
                order[i] = (int) keyed[i];
            }
            columnOrder = order;
            columnOrderRadius = radius;
        }
        return columnOrder;
    }

    /** How many entries at the front of a column table lie within `radius`. */
    private static int countWithin(int[] order, int radius) {
        int limit = radius * radius;
        int low = 0;
        int high = order.length;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (Column.of(order[mid]).distanceSquared() <= limit) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }

    private record Column(int dx, int dz, int distanceSquared) {
        static Column of(int packed) {
            int dx = packed >> 16;
            int dz = (short) packed;
            return new Column(dx, dz, dx * dx + dz * dz);
        }
    }

    /** What a crater changed, for the debug log once it is done. */
    private static final class Stats {
        private int removedBlocks;
        private int rimBlocks;
        private int glassBlocks;
        private int magmaBlocks;
        private int lavaBlocks;
        private int scorchedBlocks;
        private int shadowedColumns;
        private int unloadedPositions;
        private int unbreakableBlocks;

        @Override
        public String toString() {
            return removedBlocks + " blocks removed, " + rimBlocks + " rim blocks placed, " + glassBlocks + " sand fused to glass, "
                + magmaBlocks + " magma and " + lavaBlocks + " lava placed, " + scorchedBlocks + " blocks scorched ("
                + shadowedColumns + " columns kept in shadow), " + unloadedPositions + " unloaded positions skipped, "
                + unbreakableBlocks + " unbreakable blocks preserved";
        }
    }

    private static final class Crater implements LevelTasks.Task {
        private final BlockPos center;
        private final NukeSettings settings;
        private final int radius;
        private final int rimRadius;
        private final int glazeRadius;
        private final int scorchRadius;
        private final int depth;
        private final int upwardHeight;
        private final double waveBlocksPerTick;
        private final int[] columns;
        private final int columnCount;
        private final boolean instant;
        /** Instant craters: the chunks the bowl spans, nearest first, and how many have been cut so far. */
        private final long[] bowlChunks;
        private int bowlChunkIndex;
        private final ArrayDeque<PendingResend> pendingResends = new ArrayDeque<>();
        private final Vec3 fireball;
        private int columnIndex;
        private int waveTicks;
        private int y = Integer.MAX_VALUE;
        /** The y the current column started at; its first block is the top of the cut and updates neighbours. */
        private int columnTop;
        private final Stats stats = new Stats();
        private int footprintTicks;
        private boolean footprintLoaded;
        /** Players who have been sent this crater's dust fog. */
        private final Set<ServerPlayer> fogged = Collections.newSetFromMap(new IdentityHashMap<>());

        /**
         * The crater's progress: where the sweep and the bowl cut have got to. Chunks still waiting to be resent
         * are not kept, since players get every chunk afresh when they rejoin; the finishing statistics restart.
         */
        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("center", center.asLong());
            tag.put("settings", settings.save(new CompoundTag()));
            tag.putInt("bowlChunk", bowlChunkIndex);
            tag.putInt("column", columnIndex);
            tag.putInt("waveTicks", waveTicks);
            tag.putInt("y", y);
            tag.putInt("columnTop", columnTop);
            return tag;
        }

        private static Crater load(CompoundTag tag) {
            Crater crater = new Crater(BlockPos.of(Nbt.getLong(tag, "center")), NukeSettings.load(Nbt.getCompound(tag, "settings")));
            crater.bowlChunkIndex = Mth.clamp(Nbt.getInt(tag, "bowlChunk"), 0, crater.bowlChunks.length);
            crater.columnIndex = Mth.clamp(Nbt.getInt(tag, "column"), 0, crater.columnCount);
            crater.waveTicks = Nbt.getInt(tag, "waveTicks");
            crater.y = Nbt.getInt(tag, "y");
            crater.columnTop = Nbt.getInt(tag, "columnTop");
            return crater;
        }

        private Crater(BlockPos center, NukeSettings settings) {
            this.center = center;
            this.settings = settings;
            this.radius = settings.scale(RADIUS);
            this.rimRadius = radius + settings.scale(RIM_WIDTH);
            this.glazeRadius = rimRadius + settings.scale(GLAZE_WIDTH);
            this.depth = Math.max(4, settings.scale(DEPTH));
            this.upwardHeight = settings.scale(UPWARD_HEIGHT);
            this.scorchRadius = glazeRadius + settings.scale(SCORCH_WIDTH);
            this.waveBlocksPerTick = scorchRadius / (double) WAVE_TICKS;
            this.columns = columnOrder(scorchRadius);
            this.columnCount = countWithin(columns, scorchRadius);
            this.instant = radius >= INSTANT_RADIUS;
            this.bowlChunks = instant ? chunksNearestFirst(center, radius) : new long[0];
            // An instant crater's bowl is cut chunk by chunk; the sweep starts at the first column past it.
            this.columnIndex = instant ? countWithin(columns, radius) : 0;
            // The fireball is taken to hang about one crater radius up, which keeps the burn shadows compact.
            this.fireball = Vec3.atCenterOf(center).add(0, Math.max(20.0, radius), 0);
        }

        /** Every chunk the bowl reaches into, as ChunkPos longs sorted by distance from ground zero. */
        private static long[] chunksNearestFirst(BlockPos center, int radius) {
            int chunkX0 = SectionPos.blockToSectionCoord(center.getX() - radius);
            int chunkX1 = SectionPos.blockToSectionCoord(center.getX() + radius);
            int chunkZ0 = SectionPos.blockToSectionCoord(center.getZ() - radius);
            int chunkZ1 = SectionPos.blockToSectionCoord(center.getZ() + radius);
            List<ChunkPos> chunks = new ArrayList<>();
            for (int chunkX = chunkX0; chunkX <= chunkX1; chunkX++) {
                for (int chunkZ = chunkZ0; chunkZ <= chunkZ1; chunkZ++) {
                    chunks.add(new ChunkPos(chunkX, chunkZ));
                }
            }
            ChunkPos middle = new ChunkPos(center);
            chunks.sort(Comparator.comparingInt(chunk -> chunk.distanceSquared(middle)));
            return chunks.stream().mapToLong(ChunkPos::toLong).toArray();
        }

        /**
         * A crater waits for its ground to load rather than sweeping through unloaded chunks and skipping them: with
         * nobody around, restored with its level, or left behind by a player the blast threw clear. Craters queued
         * behind it are dug in the meantime. Not for ever: past the wait it digs what there is, though never without
         * ground zero.
         */
        @Override
        public boolean waiting(ServerLevel level) {
            // Asked every tick until the crater is done, waiting or digging, so its footprint is kept loaded here.
            if (footprintTicks++ % BlastChunks.RENEW_TICKS == 0) {
                BlastChunks.keepFootprintLoaded(level, center, settings);
            }
            if (!footprintLoaded) {
                footprintLoaded = footprintTicks > MAX_FOOTPRINT_WAIT_TICKS
                    || footprintTicks % FOOTPRINT_CHECK_TICKS == 1 && BlastChunks.isFootprintLoaded(level, center, settings);
            }
            return !footprintLoaded || !level.isLoaded(center);
        }

        @Override
        public boolean tick(ServerLevel level) {
            if (!advance(level)) {
                if (waveTicks % 20 == 0) {
                    fogNearby(level);
                }
                return false;
            }
            clearFog(level);
            LOGGER.debug("Nuke crater at {} finished: {}", center, stats);
            return true;
        }

        /**
         * Dust hangs over the crater while it is dug. Anyone who comes within reach, logs back in or returns from
         * another dimension while it does is sent it too.
         */
        private void fogNearby(ServerLevel level) {
            fogged.removeIf(player -> player.isRemoved() || player.level() != level);
            double reach = settings.scale(BlastScale.LINGER_VIEW_DISTANCE);
            for (ServerPlayer player : level.players()) {
                if (player.position().distanceToSqr(Vec3.atCenterOf(center)) <= reach * reach && fogged.add(player)) {
                    Platform.sendToPlayer(player, fogPayload(true));
                }
            }
        }

        /** The dust settles for everyone who had it, including those who have since walked out of reach. */
        private void clearFog(ServerLevel level) {
            for (ServerPlayer player : fogged) {
                if (!player.isRemoved() && player.level() == level) {
                    Platform.sendToPlayer(player, fogPayload(false));
                }
            }
            fogged.clear();
        }

        private BlastFogPayload fogPayload(boolean active) {
            return new BlastFogPayload(center.getX(), center.getY(), center.getZ(), (float) settings.yield(), active);
        }

        private boolean advance(ServerLevel level) {
            long deadline = System.nanoTime() + WORK_BUDGET_NANOS;
            if (bowlChunkIndex < bowlChunks.length) {
                digInstant(level, deadline);
            }
            resendCutChunks(level);
            int multiplier = instant ? INSTANT_BUDGET_MULTIPLIER : 1;
            // The sweep has to reach the scorch ring, the outermost columns in the list, or the task never ends.
            double waveRadius = Math.min(scorchRadius, ++waveTicks * waveBlocksPerTick);
            int checked = 0;
            int changed = 0;
            while (columnIndex < columnCount
                && checked < BLOCK_CHECKS_PER_TICK * multiplier
                && changed < BLOCK_REMOVALS_PER_TICK * multiplier) {
                if ((checked & 63) == 0 && System.nanoTime() >= deadline) {
                    break;
                }
                Column column = Column.of(columns[columnIndex]);
                if (column.distanceSquared() > waveRadius * waveRadius) {
                    break;
                }
                // Columns are nearest first, so the bands come in order: bowl, then rim, then glass and scorch.
                if (column.distanceSquared() > rimRadius * rimRadius) {
                    changed += glazeOrScorch(level, column);
                    columnIndex++;
                    checked += 8;
                } else if (column.distanceSquared() > radius * radius) {
                    if (changed + 6 > BLOCK_REMOVALS_PER_TICK * multiplier) {
                        break;
                    }
                    int raised = raiseRim(level, column);
                    changed += raised;
                    stats.rimBlocks += raised;
                    columnIndex++;
                    checked++;
                } else {
                    changed += digStep(level, column);
                    checked++;
                }
            }
            if (waveTicks % 200 == 0 && columnIndex < columnCount) {
                LOGGER.debug("Nuke crater at {} progress: {} / {} columns, {} blocks removed",
                    center, columnIndex, columnCount, stats.removedBlocks);
            }
            return columnIndex == columnCount && bowlChunkIndex == bowlChunks.length && pendingResends.isEmpty();
        }

        /**
         * One step down the bowl column being dug: removes the block at the cursor, or once the column is through
         * to the bottom, dresses the new floor and moves on to the next column. Returns the blocks changed.
         */
        private int digStep(ServerLevel level, Column column) {
            int columnX = center.getX() + column.dx();
            int columnZ = center.getZ() + column.dz();
            if (y == Integer.MAX_VALUE) {
                y = cutTop(column.distanceSquared());
                columnTop = y;
            }
            int bottom = cutBottom(column.distanceSquared());
            if (y < bottom) {
                wakeEdgeFluids(level, columnX, columnZ, columnTop, bottom);
                // The block now forming the bowl's surface turns molten near ground zero or fuses if it is sand.
                int dressed = dressFloor(level, new BlockPos(columnX, y, columnZ), column.distanceSquared());
                columnIndex++;
                y = Integer.MAX_VALUE;
                return dressed;
            }
            int cleared = clearBlock(level, new BlockPos(columnX, y, columnZ), column);
            y--;
            return cleared;
        }

        /** Digs one block out of the bowl; returns 1 if it changed. */
        private int clearBlock(ServerLevel level, BlockPos pos, Column column) {
            if (!WorldBounds.contains(level, pos)) {
                return 0;
            }
            if (!level.isLoaded(pos)) {
                stats.unloadedPositions++;
                return 0;
            }
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                return 0;
            }
            if (state.getDestroySpeed(level, pos) < 0) {
                stats.unbreakableBlocks++;
                return 0;
            }
            boolean wall = pos.getY() == columnTop || column.distanceSquared() > (radius - 2) * (radius - 2);
            if (!level.setBlock(pos, Blocks.AIR.defaultBlockState(), wall ? UPDATE_FLAGS : INTERIOR_FLAGS)) {
                return 0;
            }
            stats.removedBlocks++;
            return 1;
        }

        private record PendingResend(LevelChunk chunk, int dueTick) {
        }

        /** Sends the cut chunks whose light has had time to settle to everyone who has them loaded. */
        private void resendCutChunks(ServerLevel level) {
            ChunkMap chunkMap = level.getChunkSource().chunkMap;
            while (!pendingResends.isEmpty() && pendingResends.peek().dueTick() <= waveTicks) {
                LevelChunk chunk = pendingResends.poll().chunk();
                Packet<?> packet = new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null);
                for (ServerPlayer player : chunkMap.getPlayers(chunk.getPos(), false)) {
                    player.connection.send(packet);
                }
            }
        }

        /**
         * Cuts the bowl out of the loaded chunks' sections, a few chunks per tick, nearest first. Going through the
         * sections skips per-block neighbour updates, lighting and packets; afterwards each chunk's heightmaps are
         * rebuilt, the light engine is told which sections emptied and asked to re-check the top of every column
         * (sky light then floods down the air on its own), and the chunk is queued to be resent whole, which is far
         * smaller than millions of single block updates.
         */
        private void digInstant(ServerLevel level, long deadline) {
            for (int cut = 0; cut < INSTANT_CHUNKS_PER_TICK && bowlChunkIndex < bowlChunks.length; cut++) {
                if (cut > 0 && System.nanoTime() >= deadline) {
                    break;
                }
                long chunkKey = bowlChunks[bowlChunkIndex++];
                LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey));
                if (chunk == null) {
                    stats.unloadedPositions += 256;
                    continue;
                }
                cutChunk(level, chunk);
            }
            if (bowlChunkIndex == bowlChunks.length) {
                LOGGER.debug("Nuke crater at {} bowl cut: {} blocks removed across {} chunks", center, stats.removedBlocks, bowlChunks.length);
            }
        }

        /** Cuts the bowl out of one chunk; if anything changed, the chunk is refreshed and queued to be resent. */
        private void cutChunk(ServerLevel level, LevelChunk chunk) {
            List<BlockPos> lightChecks = new ArrayList<>();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            boolean changed = false;
            for (int localX = 0; localX < 16; localX++) {
                for (int localZ = 0; localZ < 16; localZ++) {
                    changed |= cutColumn(level, chunk, localX, localZ, pos, lightChecks);
                }
            }
            if (!changed) {
                return;
            }
            pendingResends.add(new PendingResend(chunk, waveTicks + INSTANT_RESEND_DELAY_TICKS));
            chunk.setUnsaved(true);
            refresh(level, chunk, lightChecks);
        }

        /**
         * Cuts one column of the bowl straight out of the chunk's sections and dresses its new floor. Records the
         * column's top for the light engine; returns whether anything changed.
         */
        private boolean cutColumn(
            ServerLevel level, LevelChunk chunk, int localX, int localZ, BlockPos.MutableBlockPos pos, List<BlockPos> lightChecks
        ) {
            int x = chunk.getPos().getBlockX(localX);
            int z = chunk.getPos().getBlockZ(localZ);
            int dx = x - center.getX();
            int dz = z - center.getZ();
            int distanceSquared = dx * dx + dz * dz;
            if (distanceSquared > radius * radius || !level.getWorldBorder().isWithinBounds(pos.set(x, center.getY(), z))) {
                return false;
            }
            int minY = WorldBounds.minY(level);
            int maxY = WorldBounds.maxYExclusive(level);
            int top = Math.min(maxY - 1, cutTop(distanceSquared));
            int bottom = Math.max(minY, cutBottom(distanceSquared));
            boolean changed = false;
            for (int y = top; y >= bottom; y--) {
                LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
                BlockState state = section.getBlockState(localX, y & 15, localZ);
                if (state.isAir()) {
                    continue;
                }
                pos.set(x, y, z);
                if (state.getDestroySpeed(level, pos) < 0) {
                    stats.unbreakableBlocks++;
                    continue;
                }
                if (state.hasBlockEntity()) {
                    chunk.removeBlockEntity(pos);
                }
                section.setBlockState(localX, y & 15, localZ, Blocks.AIR.defaultBlockState(), false);
                stats.removedBlocks++;
                changed = true;
            }
            // The new bowl surface: molten near ground zero, glass where it was sand.
            int floorY = bottom - 1;
            if (floorY >= minY) {
                LevelChunkSection floor = chunk.getSection(chunk.getSectionIndex(floorY));
                BlockState dressed = floorDressing(floor.getBlockState(localX, floorY & 15, localZ), pos.set(x, floorY, z), distanceSquared, level);
                if (dressed != null) {
                    floor.setBlockState(localX, floorY & 15, localZ, dressed, false);
                    changed = true;
                }
            }
            lightChecks.add(new BlockPos(x, top, z));
            if (changed) {
                wakeEdgeFluids(level, x, z, top, bottom);
            }
            return changed;
        }

        /** The highest y the bowl cuts in a column this far (squared) from ground zero. */
        private int cutTop(int distanceSquared) {
            double falloff = 1.0 - distanceSquared / (double) (radius * radius);
            return center.getY() + Math.max(3, (int) Math.round(upwardHeight * falloff));
        }

        /** The lowest y the bowl cuts in a column this far (squared) from ground zero. */
        private int cutBottom(int distanceSquared) {
            double falloff = 1.0 - distanceSquared / (double) (radius * radius);
            return center.getY() - (int) Math.round(depth * falloff);
        }

        /**
         * Sets flowing whatever water (or lava) the bowl now borders in this column, as it would if the blocks had
         * been dug by hand. The bowl is cut without neighbour updates, so fluid along its sloped sides and above it
         * would otherwise hang in place as walls. The bowl's shape tells where its sides are: only positions beside
         * this column that the neighbouring column's cut does not cover, and the one above its top, are checked.
         */
        private void wakeEdgeFluids(ServerLevel level, int x, int z, int top, int bottom) {
            wakeFluid(level, new BlockPos(x, top + 1, z));
            for (Direction side : Direction.Plane.HORIZONTAL) {
                int neighbourX = x + side.getStepX();
                int neighbourZ = z + side.getStepZ();
                int dx = neighbourX - center.getX();
                int dz = neighbourZ - center.getZ();
                int distanceSquared = dx * dx + dz * dz;
                boolean inBowl = distanceSquared <= radius * radius;
                int neighbourTop = inBowl ? cutTop(distanceSquared) : Integer.MIN_VALUE;
                int neighbourBottom = inBowl ? cutBottom(distanceSquared) : Integer.MAX_VALUE;
                for (int y = bottom; y <= top; y++) {
                    if (y > neighbourTop || y < neighbourBottom) {
                        wakeFluid(level, new BlockPos(neighbourX, y, neighbourZ));
                    }
                }
            }
        }

        private static void wakeFluid(ServerLevel level, BlockPos pos) {
            if (!WorldBounds.contains(level, pos) || !level.isLoaded(pos)) {
                return;
            }
            FluidState fluid = level.getFluidState(pos);
            if (!fluid.isEmpty()) {
                level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            }
        }

        /**
         * After a chunk's sections were written directly: rebuilds its heightmaps, tells the light engine which
         * sections emptied, and asks it to re-check the top of every cut column (sky light then floods down the air
         * on its own).
         */
        private static void refresh(ServerLevel level, LevelChunk chunk, List<BlockPos> lightChecks) {
            ThreadedLevelLightEngine lightEngine = level.getChunkSource().getLightEngine();
            Heightmap.primeHeightmaps(chunk, chunk.getPersistedStatus().heightmapsAfter());
            for (int index = 0; index < chunk.getSectionsCount(); index++) {
                SectionPos section = SectionPos.of(chunk.getPos(), chunk.getSectionYFromSectionIndex(index));
                lightEngine.updateSectionStatus(section, chunk.getSection(index).hasOnlyAir());
            }
            for (BlockPos check : lightChecks) {
                lightEngine.checkBlock(check);
            }
        }

        private int raiseRim(ServerLevel level, Column column) {
            int height = rimHeight(column);
            for (int surfaceY = center.getY() + 2; surfaceY >= center.getY() - 5; surfaceY--) {
                BlockPos surface = new BlockPos(center.getX() + column.dx(), surfaceY, center.getZ() + column.dz());
                if (!level.isLoaded(surface) || !level.getWorldBorder().isWithinBounds(surface)) {
                    return 0;
                }
                BlockState top = level.getBlockState(surface);
                //? if >=1.21.2 {
                /*boolean solid = top.isSolidRender();
                *///?} else {
                boolean solid = top.isSolidRender(level, surface);
                //?}
                if (!isTerrain(top) || !solid || top.getDestroySpeed(level, surface) < 0) {
                    continue;
                }
                // The rim is ground heaved up, so there has to be ground under it: a thin shelf, bridge or platform
                // over air (or a roof over a cave) gets no rim, which otherwise appears to hang in mid-air.
                BlockState below = level.getBlockState(surface.below());
                if (!isTerrain(below) || !isTerrain(level.getBlockState(surface.below(2)))) {
                    return 0;
                }

                if (!hasHeadroom(level, surface, height)) {
                    return 0;
                }
                // The ground under the surface is pushed up beneath it, and the surface block rides on top.
                for (int step = 0; step < height; step++) {
                    level.setBlock(surface.above(step), below, UPDATE_FLAGS);
                }
                // A sand rim this close to the fireball is fused glass rather than loose sand.
                if (top.is(BlockTags.SAND)) {
                    stats.glassBlocks++;
                    top = Blocks.GLASS.defaultBlockState();
                }
                level.setBlock(surface.above(height), top, UPDATE_FLAGS);
                return height + 1;
            }
            return 0;
        }

        /** How high the rim rises at a column: tallest right at the bowl's edge, with a little irregularity. */
        private int rimHeight(Column column) {
            double distance = Math.sqrt(column.distanceSquared());
            int maxHeight = distance < radius + 2 ? 5 : distance < radius + 5 ? 3 : 1;
            int variation = Math.floorMod(center.getX() * 31 + center.getZ() * 17 + column.dx() * 11 + column.dz() * 7, 5) == 0 ? 1 : 0;
            return Math.max(1, maxHeight - variation);
        }

        /** Whether the blocks the heaved ground would rise into are free: air, or plants and snow it can bury. */
        private static boolean hasHeadroom(ServerLevel level, BlockPos surface, int height) {
            for (int step = 1; step <= height; step++) {
                BlockPos destination = surface.above(step);
                if (!WorldBounds.containsLoaded(level, destination)) {
                    return false;
                }
                BlockState existing = level.getBlockState(destination);
                if (!existing.isAir() && (!existing.canBeReplaced() || !existing.getFluidState().isEmpty() || existing.hasBlockEntity())) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Beyond the rim the heat only reaches the surface: exposed sand fuses to glass (chance fading out to the
         * glaze radius), everything else is scorched out to the scorch radius.
         */
        private int glazeOrScorch(ServerLevel level, Column column) {
            int x = center.getX() + column.dx();
            int z = center.getZ() + column.dz();
            BlockPos probe = new BlockPos(x, center.getY(), z);
            if (!level.isLoaded(probe) || !level.getWorldBorder().isWithinBounds(probe)) {
                return 0;
            }
            // The ground under any canopy, never the leaves themselves.
            int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            if (Math.abs(surfaceY - center.getY()) > 24 || surfaceY < WorldBounds.minY(level)) {
                return 0;
            }
            BlockPos pos = new BlockPos(x, surfaceY, z);
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || !state.getFluidState().isEmpty()) {
                return 0;
            }
            double distance = Math.sqrt(column.distanceSquared());
            if (distance <= glazeRadius && state.is(BlockTags.SAND)) {
                double chance = 1.0 - (distance - rimRadius) / (double) (glazeRadius - rimRadius);
                int roll = Math.floorMod(center.getX() * 73 + center.getZ() * 41 + column.dx() * 29 + column.dz() * 13, 100);
                return roll < chance * 100 ? vitrify(level, pos) : 0;
            }
            return scorch(level, pos, state, distance);
        }

        /** Strips cover and bakes the ground at a column, unless something stood between it and the fireball. */
        private int scorch(ServerLevel level, BlockPos ground, BlockState groundState, double distance) {
            double t = Mth.clamp((distance - rimRadius) / (double) (scorchRadius - rimRadius), 0.0, 1.0);
            int roll = Math.floorMod(ground.getX() * 92821 + ground.getZ() * 68917 + center.getX() * 7 + center.getZ() * 3, 1000);
            // Solid bake across most of the band, so shadows read as clean strips; thinning only near the edge.
            double coverage = t < 0.7 ? 1.0 : 1.0 - 0.9 * (t - 0.7) / 0.3;
            if (roll >= 1000 * coverage) {
                return 0;
            }
            // Line of sight to the fireball: blocked means this ground was in a nuclear shadow and keeps its cover.
            // Leaves and plants do not count as cover (they burn off), only trunks, walls and rock do.
            Vec3 from = Vec3.atCenterOf(ground).add(0, 0.6, 0);
            if (shadowed(level, from, fireball)) {
                stats.shadowedColumns++;
                return 0;
            }

            int changed = burnCanopy(level, ground, roll, t) + clearGroundCover(level, ground);
            BlockState baked = bakedGround(groundState, t);
            if (baked != null && level.setBlock(ground, baked, UPDATE_FLAGS)) {
                changed++;
            }
            stats.scorchedBlocks += changed;
            return changed;
        }

        /** Leaves above the ground burn away, more reliably close in; returns how many went. */
        private static int burnCanopy(ServerLevel level, BlockPos ground, int roll, double t) {
            int changed = 0;
            int canopyTop = level.getHeight(Heightmap.Types.WORLD_SURFACE, ground.getX(), ground.getZ()) - 1;
            int scanned = 0;
            for (int y = canopyTop; y > ground.getY() && scanned < 24; y--, scanned++) {
                BlockPos leafPos = new BlockPos(ground.getX(), y, ground.getZ());
                if (!level.getBlockState(leafPos).is(BlockTags.LEAVES)) {
                    continue;
                }
                int leafRoll = Math.floorMod(roll * 31 + y * 17, 1000);
                if (leafRoll < 1000 * (1.0 - 0.7 * t) && level.setBlock(leafPos, Blocks.AIR.defaultBlockState(), UPDATE_FLAGS)) {
                    changed++;
                }
            }
            return changed;
        }

        /** Whatever grows or lies on the ground (grass, flowers, snow layers) is gone; returns 1 if something was. */
        private static int clearGroundCover(ServerLevel level, BlockPos ground) {
            BlockPos above = ground.above();
            BlockState cover = level.getBlockState(above);
            boolean burns = !cover.isAir() && cover.getFluidState().isEmpty() && (cover.canBeReplaced() || cover.is(Blocks.SNOW));
            return burns && level.setBlock(above, Blocks.AIR.defaultBlockState(), UPDATE_FLAGS) ? 1 : 0;
        }

        /**
         * What the heat bakes the ground itself into, by how far out across the band it lies (t, 0 at the rim):
         * living soil to coarse dirt close in and dirt further out, snow melted away; null to leave it.
         */
        @Nullable
        private static BlockState bakedGround(BlockState ground, double t) {
            if (ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.PODZOL) || ground.is(Blocks.MYCELIUM)
                || ground.is(Blocks.DIRT_PATH) || ground.is(Blocks.MOSS_BLOCK) || ground.is(Blocks.ROOTED_DIRT)) {
                return (t < 0.45 ? Blocks.COARSE_DIRT : Blocks.DIRT).defaultBlockState();
            }
            if (ground.is(Blocks.DIRT) && t < 0.3) {
                return Blocks.COARSE_DIRT.defaultBlockState();
            }
            if (ground.is(Blocks.SNOW_BLOCK) || ground.is(Blocks.POWDER_SNOW)) {
                return Blocks.AIR.defaultBlockState();
            }
            return null;
        }

        /** Whether anything solid other than foliage lies on the straight line from `from` to `to`. */
        private static boolean shadowed(ServerLevel level, Vec3 from, Vec3 to) {
            BlockPos start = BlockPos.containing(from);
            Boolean hit = BlockGetter.traverseBlocks(from, to, null, (ignored, pos) -> {
                if (pos.equals(start) || !level.isLoaded(pos)) {
                    return null;
                }
                BlockState state = level.getBlockState(pos);
                boolean cover = !state.isAir() && state.getFluidState().isEmpty()
                    && !state.is(BlockTags.LEAVES) && !state.canBeReplaced() && !state.getCollisionShape(level, pos).isEmpty();
                return cover ? Boolean.TRUE : null;
            }, ignored -> Boolean.FALSE);
            return hit;
        }

        /** Turns a surface sand block (already checked by the caller) into glass, returning the blocks changed. */
        private int vitrify(ServerLevel level, BlockPos pos) {
            if (level.setBlock(pos, Blocks.GLASS.defaultBlockState(), UPDATE_FLAGS)) {
                stats.glassBlocks++;
                return 1;
            }
            return 0;
        }

        /** Applies {@link #floorDressing} to a finished column's floor block through the normal block API. */
        private int dressFloor(ServerLevel level, BlockPos pos, int distanceSquared) {
            if (!WorldBounds.containsLoaded(level, pos)) {
                return 0;
            }
            BlockState dressed = floorDressing(level.getBlockState(pos), pos, distanceSquared, level);
            return dressed != null && level.setBlock(pos, dressed, UPDATE_FLAGS) ? 1 : 0;
        }

        /**
         * What the bowl's surface block becomes: lava in a few places at the very bottom, magma over much of the
         * centre thinning outward, glass where it was sand, otherwise unchanged (null). Deterministic per position
         * so the instant and animated paths agree.
         */
        private BlockState floorDressing(BlockState floor, BlockPos pos, int distanceSquared, ServerLevel level) {
            if (floor.isAir() || !floor.getFluidState().isEmpty() || floor.getDestroySpeed(level, pos) < 0 || floor.hasBlockEntity()) {
                return null;
            }
            double normalized = Math.sqrt(distanceSquared) / radius;
            int roll = Math.floorMod(pos.getX() * 92821 + pos.getZ() * 68917 + center.getX() * 31 + center.getZ() * 17, 1000);
            if (normalized < LAVA_EXTENT && roll < LAVA_SHARE) {
                stats.lavaBlocks++;
                return Blocks.LAVA.defaultBlockState();
            }
            if (normalized < MAGMA_EXTENT && roll < MAGMA_SHARE_AT_CENTER * (1.0 - normalized / MAGMA_EXTENT)) {
                stats.magmaBlocks++;
                return Blocks.MAGMA_BLOCK.defaultBlockState();
            }
            if (floor.is(BlockTags.SAND)) {
                stats.glassBlocks++;
                return Blocks.GLASS.defaultBlockState();
            }
            return null;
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
