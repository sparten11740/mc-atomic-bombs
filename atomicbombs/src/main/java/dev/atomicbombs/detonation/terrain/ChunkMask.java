package dev.atomicbombs.detonation.terrain;

import java.util.function.LongConsumer;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/**
 * One bit per chunk over a square of chunks round a centre: for blast work done chunk by chunk as the land loads,
 * remembering which chunks it has done or still owes. Chunks outside the square read as clear and cannot be set.
 */
final class ChunkMask {
    private final int centerChunkX;
    private final int centerChunkZ;
    private final int chunkRadius;
    private final int side;
    private final long[] bits;

    /** A clear mask, or one restored from {@link #bits()}; saved bits of another size are dropped. */
    ChunkMask(int centerChunkX, int centerChunkZ, int chunkRadius, long[] saved) {
        this.centerChunkX = centerChunkX;
        this.centerChunkZ = centerChunkZ;
        this.chunkRadius = chunkRadius;
        this.side = 2 * chunkRadius + 1;
        int words = (side * side + 63) / 64;
        this.bits = saved.length == words ? saved : new long[words];
    }

    /** A chunk's position packed into a long the way ChunkPos packs it, so ChunkPos.getX and getZ read it back. */
    static long key(int chunkX, int chunkZ) {
        return chunkX & 0xFFFFFFFFL | (chunkZ & 0xFFFFFFFFL) << 32;
    }

    /** A chunk's position packed into a long (see {@link #key(int, int)}). */
    static long key(ChunkPos chunk) {
        // ChunkPos keeps its coordinates in fields up to 1.21.x and in record accessors from 26.1; both have these.
        return key(SectionPos.blockToSectionCoord(chunk.getMinBlockX()), SectionPos.blockToSectionCoord(chunk.getMinBlockZ()));
    }

    /**
     * Hands every chunk that can be loaded to the action, as ChunkPos longs: those within the view distance of a player
     * in the level and those kept loaded by force (some more than once).
     */
    static void forEachNearPlayers(ServerLevel level, LongConsumer action) {
        int view = level.getServer().getPlayerList().getViewDistance();
        for (ServerPlayer player : level.players()) {
            int middleX = SectionPos.blockToSectionCoord(player.getBlockX());
            int middleZ = SectionPos.blockToSectionCoord(player.getBlockZ());
            for (int dx = -view; dx <= view; dx++) {
                for (int dz = -view; dz <= view; dz++) {
                    action.accept(key(middleX + dx, middleZ + dz));
                }
            }
        }
        for (long chunkKey : level.getForcedChunks()) {
            action.accept(chunkKey);
        }
    }

    /** Whether a chunk, as a ChunkPos long, lies inside the square. */
    boolean contains(long chunkKey) {
        return index(chunkKey) >= 0;
    }

    boolean get(long chunkKey) {
        int index = index(chunkKey);
        return index >= 0 && (bits[index >> 6] & 1L << (index & 63)) != 0;
    }

    void set(long chunkKey, boolean value) {
        int index = index(chunkKey);
        if (index < 0) {
            return;
        }
        if (value) {
            bits[index >> 6] |= 1L << (index & 63);
        } else {
            bits[index >> 6] &= ~(1L << (index & 63));
        }
    }

    boolean isEmpty() {
        for (long word : bits) {
            if (word != 0) {
                return false;
            }
        }
        return true;
    }

    /** The bits themselves, for saving; live, not a copy. */
    long[] bits() {
        return bits;
    }

    private int index(long chunkKey) {
        int dx = ChunkPos.getX(chunkKey) - centerChunkX + chunkRadius;
        int dz = ChunkPos.getZ(chunkKey) - centerChunkZ + chunkRadius;
        if (dx < 0 || dz < 0 || dx >= side || dz >= side) {
            return -1;
        }
        return dz * side + dx;
    }
}
