package dev.atomicbombs.detonation;

import dev.atomicbombs.block.Bomb;
import dev.atomicbombs.entity.SeekerBomb;
import dev.atomicbombs.util.ChunkBlocks;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A blast, or TNT, going off sets off the bombs round it: every bomb with a block in reach goes off at once, countdown
 * or not, as does every seeker out hunting. Each kind of bomb decides for itself whether it can be set off so. Only
 * chunk sections whose palette can hold a bomb are searched, so this stays cheap however far it reaches.
 */
public final class SympatheticDetonation {
    private SympatheticDetonation() {
    }

    /** Sets off every bomb within reach of a centre; their blasts are queued behind the one running (NukeDetonation). */
    public static void trigger(ServerLevel level, Vec3 center, double reach) {
        Set<BlockPos> anchors = new LinkedHashSet<>();
        int chunkX0 = SectionPos.blockToSectionCoord((int) Math.floor(center.x - reach));
        int chunkX1 = SectionPos.blockToSectionCoord((int) Math.floor(center.x + reach));
        int chunkZ0 = SectionPos.blockToSectionCoord((int) Math.floor(center.z - reach));
        int chunkZ1 = SectionPos.blockToSectionCoord((int) Math.floor(center.z + reach));
        for (int chunkX = chunkX0; chunkX <= chunkX1; chunkX++) {
            for (int chunkZ = chunkZ0; chunkZ <= chunkZ1; chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk != null) {
                    collectBombs(chunk, center, reach, anchors);
                }
            }
        }
        for (BlockPos anchor : anchors) {
            // A bomb set off earlier in this loop may have taken this one's blocks with it.
            if (level.getBlockState(anchor).getBlock() instanceof Bomb bomb) {
                bomb.detonateNow(level, anchor);
            }
        }
        for (SeekerBomb seeker : level.getEntitiesOfClass(SeekerBomb.class, new AABB(center, center).inflate(reach),
            seeker -> seeker.position().distanceToSqr(center) <= reach * reach)) {
            seeker.detonateNow(level);
        }
    }

    /** Adds the anchor of every bomb with a block in a chunk within reach of the centre. */
    private static void collectBombs(LevelChunk chunk, Vec3 center, double reach, Set<BlockPos> anchors) {
        ChunkBlocks.forEach(chunk, state -> state.getBlock() instanceof Bomb, (pos, state) -> {
            if (state.getBlock() instanceof Bomb bomb && Vec3.atCenterOf(pos).distanceToSqr(center) <= reach * reach) {
                anchors.add(bomb.anchor(pos, state).immutable());
            }
        });
    }
}
