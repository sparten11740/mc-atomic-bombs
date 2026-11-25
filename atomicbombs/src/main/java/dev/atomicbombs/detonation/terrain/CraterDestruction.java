package dev.atomicbombs.detonation.terrain;

import com.mojang.logging.LogUtils;
import dev.atomicbombs.detonation.BlastChunks;
import dev.atomicbombs.detonation.BlastSavedData;
import dev.atomicbombs.detonation.BlastScale;
import dev.atomicbombs.detonation.LevelTasks;
import dev.atomicbombs.detonation.NearbyPlayers;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.detonation.TickBudget;
import dev.atomicbombs.network.BlastFogPayload;
import dev.atomicbombs.util.Nbt;
import dev.atomicbombs.util.WorldBounds;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Tears the crater's bowl out of the ground, then raises a rim of displaced terrain around it as a wave running
 * outward and fuses sand into glass: the bowl's surface, the rim and a fading ring beyond it, the way desert tests left
 * trinitite behind. Beyond the glass the thermal pulse scorches the land.
 *
 * <p>All of it is done a chunk at a time, straight in the chunk's sections. The bowl's chunks are cut nearest first, a
 * batch at a time on worker threads (BowlSectionCut) while the server thread waits within its budget, and the wave
 * takes each chunk beyond once it gets there. A chunk that is not loaded at its turn is done when it next loads, even
 * once the crater is finished with the rest, so a crater wider than the land loaded round it still comes out whole.
 */
public final class CraterDestruction {
    /** Ticks the wave takes to run out to the edge of the scorch. */
    private static final int WAVE_TICKS = 20;
    /** How long a crater waits for its ground to load, and how often it looks. */
    private static final int MAX_FOOTPRINT_WAIT_TICKS = 20 * 30;
    private static final int FOOTPRINT_CHECK_TICKS = 10;
    /**
     * Bowl chunks cut per tick at most: their sections are cut on the workers, so this is set by what is left for the
     * server thread per chunk. The time budget usually stops it sooner.
     */
    private static final int BOWL_CHUNKS_PER_TICK = 96;
    /** Threads that cut bowl chunks' sections side by side while the server thread waits for them, within its budget. */
    private static final ExecutorService CUT_WORKERS = Executors.newFixedThreadPool(
        Math.max(1, Runtime.getRuntime().availableProcessors() / 2), work -> {
            Thread thread = new Thread(work, "Atomic Bombs crater cut");
            thread.setDaemon(true);
            return thread;
        });
    /** Bowl chunks handed to the workers at a time. */
    private static final int CUT_BATCH = Math.max(2, Runtime.getRuntime().availableProcessors());
    // Ground zero is molten: magma covers most of the floor at the centre and thins out toward half the radius,
    // with a few lava pools in the deepest part. Shares are per thousand floor blocks.
    private static final double MAGMA_EXTENT = 0.5;
    private static final int MAGMA_SHARE_AT_CENTER = 450;
    private static final double LAVA_EXTENT = 0.2;
    private static final int LAVA_SHARE = 25;
    /** Wall time per tick, whatever the crater size: larger craters get more blocks per tick, never more time. */
    private static final long WORK_BUDGET_NANOS = 15_000_000L;
    /** Wall time per tick for finished craters' ground loading late as players walk up to it, all craters together. */
    private static final TickBudget LATE_BUDGET = new TickBudget(4_000_000L);
    /**
     * How often the chunks left for later are looked over for any that loaded without the crater noticing, as one that
     * loads just as the crater passes it can.
     */
    private static final int LATE_LOOK_OVER_TICKS = 20;
    /** The save layout: 2 since craters are dug a chunk at a time. */
    private static final int SAVE_VERSION = 2;
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Craters are dug one after another: each gets the whole work budget while it runs. */
    private static final LevelTasks<Crater> CRATERS = LevelTasks.queued();
    /** Craters done with the land that was loaded, waiting for the rest of their ground to load. */
    private static final LevelTasks<Crater> LINGERING = LevelTasks.concurrent(Integer.MAX_VALUE);

    private CraterDestruction() {
    }

    /** How many are being dug in a level. */
    public static int running(ServerLevel level) {
        return CRATERS.count(level);
    }

    /** How many finished craters in a level still wait for some of their ground to load. */
    public static int lingering(ServerLevel level) {
        return LINGERING.count(level);
    }

    /** How far from ground zero a crater changes the ground: to the outer edge of its scorch band. */
    public static int reach(NukeSettings settings) {
        return CraterRings.of(settings).scorch();
    }

    public static void start(ServerLevel level, BlockPos center, NukeSettings settings) {
        Crater crater = new Crater(center.immutable(), settings);
        crater.buried = level.isLoaded(center)
            && crater.groundAbove(level, center.getX(), center.getZ()) >= crater.shape.domeHeight();
        crater.fogNearby(level);
        CRATERS.add(level, crater);
    }

    /** A chunk has loaded: any crater that had to leave it for later does it now. */
    public static void onChunkLoad(ServerLevel level, ChunkPos chunk) {
        long chunkKey = ChunkMask.key(chunk);
        for (Crater crater : CRATERS.in(level)) {
            crater.offer(chunkKey);
        }
        for (Crater crater : LINGERING.in(level)) {
            crater.offer(chunkKey);
        }
    }

