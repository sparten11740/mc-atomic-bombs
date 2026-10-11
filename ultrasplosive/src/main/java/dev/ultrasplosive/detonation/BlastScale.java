package dev.ultrasplosive.detonation;

/**
 * The blast's footprint at yield 1, shared by every part of it that has to agree: the crater the debris is
 * thrown from, the dust wall the knockback rides on, the fires' ring around the crater. Each subsystem scales
 * these with {@link NukeSettings#scale}.
 */
public final class BlastScale {
    /** Radius of the crater bowl. The fires start at its edge, and the debris is thrown from it. */
    public static final int CRATER_RADIUS = 60;
    public static final int CRATER_DEPTH = 30;
    /** Inside the fireball nothing survives. */
    public static final double FIREBALL_RADIUS = 22.0;
    /** Out to the thermal radius everything living catches fire, and the fires' ring ends. */
    public static final int THERMAL_RADIUS = 90;
    /** How far the blast wave runs: the dust wall, the knockback that rides on it and the ground shake. */
    public static final double BLAST_WAVE_RADIUS = 160.0;
    /** Ticks the blast wave takes to reach its full radius. */
    public static final int BLAST_WAVE_TICKS = 70;
    /** Nothing this close to ground zero is thrown: it is inside the fireball, already gone. */
    public static final double WAVE_DEAD_ZONE = 12.0;
    /** How fast the sound of the blast travels, in blocks per tick (sped up from the real ~17 for gameplay). */
    public static final double SOUND_BLOCKS_PER_TICK = 8.0;
    /** Players this close see the blast's lingering effects: the crater's dust fog and the afterglow. */
    public static final double LINGER_VIEW_DISTANCE = 192.0;

    private BlastScale() {
    }

    /** 0..1 progress of the blast wave's front at an age, eased out: it tears away fast and slows as it spreads. */
    public static double waveProgress(int age) {
        double t = Math.min(1.0, age / (double) BLAST_WAVE_TICKS);
        return 1.0 - (1.0 - t) * (1.0 - t);
    }

    /** Derivative of {@link #waveProgress} per tick, for launching things at the front's current speed. */
    public static double waveProgressPerTick(int age) {
        double t = Math.min(1.0, age / (double) BLAST_WAVE_TICKS);
        return 2.0 * (1.0 - t) / BLAST_WAVE_TICKS;
    }

    /** Ticks the sound of the blast takes to reach a listener this far away. */
    public static int soundDelayTicks(double distance) {
        return (int) Math.ceil(distance / SOUND_BLOCKS_PER_TICK);
    }
}
