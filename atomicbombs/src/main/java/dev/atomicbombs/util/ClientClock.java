package dev.atomicbombs.util;

import net.minecraft.world.level.Level;

/**
 * The level's game time as the client effects read it: held, rather than set back, when a lagging server's time update
 * rewinds the client's clock.
 */
public final class ClientClock {
    /** The clock, following whichever level the client is in. */
    private static final ForwardTime TIME = new ForwardTime();

    private ClientClock() {
    }

    /** The level's game time in whole ticks, never less than it was. */
    public static long ticks(Level level) {
        return TIME.ticks(level, level.getGameTime());
    }

    /** The level's game time into the frame being drawn, never less than it was. */
    public static double time(Level level, double partialTick) {
        return TIME.time(level, level.getGameTime() + partialTick);
    }
}