    /** The level's craters still being dug or waiting for ground, for {@link BlastSavedData}. */
    public static ListTag save(ServerLevel level) {
        ListTag list = new ListTag();
        for (Crater crater : CRATERS.in(level)) {
            list.add(crater.save());
        }
        for (Crater crater : LINGERING.in(level)) {
            list.add(crater.save());
        }
        return list;
    }

    public static void load(ServerLevel level, List<CompoundTag> list) {
        for (CompoundTag tag : list) {
            Crater crater = Crater.load(tag);
            (crater.lingering ? LINGERING : CRATERS).add(level, crater);
        }
    }

    /** How far (squared) a chunk's nearest column lies from a centre. */
    private static long nearestSquared(long chunkKey, BlockPos center) {
        int minX = SectionPos.sectionToBlockCoord(ChunkPos.getX(chunkKey));
        int minZ = SectionPos.sectionToBlockCoord(ChunkPos.getZ(chunkKey));
        long dx = Math.max(0, Math.max(minX - center.getX(), center.getX() - (minX + 15)));
        long dz = Math.max(0, Math.max(minZ - center.getZ(), center.getZ() - (minZ + 15)));
        return dx * dx + dz * dz;
    }

    /** How far (squared) a chunk's farthest column lies from a centre. */
    private static long farthestSquared(long chunkKey, BlockPos center) {
        int minX = SectionPos.sectionToBlockCoord(ChunkPos.getX(chunkKey));
        int minZ = SectionPos.sectionToBlockCoord(ChunkPos.getZ(chunkKey));
        long dx = Math.max(Math.abs(minX - center.getX()), Math.abs(minX + 15 - center.getX()));
        long dz = Math.max(Math.abs(minZ - center.getZ()), Math.abs(minZ + 15 - center.getZ()));
        return dx * dx + dz * dz;
    }

    /**
     * Every chunk with a column within `outer` of the centre and one beyond `inner` (-1 for any), as ChunkPos longs,
     * nearest first.
     */
    private static long[] chunksNearestFirst(BlockPos center, int inner, int outer) {
        int chunkX0 = SectionPos.blockToSectionCoord(center.getX() - outer);
        int chunkZ0 = SectionPos.blockToSectionCoord(center.getZ() - outer);
        int side = SectionPos.blockToSectionCoord(center.getX() + outer) - chunkX0 + 1;
        int rows = SectionPos.blockToSectionCoord(center.getZ() + outer) - chunkZ0 + 1;
        // Each chunk as its distance (squared) over its place in the square, so a plain sort puts the nearest first.
        long[] keyed = new long[side * rows];
        int count = 0;
        for (int place = 0; place < side * rows; place++) {
            long chunkKey = ChunkMask.key(chunkX0 + place % side, chunkZ0 + place / side);
            long nearest = nearestSquared(chunkKey, center);
            if (nearest <= (long) outer * outer && farthestSquared(chunkKey, center) > (long) inner * inner) {
                keyed[count++] = nearest << 32 | place;
            }
        }
        Arrays.sort(keyed, 0, count);
        long[] chunks = new long[count];
        for (int i = 0; i < count; i++) {
            int place = (int) keyed[i];
            chunks[i] = ChunkMask.key(chunkX0 + place % side, chunkZ0 + place / side);
        }
        return chunks;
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
        private int lateChunks;
        private int unbreakableBlocks;

        @Override
        public String toString() {
            return removedBlocks + " blocks removed, " + rimBlocks + " rim blocks placed, " + glassBlocks + " sand fused to glass, "
                + magmaBlocks + " magma and " + lavaBlocks + " lava placed, " + scorchedBlocks + " blocks scorched ("
                + shadowedColumns + " columns kept in shadow), " + lateChunks + " chunks left until they load, "
                + unbreakableBlocks + " unbreakable blocks preserved";
        }
    }

    private static final class Crater implements LevelTasks.Task {
        private static final int UNSCANNED = Integer.MIN_VALUE;
        /** A chunk's columns and the ring of columns round it. */
        private static final int CUT_TOPS_SIDE = 18;
        private final BlockPos center;
        private final NukeSettings settings;
        private final CraterShape shape;
        private final int radius;
        private final int rimRadius;
        private final int glazeRadius;
        private final int scorchRadius;
        /**
         * The y the cut reaches up to in each column of the chunk being cut and the ring round it, worked out the first
         * time it is needed; the window's corner sits at cutTopsX, cutTopsZ.
         */
        private final int[] cutTops = new int[CUT_TOPS_SIDE * CUT_TOPS_SIDE];
        private int cutTopsX;
        private int cutTopsZ;
        /** Whether ground zero lay deeper under the ground than the dome reaches; the cut is then not raised. */
        private boolean buried;
        private final double waveBlocksPerTick;
        /** The chunks the bowl spans, nearest first, and how many have been cut so far. */
        private final long[] bowlChunks;
        private int bowlChunkIndex;
        /** The chunks the rim, glass and scorch span, nearest first, and how many the wave has passed. */
        private final long[] waveChunks;
        private int waveChunkIndex;
        private int waveTicks;
        /** Chunks that were not loaded at their turn, still to be cut or swept when they load. */
        private final ChunkMask lateBowl;
        private final ChunkMask lateWave;
        /** Late chunks that have loaded since, in the order they did. */
        private final LongArrayFIFOQueue arrived = new LongArrayFIFOQueue();
        private int lateLookOverTicks;
        private final ChunkEdits edits = new ChunkEdits();
        private final Stats stats = new Stats();
        private int footprintTicks;
        private boolean footprintLoaded;
        /** Done with the land that was loaded; now only waits for the rest of its ground. */
        private boolean lingering;
        /** Players who have been sent this crater's dust fog. */
        private final NearbyPlayers fogged = new NearbyPlayers();

