package dev.atomicbombs.detonation;

import dev.atomicbombs.block.NukeBlock;
import dev.atomicbombs.block.SundialBlockEntity;
import dev.atomicbombs.detonation.terrain.CraterDestruction;
import dev.atomicbombs.util.ChunkBlocks;
import dev.atomicbombs.util.Nbt;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Keeps a bomb's world running with nobody near it. Blocks only tick around a player, so without this a countdown
 * stops the moment everyone walks away; and terrain work skips what is not loaded, so a blast with nobody around
 * leaves a crater cut off at the chunk borders.
 *
 * <p>An armed bomb's own chunk is force-loaded, and let go of once nothing in it is armed. That is checked here rather
 * than at every way a bomb can stop being armed (disarmed, detonated, broken, swept up by another blast, replaced by a
 * command), and it covers several bombs sharing a chunk. A chunk already forced by something else, such as /forceload,
 * is left as it is. The blast's footprint around it only has to stay loaded, which a ticket that runs out by itself
 * does: nothing has to remember to release it.
 */
public final class BlastChunks {
    /** How often a footprint's ticket has to be renewed; it lasts 300 ticks. */
    public static final int RENEW_TICKS = 100;
    /**
     * The widest footprint kept loaded, a Fat Man's at up to about twice its yield. Anything wider is dug where its
     * ground is loaded, the rest as it loads (CraterDestruction), rather than holding hundreds of chunks for it.
     */
    private static final int MAX_FOOTPRINT_CHUNKS = 14;
    private static final int CHECK_INTERVAL_TICKS = 20;
    private static final LevelTasks<Held> HELD = LevelTasks.concurrent(Integer.MAX_VALUE);

    private BlastChunks() {
    }

    /** One chunk forced for armed bombs, until none is left in it. */
    private record Held(int chunkX, int chunkZ) implements LevelTasks.Task {
        @Override
        public boolean tick(ServerLevel level) {
            if (level.getGameTime() % CHECK_INTERVAL_TICKS != 0) {
                return false;
            }
            LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (chunk == null || hasArmedBomb(chunk)) {
                return false;
            }
            level.setChunkForced(chunkX, chunkZ, false);
            return true;
        }
    }

    /** Keeps an armed bomb's chunk ticking and what its blast will reach loaded; call again within RENEW_TICKS. */
    public static void holdFuse(ServerLevel level, BlockPos anchor, NukeSettings settings) {
        int chunkX = SectionPos.blockToSectionCoord(anchor.getX());
        int chunkZ = SectionPos.blockToSectionCoord(anchor.getZ());
        if (level.setChunkForced(chunkX, chunkZ, true)) {
            HELD.add(level, new Held(chunkX, chunkZ));
        }
        keepFootprintLoaded(level, anchor, settings);
    }

    /** Keeps what a blast at this point reaches loaded for the next 300 ticks. */
    public static void keepFootprintLoaded(ServerLevel level, BlockPos center, NukeSettings settings) {
        ChunkPos chunk = new ChunkPos(center);
        //? if >=1.21.5 {
        /*level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, chunk, footprintChunks(settings));
        *///?} else {
        level.getChunkSource().addRegionTicket(TicketType.PORTAL, chunk, footprintChunks(settings), center.immutable());
        //?}
    }

    /** Whether everything a blast at this point reaches has finished loading. */
    public static boolean isFootprintLoaded(ServerLevel level, BlockPos center, NukeSettings settings) {
        int radius = footprintChunks(settings);
        int chunkX = SectionPos.blockToSectionCoord(center.getX());
        int chunkZ = SectionPos.blockToSectionCoord(center.getZ());
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (level.getChunkSource().getChunkNow(chunkX + dx, chunkZ + dz) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int footprintChunks(NukeSettings settings) {
        return Math.min(MAX_FOOTPRINT_CHUNKS, SectionPos.blockToSectionCoord(CraterDestruction.reach(settings)) + 1);
    }

    private static boolean hasArmedBomb(LevelChunk chunk) {
        for (BlockEntity entity : chunk.getBlockEntities().values()) {
            if (entity instanceof SundialBlockEntity sundial && sundial.isArmed()) {
                return true;
            }
        }
        boolean[] armed = {false};
        ChunkBlocks.forEach(chunk, BlastChunks::isArmedFatMan, (pos, state) -> armed[0] = true);
        return armed[0];
    }

    private static boolean isArmedFatMan(BlockState state) {
        return state.getBlock() instanceof NukeBlock && state.getValue(NukeBlock.FUSE) > 0;
    }

    /** The level's held chunks, for {@link BlastSavedData}: forced chunks persist, so who forced them must too. */
    static ListTag save(ServerLevel level) {
        ListTag list = new ListTag();
        for (Held held : HELD.in(level)) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("x", held.chunkX());
            tag.putInt("z", held.chunkZ());
            list.add(tag);
        }
        return list;
    }

    static void load(ServerLevel level, List<CompoundTag> list) {
        for (CompoundTag tag : list) {
            HELD.add(level, new Held(Nbt.getInt(tag, "x"), Nbt.getInt(tag, "z")));
        }
    }
}
