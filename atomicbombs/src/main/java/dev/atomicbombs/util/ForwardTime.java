package dev.atomicbombs.util;

/**
 * A time that only runs forward: each reading is the greatest yet, so a source that steps back is waited out rather
 * than followed. Readings are kept per source; a new one (another level) starts afresh. Whole ticks and fractional
 * time share one history, and a tick reading is never ahead of a time reading taken after it.
 */
public final class ForwardTime {
    private Object source;
    private long ticks;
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

    private void follow(Object source) {
        if (source != this.source) {
            this.source = source;
            ticks = Long.MIN_VALUE;
            time = Double.NEGATIVE_INFINITY;
        }
    }
}
