package dev.atomicbombs.detonation.terrain;

import dev.atomicbombs.detonation.LevelTasks;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.detonation.TickBudget;
import dev.atomicbombs.util.Nbt;
import dev.atomicbombs.util.WorldBounds;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The ruin a blast too big for any panel (Sundial's) leaves for ten thousand blocks round ground zero. No server could
 * burn that much land at once, so the ruin is applied to each chunk as it loads (and, at the blast, to the chunks
 * round every player and any kept loaded by force), and the chunks already done are remembered: wherever a player
 * goes, the land is burned, and it stays that way.
 *
 * <p>It fades with distance: near ground zero trees are stripped to charred trunks or gone, the ground is bare and
 * every window is shattered and every wooden building burned; far out the leaves are thinned and the grass scorched.
 * Around ground zero itself the blast's own crater, scorch and fires do the work; the ruin fades in across the outer
 * edge of the scorch as that thins out, so the damage falls off smoothly from the crater outward.
 */
public final class WorldRuin {
    public static final int RADIUS = 10_000;
    private static final int CHUNK_RADIUS = RADIUS >> 4;
    /** Wall time per tick for ruining chunks, all zones together: the land round a player is done within seconds. */
    private static final TickBudget BUDGET = new TickBudget(6_000_000L);
    /** Fires are lit quietly: no shape updates to their neighbours, only the clients told. */
    private static final int FIRE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    /** Chance per column, in the middle band, of a fire still burning on the ruined ground. */
    private static final float FIRE_CHANCE = 0.004F;
    /**
     * How often the chunks round the players are looked over for any that loaded without the ruin noticing, as one
     * that is not yet there when its turn comes can.
     */
    private static final int LOOK_OVER_TICKS = 20;
    private static final LevelTasks<Zone> ZONES = LevelTasks.concurrent(Integer.MAX_VALUE);

    private WorldRuin() {
    }

    /** How many are running in a level. */
    public static int running(ServerLevel level) {
        return ZONES.count(level);
    }

    /**
     * Whether the heat burns something off the ground outright: crops, flowers, saplings, snow, grass and anything else
     * that only lies on it. Fire is the heat itself and stays.
     */
    public static boolean burnsOff(BlockState state) {
        return !(state.getBlock() instanceof BaseFireBlock) && (state.is(BlockTags.CROPS) || state.is(BlockTags.FLOWERS)
            || state.getBlock() instanceof SaplingBlock || state.is(Blocks.SNOW)
            || !state.isAir() && state.canBeReplaced() && state.getFluidState().isEmpty());
    }

    /**
     * One blast's ruin: its centre, where it fades in and reaches full strength (the crater's scorch, which it takes
     * over from), the chunks already ruined, and the loaded ones still waiting.
     */
    private static final class Zone implements LevelTasks.Task {
        private final int centerX;
        private final int centerZ;
        private final int startRadius;
        private final int fullRadius;
        private final ChunkMask done;
        private final LongArrayFIFOQueue pending = new LongArrayFIFOQueue();
        private final ChunkEdits edits = new ChunkEdits();
        private int lookOverTicks;

        private Zone(int centerX, int centerZ, int startRadius, int fullRadius, long[] done) {
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.startRadius = startRadius;
            this.fullRadius = fullRadius;
            this.done = new ChunkMask(SectionPos.blockToSectionCoord(centerX), SectionPos.blockToSectionCoord(centerZ), CHUNK_RADIUS, done);
        }

        private void offer(long chunkKey) {
            if (done.contains(chunkKey) && !done.get(chunkKey)) {
                pending.enqueue(chunkKey);
            }
        }

        /** Every so often, while nothing is waiting, queues the loaded chunks round the players still to be ruined. */
        private void lookOver(ServerLevel level) {
            if (++lookOverTicks % LOOK_OVER_TICKS != 0 || !pending.isEmpty()) {
                return;
            }
            ChunkMask.forEachNearPlayers(level, chunkKey -> {
                if (done.contains(chunkKey) && !done.get(chunkKey)
                    && level.getChunkSource().getChunkNow(ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey)) != null) {
                    pending.enqueue(chunkKey);
                }
            });
        }

        @Override
        public boolean tick(ServerLevel level) {
            lookOver(level);
            long deadline = BUDGET.deadline(level);
            while (!pending.isEmpty() && System.nanoTime() < deadline) {
                long chunkKey = pending.dequeueLong();
                if (done.get(chunkKey)) {
                    continue;
                }
                // Not there yet, or gone again: the look-over or its next load queues it again.
                LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey));
                if (chunk != null) {
                    ruin(level, chunk);
                    done.set(chunkKey, true);
                }
            }
            edits.resend(level);
            // A zone lasts as long as its level: the land it has not reached yet is ruined whenever it loads.
            return false;
        }

        /**
         * Ruins a chunk straight in its sections, then lights the fires still burning here and there, which have to
         * be placed as blocks so they burn on.
         */
        private void ruin(ServerLevel level, LevelChunk chunk) {
            RandomSource random = level.getRandom();
            List<BlockPos> lightChecks = new ArrayList<>();
            List<BlockPos> fires = new ArrayList<>();
            int minX = chunk.getPos().getMinBlockX();
            int minZ = chunk.getPos().getMinBlockZ();
            for (int localX = 0; localX < 16; localX++) {
                for (int localZ = 0; localZ < 16; localZ++) {
                    int x = minX + localX;
                    int z = minZ + localZ;
                    float strength = strength(Math.hypot(x - centerX, z - centerZ));
                    if (strength > 0.0F) {
                        ruinColumn(level, chunk, x, z, strength, random, lightChecks, fires);
                    }
                }
            }
            if (!lightChecks.isEmpty()) {
                edits.finish(level, chunk, lightChecks);
            }
            for (BlockPos fire : fires) {
                if (level.getBlockState(fire).isAir() && level.getBlockState(fire.below()).isFaceSturdy(level, fire.below(), Direction.UP)) {
                    level.setBlock(fire, Blocks.FIRE.defaultBlockState(), FIRE_FLAGS);
                }
            }
        }

        /** How hard the ruin hits at a distance from ground zero: 0 to 1, fading in over the scorch's edge and out to RADIUS. */
        private float strength(double distance) {
            if (distance < startRadius || distance > RADIUS) {
                return 0.0F;
            }
            double fadeIn = Math.min(1.0, (distance - startRadius) / Math.max(1.0, fullRadius - startRadius));
            double fadeOut = Math.min(1.0, 1.0 - (distance - fullRadius) / (double) (RADIUS - fullRadius));
            return (float) (fadeIn * fadeOut);
        }
    }

    /** Burns one column from its top (treetops included) down a little into the ground, and maybe marks a fire. */
    private static void ruinColumn(
        ServerLevel level, LevelChunk chunk, int x, int z, float strength, RandomSource random, List<BlockPos> lightChecks,
        List<BlockPos> fires
    ) {
        int localX = x & 15;
        int localZ = z & 15;
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, localX, localZ);
        int ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, localX, localZ);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = top; y >= Math.max(ground - 2, WorldBounds.minY(level)); y--) {
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            BlockState state = section.getBlockState(localX, y & 15, localZ);
            if (state.isAir() || state.hasBlockEntity()) {
                continue;
            }
            BlockState ruined = ruined(state, strength, random);
            if (ruined != state) {
                ChunkEdits.write(level, chunk, pos.set(x, y, z), ruined, lightChecks);
            }
        }
        // Here and there the fire is still burning.
        if (strength > 0.3F && strength < 0.8F && random.nextFloat() < FIRE_CHANCE) {
            fires.add(new BlockPos(x, ground + 1, z));
        }
    }

    /** What the heat leaves of a block at a strength between 0 (the edge) and 1 (the scorch's edge). */
    private static BlockState ruined(BlockState state, float strength, RandomSource random) {
        if (state.is(BlockTags.LEAVES)) {
            // Stripped bare, thinning out toward the edge.
            return random.nextFloat() < strength * 6.0F ? Blocks.AIR.defaultBlockState() : state;
        }
        if (state.is(BlockTags.LOGS)) {
            if (strength > 0.85F) {
                return Blocks.AIR.defaultBlockState();
            }
            if (strength > 0.45F && state.hasProperty(RotatedPillarBlock.AXIS)) {
                return Blocks.BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, state.getValue(RotatedPillarBlock.AXIS));
            }
            return state;
        }
        if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM) || state.is(Blocks.DIRT_PATH)) {
            return random.nextFloat() < strength * 8.0F ? Blocks.COARSE_DIRT.defaultBlockState() : state;
        }
        if (burnsOff(state)) {
            return Blocks.AIR.defaultBlockState();
        }
        if (strength > 0.25F && (state.is(BlockTags.IMPERMEABLE) || state.is(Blocks.GLASS_PANE))) {
            // Every window for thousands of blocks is blown in.
            return Blocks.AIR.defaultBlockState();
        }
        if (isWooden(state) && random.nextFloat() < (strength - 0.35F) * 4.0F) {
            return Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    private static boolean isWooden(BlockState state) {
        return state.is(BlockTags.PLANKS) || state.is(BlockTags.WOOL) || state.is(BlockTags.WOODEN_FENCES)
            || state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_SLABS)
            || state.is(BlockTags.WOODEN_TRAPDOORS);
    }

    /**
     * Ruins the land round a blast, fading in where its crater's scorch thins out: the chunks round every player and any
     * kept loaded by force at once, and the rest as each loads.
     */
    public static void start(ServerLevel level, Vec3 center, NukeSettings settings) {
        CraterRings rings = CraterRings.of(settings);
        Zone zone = new Zone((int) Math.floor(center.x), (int) Math.floor(center.z), rings.solidScorch(), rings.scorch(), new long[0]);
        ZONES.add(level, zone);
        ChunkMask.forEachNearPlayers(level, zone::offer);
    }

    public static void onChunkLoad(ServerLevel level, ChunkPos chunk) {
        long chunkKey = ChunkMask.key(chunk);
        for (Zone zone : ZONES.in(level)) {
            zone.offer(chunkKey);
        }
    }

    /** The level's ruin zones, for BlastSavedData. */
    public static ListTag save(ServerLevel level) {
        ListTag list = new ListTag();
        for (Zone zone : ZONES.in(level)) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("x", zone.centerX);
            tag.putInt("z", zone.centerZ);
            tag.putInt("start", zone.startRadius);
            tag.putInt("full", zone.fullRadius);
            tag.putLongArray("done", zone.done.bits());
            list.add(tag);
        }
        return list;
    }

    /** Zones saved before they kept their own radii take those of a crater of Sundial's first yield. */
    public static void load(ServerLevel level, List<CompoundTag> list) {
        CraterRings fallback = CraterRings.of(new NukeSettings(5.0, 1, true, true, NukeSettings.MAX_FALLOUT, true));
        for (CompoundTag tag : list) {
            int start = tag.contains("start") ? Nbt.getInt(tag, "start") : fallback.solidScorch();
            int full = tag.contains("full") ? Nbt.getInt(tag, "full") : fallback.scorch();
            ZONES.add(level, new Zone(Nbt.getInt(tag, "x"), Nbt.getInt(tag, "z"), start, full, Nbt.getLongArray(tag, "done")));
        }
    }
}
