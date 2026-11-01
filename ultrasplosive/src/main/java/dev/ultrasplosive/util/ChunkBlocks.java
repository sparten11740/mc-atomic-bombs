package dev.ultrasplosive.util;

import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Finds blocks in a chunk, cheaply: only sections whose palette can hold what is looked for are searched. */
public final class ChunkBlocks {
    private ChunkBlocks() {
    }

    /** Calls back for every block in the chunk that matches. */
    public static void forEach(LevelChunk chunk, Predicate<BlockState> wanted, BiConsumer<BlockPos, BlockState> found) {
        for (int index = 0; index < chunk.getSectionsCount(); index++) {
            LevelChunkSection section = chunk.getSection(index);
            if (section.hasOnlyAir() || !section.maybeHas(wanted)) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (wanted.test(state)) {
                            found.accept(chunk.getPos().getBlockAt(x, baseY + y, z), state);
                        }
                    }
                }
            }
        }
    }
}
