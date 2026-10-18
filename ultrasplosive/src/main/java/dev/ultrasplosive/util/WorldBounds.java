package dev.ultrasplosive.util;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;

/** The "may this position be touched at all" checks the blast and the bomb make before changing a block. */
public final class WorldBounds {
    private WorldBounds() {
    }

    /** The lowest buildable y. */
    public static int minY(LevelHeightAccessor level) {
        //? if >=1.21.2 {
        /*return level.getMinY();
        *///?} else {
        return level.getMinBuildHeight();
        //?}
    }

    /** One above the highest buildable y. */
    public static int maxYExclusive(LevelHeightAccessor level) {
        return minY(level) + level.getHeight();
    }

    /** Inside the build height and the world border. */
    public static boolean contains(Level level, BlockPos pos) {
        return pos.getY() >= minY(level) && pos.getY() < maxYExclusive(level) && level.getWorldBorder().isWithinBounds(pos);
    }

    /** {@link #contains} and in a loaded chunk, so reading or setting the block will not load one. */
    public static boolean containsLoaded(Level level, BlockPos pos) {
        return contains(level, pos) && level.isLoaded(pos);
    }
}
