package dev.atomicbombs.block;

import dev.atomicbombs.util.WorldBounds;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * What the bombs built of many blocks (the Fat Man, Sundial) share: where a bomb goes and whether it fits before it is
 * placed, and putting it together or taking it apart in one go. Meanwhile its parts' own neighbour reactions stand down, so each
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
        return firstInTheWay(context, parts, state -> false) == null;
    }

    /**
     * The first of a bomb's positions it cannot take: outside the world, or holding a block that is neither replaceable
     * nor one the bomb clears away when it is placed. Null if it fits.
     */
    @Nullable
    static BlockPos firstInTheWay(BlockPlaceContext context, Iterable<BlockPos> parts, Predicate<BlockState> clearsAway) {
        Level level = context.getLevel();
        for (BlockPos pos : parts) {
            if (!WorldBounds.contains(level, pos)) {
                return pos;
            }
            BlockState state = level.getBlockState(pos);
            if (!state.canBeReplaced(context) && !clearsAway.test(state)) {
                return pos;
            }
        }
        return null;
    }

    /**
     * The anchor (the back left block at the foot) of a bomb segments long along its facing and columns wide, placed so
     * that the middle of the ground it stands on is where it was clicked: on the nearest block corner for an even size,
     * the nearest block's middle for an odd one.
     */
    static BlockPos centredAnchor(Vec3 click, int y, Direction facing, int segments, int columns) {
        Direction right = facing.getClockWise();
        double middleX = snap(click.x, segments * Math.abs(facing.getStepX()) + columns * Math.abs(right.getStepX()));
        double middleZ = snap(click.z, segments * Math.abs(facing.getStepZ()) + columns * Math.abs(right.getStepZ()));
        // The anchor block's middle lies half the bomb back and to the left of the middle of its ground.
        double backX = facing.getStepX() * (segments - 1) / 2.0 + right.getStepX() * (columns - 1) / 2.0;
        double backZ = facing.getStepZ() * (segments - 1) / 2.0 + right.getStepZ() * (columns - 1) / 2.0;
        return BlockPos.containing(middleX - backX, y, middleZ - backZ);
    }

    /** A coordinate moved to the nearest block corner for an even span, or the nearest block's middle for an odd one. */
    private static double snap(double coordinate, int span) {
        return span % 2 == 0 ? Math.round(coordinate) : Math.floor(coordinate) + 0.5;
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
