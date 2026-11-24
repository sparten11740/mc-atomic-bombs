package dev.atomicbombs.detonation.terrain;

import dev.atomicbombs.detonation.BlastScale;
import dev.atomicbombs.detonation.NukeSettings;
import net.minecraft.util.Mth;

/**
 * What a crater cuts, in blocks over and under ground zero for a column some distance (squared) from it: a bowl under
 * a low dome, and over the dome a chimney up the mushroom stem, the fireball's path.
 */
record CraterShape(int radius, int depth, int domeHeight, double chimneyRadius, double chimneyHeight) {
    // At yield 1; everything scales with NukeSettings.yield, the chimney with the cloud.
    private static final int DOME_HEIGHT = 36;
    private static final int MIN_DEPTH = 4;
    /** The deepest any bowl goes, Sundial's: a wider one only gets shallower for its size, as large craters do. */
    private static final int MAX_DEPTH = 150;
    private static final int MIN_DOME = 3;

    static CraterShape of(NukeSettings settings) {
        double cloudScale = BlastScale.cloudScale(settings.yield());
        return new CraterShape(
            settings.scale(BlastScale.CRATER_RADIUS),
            Mth.clamp(settings.scale(BlastScale.CRATER_DEPTH), MIN_DEPTH, MAX_DEPTH),
            settings.scale(DOME_HEIGHT),
            BlastScale.STEM_RADIUS * cloudScale,
            BlastScale.STEM_HEIGHT * cloudScale);
    }

    /** How high the dome reaches over ground zero. */
    int domeTop(int distanceSquared) {
        return Math.max(MIN_DOME, (int) Math.round(domeHeight * falloff(distanceSquared)));
    }

    /** How high the chimney reaches over ground zero, rounded on top where the cap spreads; 0 outside it. */
    int chimneyTop(int distanceSquared) {
        double inside = chimneyRadius * chimneyRadius - distanceSquared;
        if (inside < 0) {
            return 0;
        }
        return (int) Math.round(chimneyHeight - chimneyRadius + Math.sqrt(inside));
    }

    /** How deep the bowl reaches under ground zero. */
    int bottom(int distanceSquared) {
        return (int) Math.round(depth * falloff(distanceSquared));
    }

    private double falloff(int distanceSquared) {
        return 1.0 - distanceSquared / (double) (radius * radius);
    }
}
