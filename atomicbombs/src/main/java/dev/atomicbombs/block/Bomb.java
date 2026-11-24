package dev.atomicbombs.block;

import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One of the mod's bombs as a block, whichever kind: what chain reactions, chunk holding and the script commands ask
 * of every bomb alike. A multiblock answers at its anchor, whichever of its blocks was asked.
 */
public interface Bomb {
    /** The block the whole bomb is known by: a multiblock's anchor, the block itself otherwise. */
    BlockPos anchor(BlockPos pos, BlockState state);

    /** Whether the bomb at an anchor is counting down. */
    boolean isArmed(Level level, BlockPos anchor);

    /** Seconds left on the countdown of the bomb at an anchor; only meaningful while it is armed. */
    int secondsLeft(Level level, BlockPos anchor);

    /** Whether the bomb at an anchor still needs its chunk ticking: while armed, and while anything is still to come. */
    default boolean holdsChunk(Level level, BlockPos anchor) {
        return isArmed(level, anchor);
    }

    /** Starts the countdown, as its lever, panel or a redstone signal would; false if it cannot be armed as it is. */
    boolean arm(ServerLevel level, BlockPos anchor);

    /** Cancels the countdown. */
    void disarm(ServerLevel level, BlockPos anchor);

    /** Sets the bomb off at once, as another blast or TNT going off beside it does; a bomb that cannot go off so ignores it. */
    void detonateNow(ServerLevel level, BlockPos anchor);

    /**
     * Sets what its panel would, from settings given by name (null for one not given), before it is armed by a script;
     * throws IllegalArgumentException for a value it cannot take. A bomb without such settings has nothing to set.
     */
    default void configure(ServerLevel level, BlockPos anchor, Function<String, String> settings) {
    }

    /** Hands over what its panel is set to, by name, for listings; a bomb without settings has nothing to add. */
    default void describe(Level level, BlockPos anchor, BiConsumer<String, Object> fields) {
    }
}