        /**
         * The crater's progress: how far the bowl cut and the wave have got, and the chunks left until they load.
         * Chunks waiting to be resent are not kept, since players get every chunk afresh when they rejoin; the
         * statistics restart.
         */
        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("version", SAVE_VERSION);
            tag.putLong("center", center.asLong());
            tag.put("settings", settings.save(new CompoundTag()));
            tag.putInt("bowlChunk", bowlChunkIndex);
            tag.putInt("waveChunk", waveChunkIndex);
            tag.putInt("waveTicks", waveTicks);
            tag.putBoolean("buried", buried);
            tag.putBoolean("lingering", lingering);
            tag.putLongArray("lateBowl", lateBowl.bits());
            tag.putLongArray("lateWave", lateWave.bits());
            return tag;
        }

        /**
         * A crater saved while it was dug column by column starts its bowl over, which only cuts air where it had
         * been, and resumes its wave past the chunks the old wave had reached, so no rim is heaved twice.
         */
        private static Crater load(CompoundTag tag) {
            Crater crater = new Crater(BlockPos.of(Nbt.getLong(tag, "center")), NukeSettings.load(Nbt.getCompound(tag, "settings")),
                Nbt.getLongArray(tag, "lateBowl"), Nbt.getLongArray(tag, "lateWave"));
            if (Nbt.getInt(tag, "version") >= SAVE_VERSION) {
                crater.bowlChunkIndex = Mth.clamp(Nbt.getInt(tag, "bowlChunk"), 0, crater.bowlChunks.length);
                crater.waveChunkIndex = Mth.clamp(Nbt.getInt(tag, "waveChunk"), 0, crater.waveChunks.length);
            } else {
                // The old wave went through the columns nearest first, so this many columns covered a disc this wide.
                double reached = Math.sqrt(Nbt.getInt(tag, "column") / Math.PI);
                while (crater.waveChunkIndex < crater.waveChunks.length
                    && nearestSquared(crater.waveChunks[crater.waveChunkIndex], crater.center) < reached * reached) {
                    crater.waveChunkIndex++;
                }
            }
            crater.waveTicks = Nbt.getInt(tag, "waveTicks");
            crater.buried = Nbt.getBoolean(tag, "buried");
            crater.lingering = Nbt.getBoolean(tag, "lingering");
            return crater;
        }

        private Crater(BlockPos center, NukeSettings settings) {
            this(center, settings, new long[0], new long[0]);
        }

        private Crater(BlockPos center, NukeSettings settings, long[] lateBowl, long[] lateWave) {
            this.center = center;
            this.settings = settings;
            this.shape = CraterShape.of(settings);
            this.radius = shape.radius();
            CraterRings rings = CraterRings.of(settings);
            this.rimRadius = rings.rim();
            this.glazeRadius = rings.glaze();
            this.scorchRadius = rings.scorch();
            this.waveBlocksPerTick = scorchRadius / (double) WAVE_TICKS;
            this.bowlChunks = chunksNearestFirst(center, -1, radius);
            this.waveChunks = chunksNearestFirst(center, radius, scorchRadius);
            int centerChunkX = SectionPos.blockToSectionCoord(center.getX());
            int centerChunkZ = SectionPos.blockToSectionCoord(center.getZ());
            int chunkRadius = SectionPos.blockToSectionCoord(scorchRadius) + 1;
            this.lateBowl = new ChunkMask(centerChunkX, centerChunkZ, chunkRadius, lateBowl);
            this.lateWave = new ChunkMask(centerChunkX, centerChunkZ, chunkRadius, lateWave);
        }

