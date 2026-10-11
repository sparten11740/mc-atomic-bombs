package dev.ultrasplosive.util;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** The "may this position be touched at all" checks the blast and the bomb make before changing a block. */
public final class WorldBounds {
    private WorldBounds() {
    }

    /** Inside the build height and the world border. */
    public static boolean contains(Level level, BlockPos pos) {
        return pos.getY() >= level.getMinBuildHeight() && pos.getY() < level.getMaxBuildHeight()
            && level.getWorldBorder().isWithinBounds(pos);
    }

    /** {@link #contains} and in a loaded chunk, so reading or setting the block will not load one. */
    public static boolean containsLoaded(Level level, BlockPos pos) {
        return contains(level, pos) && level.isLoaded(pos);
    }
}
