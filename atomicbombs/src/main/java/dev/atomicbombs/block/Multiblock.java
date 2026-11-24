package dev.atomicbombs.block;

import dev.atomicbombs.util.WorldBounds;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * What the bombs built of many blocks (the Fat Man, Sundial) share: checking a bomb fits before it is placed, and
 * putting it together or taking it apart in one go. Meanwhile its parts' own neighbour reactions stand down, so each
 * block placed or removed does not set off a search of the whole bomb, nor a removal of the rest that starts over.
 */
final class Multiblock {
    /** How a part is removed with the rest: neighbours told, nothing dropped, as the bomb drops whole from its anchor. */
    static final int REMOVE_FLAGS = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;
    /** Set while {@link #rebuild} runs; per thread, as the client and an integrated server each place blocks. */
    private static final ThreadLocal<Boolean> BUSY = ThreadLocal.withInitial(() -> false);

    private Multiblock() {
    }

    /** Whether every one of a bomb's positions lies inside the world with room to place into. */
    static boolean fits(BlockPlaceContext context, Iterable<BlockPos> parts) {
        Level level = context.getLevel();
        for (BlockPos pos : parts) {
            if (!WorldBounds.contains(level, pos) || !level.getBlockState(pos).canBeReplaced(context)) {
                return false;
            }
        }
        return true;
    }

    /** Whether a bomb is being put together or taken apart on this thread right now. */
    static boolean busy() {
        return BUSY.get();
    }

    /** Puts a bomb together or takes it apart; a call made while one is under way (a part removed) does nothing. */
    static void rebuild(Runnable work) {
        if (BUSY.get()) {
            return;
        }
        BUSY.set(true);
        try {
            work.run();
        } finally {
            BUSY.remove();
        }
    }
}