        /**
         * The burn shadows over the land round the crater, the fireball taken to hang about one crater radius up to keep
         * them compact. They are cast from the floor inside the bowl and the ground under any canopy outside it.
         */
        private BurnShadows shadows(ServerLevel level) {
            double fireballY = center.getY() + 0.5 + Math.max(20.0, radius);
            return new BurnShadows(fireballY, WorldBounds.maxYExclusive(level), new BurnShadows.Heights() {
                // A column's cover mostly lies in its own chunk or the next one in, so the last chunk looked at is kept.
                private long chunkKey = Long.MIN_VALUE;
                @Nullable
                private LevelChunk chunk;

                @Override
                public int top(int dx, int dz) {
                    int distanceSquared = dx * dx + dz * dz;
                    if (distanceSquared <= radius * radius) {
                        return cutBottom(distanceSquared);
                    }
                    int x = center.getX() + dx;
                    int z = center.getZ() + dz;
                    long key = ChunkMask.key(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
                    if (key != chunkKey) {
                        chunkKey = key;
                        chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
                    }
                    return chunk != null ? chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1 : BurnShadows.UNKNOWN;
                }
            });
        }

        /**
         * A crater waits for its ground to load rather than sweeping through unloaded chunks and leaving them for later:
         * with nobody around, restored with its level, or left behind by a player the blast threw clear. Craters queued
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
            if (lingering) {
                lookOverLate(level);
                catchUp(level, LATE_BUDGET.deadline(level));
                edits.resend(level);
                return lateBowl.isEmpty() && lateWave.isEmpty() && !edits.resendsPending();
            }
            if (!advance(level)) {
                if (waveTicks % 20 == 0) {
                    fogNearby(level);
                }
                return false;
            }
            clearFog(level);
            LOGGER.debug("Nuke crater at {} finished: {}", center, stats);
            if (!lateBowl.isEmpty() || !lateWave.isEmpty()) {
                lingering = true;
                LINGERING.add(level, this);
            }
            return true;
        }

        /**
         * Dust hangs over the crater while it is dug. Anyone who comes within reach, logs back in or returns from
         * another dimension while it does is sent it too.
         */
        private void fogNearby(ServerLevel level) {
            fogged.tellNewcomers(level, Vec3.atCenterOf(center), settings.scale(BlastScale.LINGER_VIEW_DISTANCE), () -> fogPayload(true));
        }

        /** The dust settles for everyone who had it, including those who have since walked out of reach. */
        private void clearFog(ServerLevel level) {
            fogged.tellEveryoneAndForget(level, fogPayload(false));
        }

        private BlastFogPayload fogPayload(boolean active) {
            return new BlastFogPayload(center, (float) settings.yield(), active);
        }

        private boolean advance(ServerLevel level) {
            long deadline = System.nanoTime() + WORK_BUDGET_NANOS;
            if (bowlChunkIndex < bowlChunks.length) {
                cutBowl(level, deadline);
            }
            double waveRadius = Math.min(scorchRadius, ++waveTicks * waveBlocksPerTick);
            sweepWave(level, waveRadius, deadline);
            lookOverLate(level);
            catchUp(level, deadline);
            edits.resend(level);
            if (waveTicks % 200 == 0 && waveChunkIndex < waveChunks.length) {
                LOGGER.debug("Nuke crater at {} progress: {} / {} wave chunks, {} blocks removed",
                    center, waveChunkIndex, waveChunks.length, stats.removedBlocks);
            }
            return bowlChunkIndex == bowlChunks.length && waveChunkIndex == waveChunks.length && arrived.isEmpty()
                && !edits.resendsPending();
        }

        /** A chunk has loaded: if it was left for later, it is queued to be done. */
        private void offer(long chunkKey) {
            if (lateBowl.get(chunkKey) || lateWave.get(chunkKey)) {
                arrived.enqueue(chunkKey);
            }
        }

        /** Every so often, while nothing is queued, queues the chunks left for later that are loaded by now. */
        private void lookOverLate(ServerLevel level) {
            if (++lateLookOverTicks % LATE_LOOK_OVER_TICKS != 0 || !arrived.isEmpty()) {
                return;
            }
            ChunkMask.forEachNearPlayers(level, chunkKey -> {
                if ((lateBowl.get(chunkKey) || lateWave.get(chunkKey))
                    && level.getChunkSource().getChunkNow(ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey)) != null) {
                    arrived.enqueue(chunkKey);
                }
            });
        }

