package dev.atomicbombs.detonation.terrain;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Blast work written straight into chunk sections, for the crater and the ruin alike. Going through the sections skips
 * per-block neighbour updates, lighting and packets; afterwards each chunk's heightmaps and sky-light sources are rebuilt,
 * the light engine re-checks the changed spots, and the chunk is resent whole once its light has settled, which is far
 * smaller than thousands of block updates.
 */
final class ChunkEdits {
    /** Ticks a rewritten chunk waits for the light engine before it is resent, so it arrives with settled light. */
    private static final int RESEND_DELAY_TICKS = 4;
    /** Chunks resent per tick at most, so a big crater does not flood the players' connections; the rest follow. */
    private static final int RESENDS_PER_TICK = 32;

    private final ArrayDeque<PendingResend> pendingResends = new ArrayDeque<>();
    /** The chunks queued to be resent; one queued again before it goes out picks up the new changes anyway. */
    private final Set<LevelChunk> queued = Collections.newSetFromMap(new IdentityHashMap<>());

    private record PendingResend(LevelChunk chunk, long dueTick) {
    }

    /**
     * Writes a block straight into a chunk's section and notes the spot for the light engine. A point of interest
     * written over (a bed, a job site, a bell) is struck from the villagers' records, as setBlock would.
     */
    static void write(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState state, List<BlockPos> lightChecks) {
        BlockState old = chunk.getSection(chunk.getSectionIndex(pos.getY()))
            .setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, state, false);
        BlockPos at = pos.immutable();
        level.onBlockStateChange(at, old, state);
        lightChecks.add(at);
    }

    /**
     * Rebuilds a rewritten chunk's heightmaps and sky-light sources, tells the light engine which sections emptied
     * and re-checks the given spots (sky light then floods down any air opened under them on its own), and queues
     * the chunk to be resent.
     */
    void finish(ServerLevel level, LevelChunk chunk, List<BlockPos> lightChecks) {
        chunk.setUnsaved(true);
        Set<Heightmap.Types> heightmaps = chunk.getPersistedStatus().heightmapsAfter();
        // Priming only sets columns where it finds a block, so one cut down to nothing would keep its old height.
        for (Heightmap.Types type : heightmaps) {
            chunk.setHeightmap(type, new long[chunk.getOrCreateHeightmapUnprimed(type).getRawData().length]);
        }
        Heightmap.primeHeightmaps(chunk, heightmaps);
        // Where each column's sky light starts: the light engine reads it, and writing the sections did not update it.
        chunk.initializeLightSources();
        ThreadedLevelLightEngine lightEngine = level.getChunkSource().getLightEngine();
        for (int index = 0; index < chunk.getSectionsCount(); index++) {
            SectionPos section = SectionPos.of(chunk.getPos(), chunk.getSectionYFromSectionIndex(index));
            lightEngine.updateSectionStatus(section, chunk.getSection(index).hasOnlyAir());
        }
        for (BlockPos check : lightChecks) {
            lightEngine.checkBlock(check);
        }
        if (queued.add(chunk)) {
            pendingResends.add(new PendingResend(chunk, level.getGameTime() + RESEND_DELAY_TICKS));
        }
    }

    /** Sends the rewritten chunks whose light has had time to settle to everyone who has them loaded, a few per tick. */
    void resend(ServerLevel level) {
        ChunkMap chunkMap = level.getChunkSource().chunkMap;
        for (int sent = 0; sent < RESENDS_PER_TICK && !pendingResends.isEmpty(); sent++) {
            if (pendingResends.peek().dueTick() > level.getGameTime()) {
                break;
            }
            LevelChunk chunk = pendingResends.poll().chunk();
            queued.remove(chunk);
            Packet<?> packet = new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null);
            for (ServerPlayer player : chunkMap.getPlayers(chunk.getPos(), false)) {
                player.connection.send(packet);
            }
        }
    }

    boolean resendsPending() {
        return !pendingResends.isEmpty();
    }
}
