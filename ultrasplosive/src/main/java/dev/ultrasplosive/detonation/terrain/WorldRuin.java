package dev.ultrasplosive.detonation.terrain;

import dev.ultrasplosive.detonation.LevelTasks;
import dev.ultrasplosive.util.Nbt;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The ruin Sundial leaves for ten thousand blocks round ground zero. No server could burn that much land at once, so
 * the ruin is applied to each chunk as it loads (and, at the blast, to every chunk already loaded), and the chunks
 * already done are remembered: wherever a player goes, the land is burned, and it stays that way.
 *
 * <p>It fades with distance: near ground zero trees are stripped to charred trunks or gone, the ground is bare and
 * every window is shattered and every wooden building burned; far out the leaves are thinned and the grass scorched.
 * Around ground zero itself the blast's own crater and fires have done the work.
 */
public final class WorldRuin {
    public static final int RADIUS = 10_000;
    /** The blast itself scorched the land out to about here (its fires' and scorch band's reach); ruin starts beyond. */
    private static final int INNER_RADIUS = 600;
    private static final int CHUNK_RADIUS = RADIUS >> 4;
    private static final int SIDE = 2 * CHUNK_RADIUS + 1;
    /** Wall time per tick for ruining chunks: the land around a player is done within a few seconds of loading. */
    private static final long WORK_BUDGET_NANOS = 6_000_000L;
    /** Blocks are changed quietly: no drops, no shape updates to their neighbours, only the clients told. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    /** Chance per column, in the middle band, of a fire still burning on the ruined ground. */
    private static final float FIRE_CHANCE = 0.004F;
    private static final LevelTasks<Zone> ZONES = LevelTasks.concurrent(Integer.MAX_VALUE);

    private WorldRuin() {
    }

    /** How many are running in a level. */
    public static int running(ServerLevel level) {
        return ZONES.count(level);
    }

    /** One blast's ruin: its centre, the chunks already ruined, and the loaded ones still waiting. */
    private static final class Zone implements LevelTasks.Task {
        private final int centerX;
        private final int centerZ;
        private final long[] done;
        private final ArrayDeque<ChunkPos> pending = new ArrayDeque<>();

        private Zone(int centerX, int centerZ, long[] done) {
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.done = done;
        }

        /** Index of a chunk in the done bitmap, or -1 if it lies outside the zone. */
        private int index(ChunkPos chunk) {
            int dx = chunkX(chunk) - SectionPos.blockToSectionCoord(centerX) + CHUNK_RADIUS;
            int dz = chunkZ(chunk) - SectionPos.blockToSectionCoord(centerZ) + CHUNK_RADIUS;
            if (dx < 0 || dz < 0 || dx >= SIDE || dz >= SIDE) {
                return -1;
            }
            return dz * SIDE + dx;
        }

        private boolean isDone(int index) {
            return (done[index >> 6] & (1L << (index & 63))) != 0;
        }

        private void markDone(int index) {
            done[index >> 6] |= 1L << (index & 63);
        }

        private void offer(ChunkPos chunk) {
            int index = index(chunk);
            if (index >= 0 && !isDone(index)) {
                pending.add(chunk);
            }
        }

        @Override
        public boolean tick(ServerLevel level) {
            long deadline = System.nanoTime() + WORK_BUDGET_NANOS;
            while (!pending.isEmpty() && System.nanoTime() < deadline) {
                ChunkPos chunkPos = pending.poll();
                int index = index(chunkPos);
                if (index < 0 || isDone(index)) {
                    continue;
                }
                // Gone again before its turn: it is offered again when it next loads.
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX(chunkPos), chunkZ(chunkPos));
                if (chunk != null) {
                    ruin(level, chunk);
                    markDone(index);
                }
            }
            // A zone lasts as long as its level: the land it has not reached yet is ruined whenever it loads.
            return false;
        }