        /** Cuts or sweeps the chunks left for later that have loaded since. */
        private void catchUp(ServerLevel level, long deadline) {
            while (!arrived.isEmpty() && System.nanoTime() < deadline) {
                long chunkKey = arrived.dequeueLong();
                LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey));
                // Not there yet, or gone again: the look-over or its next load queues it again.
                if (chunk == null) {
                    continue;
                }
                if (lateBowl.get(chunkKey)) {
                    lateBowl.set(chunkKey, false);
                    cutChunk(level, chunk);
                }
                if (lateWave.get(chunkKey)) {
                    lateWave.set(chunkKey, false);
                    sweepChunk(level, chunk);
                }
            }
        }

        /** Cuts the bowl out of the loaded chunks, nearest first, a batch at a time, leaving the others until they load. */
        private void cutBowl(ServerLevel level, long deadline) {
            int cut = 0;
            List<LevelChunk> batch = new ArrayList<>(CUT_BATCH);
            while (cut < BOWL_CHUNKS_PER_TICK && bowlChunkIndex < bowlChunks.length && (cut == 0 || System.nanoTime() < deadline)) {
                // Chunks that are not loaded only have to be noted for later, so they do not count against the chunks cut.
                batch.clear();
                while (batch.size() < CUT_BATCH && cut + batch.size() < BOWL_CHUNKS_PER_TICK && bowlChunkIndex < bowlChunks.length) {
                    long chunkKey = bowlChunks[bowlChunkIndex++];
                    LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey));
                    if (chunk == null) {
                        lateBowl.set(chunkKey, true);
                        stats.lateChunks++;
                    } else {
                        batch.add(chunk);
                    }
                }
                cutChunks(level, batch);
                cut += batch.size();
            }
            if (bowlChunkIndex == bowlChunks.length) {
                LOGGER.debug("Nuke crater at {} bowl cut: {} blocks removed across {} chunks", center, stats.removedBlocks, bowlChunks.length);
            }
        }

        /** Takes the rim, glass and scorch through each chunk the wave has reached, leaving the others until they load. */
        private void sweepWave(ServerLevel level, double waveRadius, long deadline) {
            while (waveChunkIndex < waveChunks.length && System.nanoTime() < deadline) {
                long chunkKey = waveChunks[waveChunkIndex];
                if (nearestSquared(chunkKey, center) > waveRadius * waveRadius) {
                    break;
                }
                waveChunkIndex++;
                LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey));
                if (chunk == null) {
                    lateWave.set(chunkKey, true);
                    stats.lateChunks++;
                    continue;
                }
                sweepChunk(level, chunk);
            }
        }

        /** Cuts the bowl out of one chunk; if anything changed, the chunk is refreshed and resent. */
        private void cutChunk(ServerLevel level, LevelChunk chunk) {
            CutRanges ranges = columnRanges(level, chunk);
            apply(level, chunk, ranges, sectionCut(chunk, ranges, WorldBounds.minY(level), BowlSectionCut.emptyStates(level)));
        }

        /**
         * Cuts several chunks at once: their ranges on the server thread, their sections on the workers side by side
         * while it waits, then each chunk's cut put in, nearest first. The workers only read their own chunk's sections,
         * which nothing else writes in the meantime.
         */
        private void cutChunks(ServerLevel level, List<LevelChunk> chunks) {
            int minY = WorldBounds.minY(level);
            Supplier<PalettedContainer<BlockState>> emptyStates = BowlSectionCut.emptyStates(level);
            List<CutRanges> ranges = new ArrayList<>(chunks.size());
            List<CompletableFuture<BowlSectionCut>> cuts = new ArrayList<>(chunks.size());
            for (LevelChunk chunk : chunks) {
                CutRanges chunkRanges = columnRanges(level, chunk);
                ranges.add(chunkRanges);
                cuts.add(CompletableFuture.supplyAsync(() -> sectionCut(chunk, chunkRanges, minY, emptyStates), CUT_WORKERS));
            }
            for (int index = 0; index < chunks.size(); index++) {
                apply(level, chunks.get(index), ranges.get(index), cuts.get(index).join());
            }
        }

        /** A chunk's sections cut by its ranges; reads nothing of the level but the chunk's own sections. */
        private BowlSectionCut sectionCut(
            LevelChunk chunk, CutRanges ranges, int minY, Supplier<PalettedContainer<BlockState>> emptyStates
        ) {
            return BowlSectionCut.cut(chunk.getSections(), minY, chunk.getPos().getMinBlockX(), chunk.getPos().getMinBlockZ(), ranges,
                center.getX(), center.getZ(), emptyStates, this::floorDressing);
        }

        /** How far the bowl cuts each column of a chunk: from its floor up to the dome, or whatever stands higher. */
        private CutRanges columnRanges(ServerLevel level, LevelChunk chunk) {
            cutTopsX = chunk.getPos().getMinBlockX() - 1;
            cutTopsZ = chunk.getPos().getMinBlockZ() - 1;
            Arrays.fill(cutTops, UNSCANNED);
            CutRanges ranges = new CutRanges();
            int minY = WorldBounds.minY(level);
            int maxY = WorldBounds.maxYExclusive(level);
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int localX = 0; localX < 16; localX++) {
                for (int localZ = 0; localZ < 16; localZ++) {
                    int x = chunk.getPos().getBlockX(localX);
                    int z = chunk.getPos().getBlockZ(localZ);
                    int dx = x - center.getX();
                    int dz = z - center.getZ();
                    int distanceSquared = dx * dx + dz * dz;
                    if (distanceSquared <= radius * radius && level.getWorldBorder().isWithinBounds(pos.set(x, center.getY(), z))) {
                        ranges.set(localX, localZ, Math.max(minY, cutBottom(distanceSquared)), Math.min(maxY - 1, cutTop(level, dx, dz)));
                    }
                }
            }
            return ranges;
        }

        /**
         * Puts a chunk's cut into it: the new sections go in, the block entities and points of interest of the blocks
         * cut go with them, fluid along the bowl's sides is set flowing, and the chunk is refreshed and resent.
         */
        private void apply(ServerLevel level, LevelChunk chunk, CutRanges ranges, BowlSectionCut cut) {
            LevelChunkSection[] sections = chunk.getSections();
            boolean changed = false;
            for (int index = 0; index < sections.length; index++) {
                if (cut.replaced[index] != null) {
                    sections[index] = cut.replaced[index];
                    changed = true;
                }
            }
            for (BlockPos pos : cut.blockEntities) {
                chunk.removeBlockEntity(pos);
            }
            for (BowlSectionCut.PoiChange change : cut.poiChanges) {
                level.onBlockStateChange(change.pos(), change.before(), change.after());
            }
            stats.removedBlocks += cut.removedBlocks;
            stats.unbreakableBlocks += cut.unbreakableBlocks;
            stats.lavaBlocks += cut.dressed.getInt(Blocks.LAVA);
            stats.magmaBlocks += cut.dressed.getInt(Blocks.MAGMA_BLOCK);
            stats.glassBlocks += cut.dressed.getInt(Blocks.GLASS);
            List<BlockPos> lightChecks = new ArrayList<>();
            for (int localX = 0; localX < 16; localX++) {
                for (int localZ = 0; localZ < 16; localZ++) {
                    int column = CutRanges.column(localX, localZ);
                    if (!ranges.inBowl(column)) {
                        continue;
                    }
                    int x = chunk.getPos().getBlockX(localX);
                    int z = chunk.getPos().getBlockZ(localZ);
                    lightChecks.add(new BlockPos(x, ranges.top(column), z));
                    if (cut.changedColumns[column]) {
                        wakeEdgeFluids(level, x, z, ranges.top(column), ranges.bottom(column));
                    }
                }
            }
            if (changed) {
                edits.finish(level, chunk, lightChecks);
            }
        }

        /**
         * The highest y the cut reaches in a bowl column (see {@link #findCutTop}), kept for the chunk being cut and its
         * ring; the dome's own height where the ground is not loaded.
         */
        private int cutTop(ServerLevel level, int dx, int dz) {
            int x = center.getX() + dx;
            int z = center.getZ() + dz;
            if (!level.hasChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z))) {
                return center.getY() + shape.domeTop(dx * dx + dz * dz);
            }
            int windowX = x - cutTopsX;
            int windowZ = z - cutTopsZ;
            if (windowX < 0 || windowZ < 0 || windowX >= CUT_TOPS_SIDE || windowZ >= CUT_TOPS_SIDE) {
                return findCutTop(level, dx, dz);
            }
            int index = windowZ * CUT_TOPS_SIDE + windowX;
            if (cutTops[index] == UNSCANNED) {
                cutTops[index] = findCutTop(level, dx, dz);
            }
            return cutTops[index];
        }

        /**
         * The highest y the cut reaches in a column: the dome, raised through whatever stands on the ground there up to
         * the dome's height over ground zero, so hills and trees inside the bowl are not left hanging over it (unless
         * the bomb was buried deeper than that); or the chimney up the stem. Above the dome it stops under the first
         * unbreakable block over ground zero, rather than cutting past bedrock into whatever is built on it.
         */
        private int findCutTop(ServerLevel level, int dx, int dz) {
            int distanceSquared = dx * dx + dz * dz;
            int dome = shape.domeTop(distanceSquared);
            int x = center.getX() + dx;
            int z = center.getZ() + dz;
            int raised = buried ? 0 : Math.min(groundAbove(level, x, z), shape.domeHeight());
            int reach = Math.max(shape.chimneyTop(distanceSquared), raised);
            if (reach <= dome) {
                return center.getY() + dome;
            }
            return center.getY() + Math.max(dome, Math.min(reach, unbreakableAbove(level, x, z, reach) - 1));
        }

        /** How far over ground zero a column's top block stands. */
        private int groundAbove(ServerLevel level, int x, int z) {
            return level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1 - center.getY();
        }

        /** How far over ground zero a column's lowest unbreakable block is, up to a height, or MAX_VALUE. */
        private int unbreakableAbove(ServerLevel level, int x, int z, int to) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, center.getY(), z);
            int highest = Math.min(to, WorldBounds.maxYExclusive(level) - 1 - center.getY());
            for (int up = 1; up <= highest; up++) {
                pos.setY(center.getY() + up);
                if (level.getBlockState(pos).getDestroySpeed(level, pos) < 0) {
                    return up;
                }
            }
            return Integer.MAX_VALUE;
        }

        /** The lowest y the bowl cuts in a column this far (squared) from ground zero. */
        private int cutBottom(int distanceSquared) {
            return center.getY() - shape.bottom(distanceSquared);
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
                int neighbourTop = inBowl ? cutTop(level, dx, dz) : Integer.MIN_VALUE;
                int neighbourBottom = inBowl ? cutBottom(distanceSquared) : Integer.MAX_VALUE;
                // No fluid stands above the neighbouring column's highest block, so the air over it is not searched.
                int highest = Math.min(top, level.getHeight(Heightmap.Types.WORLD_SURFACE, neighbourX, neighbourZ) - 1);
                for (int y = bottom; y <= highest; y++) {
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
         * Raises the rim and glazes and scorches the ground beyond it through one chunk, straight in its sections.
         * Each column is worked from its own surface under any canopy, however high or low it lies.
         */
        private void sweepChunk(ServerLevel level, LevelChunk chunk) {
            BurnShadows shadows = shadows(level);
            List<BlockPos> lightChecks = new ArrayList<>();
            int minY = WorldBounds.minY(level);
            BlockPos.MutableBlockPos surface = new BlockPos.MutableBlockPos();
            for (int localX = 0; localX < 16; localX++) {
                for (int localZ = 0; localZ < 16; localZ++) {
                    int x = chunk.getPos().getBlockX(localX);
                    int z = chunk.getPos().getBlockZ(localZ);
                    int dx = x - center.getX();
                    int dz = z - center.getZ();
                    int distanceSquared = dx * dx + dz * dz;
                    if (distanceSquared <= radius * radius || distanceSquared > scorchRadius * scorchRadius
                        || !level.getWorldBorder().isWithinBounds(surface.set(x, center.getY(), z))) {
                        continue;
                    }
                    int surfaceY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, localX, localZ);
                    if (surfaceY < minY) {
                        continue;
                    }
                    surface.set(x, surfaceY, z);
                    if (distanceSquared <= rimRadius * rimRadius) {
                        raiseRim(level, chunk, surface, dx, dz, lightChecks);
                    } else {
                        glazeOrScorch(level, chunk, surface, dx, dz, shadows, lightChecks);
                    }
                }
            }
            if (!lightChecks.isEmpty()) {
                edits.finish(level, chunk, lightChecks);
            }
        }

        /**
         * Heaves the ground up at a column: the ground under the surface is pushed up beneath it, and the surface block
         * rides on top.
         */
        private void raiseRim(
            ServerLevel level, LevelChunk chunk, BlockPos.MutableBlockPos surface, int dx, int dz, List<BlockPos> lightChecks
        ) {
            BlockState top = chunk.getBlockState(surface);
            //? if >=1.21.2 {
            /*boolean solid = top.isSolidRender();
            *///?} else {
            boolean solid = top.isSolidRender(level, surface);
            //?}
            if (!isTerrain(top) || !solid || top.getDestroySpeed(level, surface) < 0) {
                return;
            }
            // The rim is ground heaved up, so there has to be ground under it: a thin shelf, bridge or platform over
            // air (or a roof over a cave) gets no rim, which otherwise appears to hang in mid-air.
            BlockState below = chunk.getBlockState(surface.below());
            if (!isTerrain(below) || !isTerrain(chunk.getBlockState(surface.below(2)))) {
                return;
            }
            int height = rimHeight(dx, dz);
            if (!hasHeadroom(level, chunk, surface, height)) {
                return;
            }
            BlockPos base = surface.immutable();
            // The plant the rim's top now buries may have had an upper half standing above it.
            BlockState buried = chunk.getBlockState(base.above(height));
            for (int step = 0; step < height; step++) {
                ChunkEdits.write(level, chunk, base.above(step), below, lightChecks);
            }
            // A sand rim this close to the fireball is fused glass rather than loose sand.
            if (top.is(BlockTags.SAND)) {
                stats.glassBlocks++;
                top = Blocks.GLASS.defaultBlockState();
            }
            ChunkEdits.write(level, chunk, base.above(height), top, lightChecks);
            if (!buried.isAir() && chunk.getBlockState(base.above(height + 1)).is(buried.getBlock())) {
                ChunkEdits.write(level, chunk, base.above(height + 1), Blocks.AIR.defaultBlockState(), lightChecks);
            }
            stats.rimBlocks += height + 1;
        }

        /** How high the rim rises at a column: tallest right at the bowl's edge, with a little irregularity. */
        private int rimHeight(int dx, int dz) {
            double distance = Math.sqrt(dx * dx + dz * dz);
            int maxHeight = distance < radius + 2 ? 5 : distance < radius + 5 ? 3 : 1;
            int variation = Math.floorMod(center.getX() * 31 + center.getZ() * 17 + dx * 11 + dz * 7, 5) == 0 ? 1 : 0;
            return Math.max(1, maxHeight - variation);
        }

        /** Whether the blocks the heaved ground would rise into are free: air, or plants and snow it can bury, not fire. */
        private static boolean hasHeadroom(ServerLevel level, LevelChunk chunk, BlockPos surface, int height) {
            for (int step = 1; step <= height; step++) {
                BlockPos destination = surface.above(step);
                if (destination.getY() >= WorldBounds.maxYExclusive(level)) {
                    return false;
                }
                BlockState existing = chunk.getBlockState(destination);
                if (!existing.isAir() && (!existing.canBeReplaced() || !existing.getFluidState().isEmpty() || existing.hasBlockEntity()
                    || existing.getBlock() instanceof BaseFireBlock)) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Beyond the rim the heat only reaches the surface: exposed sand fuses to glass (chance fading out to the
         * glaze radius), everything else is scorched out to the scorch radius.
         */
        private void glazeOrScorch(
            ServerLevel level, LevelChunk chunk, BlockPos ground, int dx, int dz, BurnShadows shadows, List<BlockPos> lightChecks
        ) {
            BlockState state = chunk.getBlockState(ground);
            if (state.isAir() || !state.getFluidState().isEmpty()) {
                return;
            }
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance <= glazeRadius && state.is(BlockTags.SAND)) {
                double chance = 1.0 - (distance - rimRadius) / (double) (glazeRadius - rimRadius);
                int roll = Math.floorMod(center.getX() * 73 + center.getZ() * 41 + dx * 29 + dz * 13, 100);
                if (roll < chance * 100) {
                    ChunkEdits.write(level, chunk, ground, Blocks.GLASS.defaultBlockState(), lightChecks);
                    clearGroundCover(level, chunk, ground, lightChecks);
                    stats.glassBlocks++;
                }
                return;
            }
            scorch(level, chunk, ground, state, dx, dz, distance, shadows, lightChecks);
        }

        /** Strips cover and bakes the ground at a column, unless something stood between it and the fireball. */
        private void scorch(
            ServerLevel level, LevelChunk chunk, BlockPos ground, BlockState groundState, int dx, int dz, double distance, BurnShadows shadows,
            List<BlockPos> lightChecks
        ) {
            double across = Mth.clamp((distance - rimRadius) / (double) (scorchRadius - rimRadius), 0.0, 1.0);
            int roll = Math.floorMod(ground.getX() * 92821 + ground.getZ() * 68917 + center.getX() * 7 + center.getZ() * 3, 1000);
            // Solid bake across most of the band, so shadows read as clean strips; thinning only near the edge.
            double coverage = across < CraterRings.SOLID_SCORCH ? 1.0 : 1.0 - 0.9 * (across - CraterRings.SOLID_SCORCH) / (1.0 - CraterRings.SOLID_SCORCH);
            if (roll >= 1000 * coverage) {
                return;
            }
            // This ground was in a nuclear shadow and keeps its cover.
            if (shadows.shadowed(dx, dz)) {
                stats.shadowedColumns++;
                return;
            }
            int before = lightChecks.size();
            burnCanopy(level, chunk, ground, roll, across, lightChecks);
            clearGroundCover(level, chunk, ground, lightChecks);
            BlockState baked = bakedGround(groundState, across);
            if (baked != null) {
                ChunkEdits.write(level, chunk, ground, baked, lightChecks);
            }
            stats.scorchedBlocks += lightChecks.size() - before;
        }

        /** Leaves above the ground burn away, more reliably close in. */
        private static void burnCanopy(
            ServerLevel level, LevelChunk chunk, BlockPos ground, int roll, double across, List<BlockPos> lightChecks
        ) {
            int canopyTop = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, ground.getX() & 15, ground.getZ() & 15);
            BlockPos.MutableBlockPos leaf = new BlockPos.MutableBlockPos();
            int scanned = 0;
            for (int y = canopyTop; y > ground.getY() && scanned < 24; y--, scanned++) {
                leaf.set(ground.getX(), y, ground.getZ());
                if (!chunk.getBlockState(leaf).is(BlockTags.LEAVES)) {
                    continue;
                }
                int leafRoll = Math.floorMod(roll * 31 + y * 17, 1000);
                if (leafRoll < 1000 * (1.0 - 0.7 * across)) {
                    ChunkEdits.write(level, chunk, leaf, Blocks.AIR.defaultBlockState(), lightChecks);
                }
            }
        }

        /** Whatever grows or lies on the ground burns off (see WorldRuin#burnsOff), both halves of a tall plant. */
        private static void clearGroundCover(ServerLevel level, LevelChunk chunk, BlockPos ground, List<BlockPos> lightChecks) {
            BlockPos above = ground.above();
            BlockState cover = chunk.getBlockState(above);
            if (!WorldRuin.burnsOff(cover)) {
                return;
            }
            ChunkEdits.write(level, chunk, above, Blocks.AIR.defaultBlockState(), lightChecks);
            if (chunk.getBlockState(above.above()).is(cover.getBlock())) {
                ChunkEdits.write(level, chunk, above.above(), Blocks.AIR.defaultBlockState(), lightChecks);
            }
        }

        /**
         * What the heat bakes the ground itself into, by how far out across the band it lies (0 at the rim, 1 at its edge):
         * living soil to coarse dirt close in and dirt further out, snow melted away; null to leave it.
         */
        @Nullable
        private static BlockState bakedGround(BlockState ground, double across) {
            if (ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.PODZOL) || ground.is(Blocks.MYCELIUM)
                || ground.is(Blocks.DIRT_PATH) || ground.is(Blocks.MOSS_BLOCK) || ground.is(Blocks.ROOTED_DIRT)) {
                return (across < 0.45 ? Blocks.COARSE_DIRT : Blocks.DIRT).defaultBlockState();
            }
            if (ground.is(Blocks.DIRT) && across < 0.3) {
                return Blocks.COARSE_DIRT.defaultBlockState();
            }
            if (ground.is(Blocks.SNOW_BLOCK) || ground.is(Blocks.POWDER_SNOW)) {
                return Blocks.AIR.defaultBlockState();
            }
            return null;
        }

        /**
         * What the bowl's surface block becomes: lava in a few places at the very bottom, magma over much of the
         * centre thinning outward, glass where it was sand, otherwise unchanged (null). Deterministic per position,
         * so a chunk cut again after a reload comes out the same. It reads only its arguments and the crater's shape,
         * so the cut can call it off the server thread.
         */
        @Nullable
        private BlockState floorDressing(BlockState floor, int x, int z, int distanceSquared) {
            if (floor.isAir() || !floor.getFluidState().isEmpty() || floor.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) < 0
                || floor.hasBlockEntity()) {
                return null;
            }
            double normalized = Math.sqrt(distanceSquared) / radius;
            int roll = Math.floorMod(x * 92821 + z * 68917 + center.getX() * 31 + center.getZ() * 17, 1000);
            if (normalized < LAVA_EXTENT && roll < LAVA_SHARE) {
                return Blocks.LAVA.defaultBlockState();
            }
            if (normalized < MAGMA_EXTENT && roll < MAGMA_SHARE_AT_CENTER * (1.0 - normalized / MAGMA_EXTENT)) {
                return Blocks.MAGMA_BLOCK.defaultBlockState();
            }
            if (floor.is(BlockTags.SAND)) {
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
