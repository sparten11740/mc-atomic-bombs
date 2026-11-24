package dev.atomicbombs.util;

import java.lang.ref.WeakReference;

/**
 * A time that only runs forward: each reading is the greatest yet, so a source that steps back is waited out rather
 * than followed. Readings are kept per source; a new one (another level) starts afresh. Whole ticks and fractional
 * time share one history, and a tick reading is never ahead of a time reading taken after it.
 */
public final class ForwardTime {
    /** Held weakly, so a level the player has left is not kept alive by the clock. */
    private WeakReference<Object> source = new WeakReference<>(null);
    /** The greatest whole tick read from the source so far. */
    private long ticks;
    /** The greatest time read from the source so far, never behind ticks. */
    private double time;

    /** The greatest whole tick read from this source so far, now included. */
    public long ticks(Object source, long now) {
        follow(source);
        ticks = Math.max(ticks, now);
        time = Math.max(time, ticks);
        return ticks;
    }

    /** The greatest time read from this source so far, now included. */
    public double time(Object source, double now) {
        follow(source);
        time = Math.max(time, now);
        return time;
    }

    /** Starts the history afresh if the readings now come from another source. */
    private void follow(Object source) {
        if (source != this.source.get()) {
            this.source = new WeakReference<>(source);
            ticks = Long.MIN_VALUE;
            time = Double.NEGATIVE_INFINITY;
        }
    }
}
