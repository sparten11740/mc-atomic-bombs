package dev.atomicbombs.block;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;

/**
 * Opening a bomb's control panel from its block, on the client. The client installs a panel for each kind of bomb at
 * startup, so the blocks never touch client code; on a server nothing is installed and nothing opens.
 */
public final class BombPanels {
    /** What opens the panel, by the bomb's block class. */
    private static final Map<Class<? extends Block>, Consumer<BlockPos>> OPENERS = new HashMap<>();

    private BombPanels() {
    }

    /** Installs what opens the panel of a kind of bomb block. */
    public static void setOpener(Class<? extends Block> bomb, Consumer<BlockPos> opener) {
        OPENERS.put(bomb, opener);
    }

    /** Opens the panel of a bomb block for the bomb at a position, its anchor if it is a multiblock. */
    public static void open(Block bomb, BlockPos pos) {
        Consumer<BlockPos> opener = OPENERS.get(bomb.getClass());
        if (opener != null) {
            opener.accept(pos);
        }
    }
}
