package dev.atomicbombs.detonation.terrain;

import dev.atomicbombs.detonation.NukeSettings;

/**
 * How far from ground zero each ring of a crater reaches: the bowl, the rim heaved up round it, the ring of glass beyond
 * and the scorch out to its edge. Worked out in one place for the crater, the ruin that takes over beyond it and the
 * chunks kept loaded for it.
 */
record CraterRings(int bowl, int rim, int glaze, int scorch) {
    // Widths for yield 1.0; everything scales with NukeSettings.yield.
    private static final int RIM_WIDTH = 8;
    private static final int GLAZE_WIDTH = 18;
    /**
     * Beyond the glass, the thermal pulse scorches the ground: grass to bare dirt, plants and snow gone, leaves
     * stripped, thinning with distance. Ground the fireball could not see keeps its cover, which leaves the
     * silhouettes of trunks, walls and rocks printed on the land, the way shadows were burned into Hiroshima.
     */
    private static final int SCORCH_WIDTH = 28;
    /** The share of the band from the rim to the scorch's edge that is baked solid; beyond it the scorch thins out. */
    static final double SOLID_SCORCH = 0.7;

    static CraterRings of(NukeSettings settings) {
        int bowl = CraterShape.of(settings).radius();
        int rim = bowl + settings.scale(RIM_WIDTH);
        int glaze = rim + settings.scale(GLAZE_WIDTH);
        return new CraterRings(bowl, rim, glaze, glaze + settings.scale(SCORCH_WIDTH));
    }

    /** How far out the scorch is baked solid; from there it thins out to its edge. */
    int solidScorch() {
        return rim + (int) Math.round(SOLID_SCORCH * (scorch - rim));
    }
}
