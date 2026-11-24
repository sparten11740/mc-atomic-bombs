package dev.atomicbombs.detonation.terrain;

/**
 * Whether ground round a blast was out of the fireball's sight: something nearer, on the line from it to the
 * fireball, standing above that line. Heights are taken under any canopy, so trunks, walls and rock cast shadows and
 * leaves, which burn off, do not. Each column looks only a short way in toward ground zero, so any chunk can be
 * worked out on its own with no table for the whole blast; longer shadows are cut short.
 */
final class BurnShadows {
    /** What {@link Heights#top} gives for a column that is not loaded: it neither casts a shadow nor is tested. */
    static final int UNKNOWN = Integer.MIN_VALUE;
    /** How far in toward ground zero a column looks for cover. */
    static final int MAX_LENGTH = 48;
    /** How far over its top a column is tested, so ground level with its neighbours is not shadowed by them. */
    private static final double CLEARANCE = 0.1;

    /** The heights shadows are worked out from, by offset from ground zero. */
    interface Heights {
        /** The y just over the highest block in a column that casts a shadow, or {@link #UNKNOWN}. */
        int top(int dx, int dz);
    }

    private final double fireballY;
    private final int worldTop;
    private final Heights heights;

    /** Shadows from a fireball at a height over ground zero, in a world whose blocks stop below `worldTop`. */
    BurnShadows(double fireballY, int worldTop, Heights heights) {
        this.fireballY = fireballY;
        this.worldTop = worldTop;
        this.heights = heights;
    }

    /** Whether the ground at a column, by offset from ground zero, lies in a shadow. */
    boolean shadowed(int dx, int dz) {
        int ground = heights.top(dx, dz);
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (ground == UNKNOWN || distance < 1.0) {
            return false;
        }
        double fromY = ground + CLEARANCE;
        // How far the line to the fireball climbs with each block in toward ground zero.
        double climb = (fireballY - fromY) / distance;
        double stepX = -dx / distance;
        double stepZ = -dz / distance;
        for (int step = 1; step <= MAX_LENGTH && step < distance; step++) {
            double lineY = fromY + climb * step;
            if (lineY >= worldTop) {
                return false;
            }
            int top = heights.top((int) Math.round(dx + stepX * step), (int) Math.round(dz + stepZ * step));
            if (top != UNKNOWN && top > lineY) {
                return true;
            }
        }
        return false;
    }
}
