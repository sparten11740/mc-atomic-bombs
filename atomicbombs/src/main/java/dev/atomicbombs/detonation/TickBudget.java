package dev.atomicbombs.detonation;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;

/**
 * Wall time per tick shared by every task of one kind in a level, however many of them are running: the first to ask
 * in a tick sets the deadline and the rest work to the same one, so ten fire rings cost no more than one.
 */
public final class TickBudget {
    private final long nanos;
    /** Per level, the game time the deadline was set at and the deadline itself. */
    private final Map<ServerLevel, long[]> deadlines = new WeakHashMap<>();

    public TickBudget(long nanos) {
        this.nanos = nanos;
    }

    /** This tick's deadline in the level, as System.nanoTime reads it. */
    public long deadline(ServerLevel level) {
        long[] entry = deadlines.computeIfAbsent(level, ignored -> new long[] {Long.MIN_VALUE, 0L});
        long now = level.getGameTime();
        if (entry[0] != now) {
            entry[0] = now;
            entry[1] = System.nanoTime() + nanos;
        }
        return entry[1];
    }
}