        private void ruin(ServerLevel level, LevelChunk chunk) {
            RandomSource random = level.getRandom();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            int minX = chunk.getPos().getMinBlockX();
            int minZ = chunk.getPos().getMinBlockZ();
            for (int localX = 0; localX < 16; localX++) {
                for (int localZ = 0; localZ < 16; localZ++) {
                    int x = minX + localX;
                    int z = minZ + localZ;
                    double distance = Math.hypot(x - centerX, z - centerZ);
                    if (distance < INNER_RADIUS || distance > RADIUS) {
                        continue;
                    }
                    float strength = (float) (1.0 - (distance - INNER_RADIUS) / (RADIUS - INNER_RADIUS));
                    ruinColumn(level, chunk, pos, x, z, localX, localZ, strength, random);
                }
            }
        }
    }

    /** Burns one column from its top (treetops included) down a little into the ground. */
    private static void ruinColumn(
        ServerLevel level, LevelChunk chunk, BlockPos.MutableBlockPos pos, int x, int z, int localX, int localZ,
        float strength, RandomSource random
    ) {
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, localX, localZ);
        int ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, localX, localZ);
        for (int y = top; y >= ground - 2; y--) {
            pos.set(x, y, z);
            BlockState state = chunk.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            BlockState ruined = ruined(state, strength, random);
            if (ruined != state) {
                level.setBlock(pos, ruined, FLAGS);
            }
        }
        // Here and there the fire is still burning.
        if (strength > 0.3F && strength < 0.8F && random.nextFloat() < FIRE_CHANCE) {
            pos.set(x, ground + 1, z);
            if (level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                level.setBlock(pos, Blocks.FIRE.defaultBlockState(), FLAGS);
            }
        }
    }

    /** What the heat leaves of a block at a strength between 0 (the edge) and 1 (just beyond the blast). */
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
        if (state.is(BlockTags.CROPS) || state.is(BlockTags.FLOWERS) || state.getBlock() instanceof SaplingBlock
            || state.is(Blocks.SNOW) || state.canBeReplaced() && state.getFluidState().isEmpty()) {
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

    // ChunkPos keeps its coordinates in fields up to 1.21.x and in record accessors from 26.1; both have these.
    private static int chunkX(ChunkPos chunk) {
        return SectionPos.blockToSectionCoord(chunk.getMinBlockX());
    }

    private static int chunkZ(ChunkPos chunk) {
        return SectionPos.blockToSectionCoord(chunk.getMinBlockZ());
    }

    /** Ruins the land round a blast: every chunk loaded now at once, and the rest as each loads. */
    public static void start(ServerLevel level, Vec3 center) {
        Zone zone = new Zone((int) Math.floor(center.x), (int) Math.floor(center.z), new long[(SIDE * SIDE + 63) / 64]);
        ZONES.add(level, zone);
        for (ServerPlayer player : level.players()) {
            ChunkPos middle = player.chunkPosition();
            int view = level.getServer().getPlayerList().getViewDistance();
            for (int dx = -view; dx <= view; dx++) {
                for (int dz = -view; dz <= view; dz++) {
                    zone.offer(new ChunkPos(chunkX(middle) + dx, chunkZ(middle) + dz));
                }
            }
        }
    }

    public static void onChunkLoad(ServerLevel level, ChunkPos chunk) {
        for (Zone zone : ZONES.in(level)) {
            zone.offer(chunk);
        }
    }

    /** The level's ruin zones, for BlastSavedData. */
    public static ListTag save(ServerLevel level) {
        ListTag list = new ListTag();
        for (Zone zone : ZONES.in(level)) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("x", zone.centerX);
            tag.putInt("z", zone.centerZ);
            tag.putLongArray("done", zone.done);
            list.add(tag);
        }
        return list;
    }

    public static void load(ServerLevel level, List<CompoundTag> list) {
        for (CompoundTag tag : list) {
            long[] done = Nbt.getLongArray(tag, "done");
            if (done.length != (SIDE * SIDE + 63) / 64) {
                done = new long[(SIDE * SIDE + 63) / 64];
            }
            ZONES.add(level, new Zone(Nbt.getInt(tag, "x"), Nbt.getInt(tag, "z"), done));
        }
    }
}
