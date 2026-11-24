package dev.atomicbombs.detonation.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.atomicbombs.detonation.NukeSettings;
import org.junit.jupiter.api.Test;

class CraterShapeTest {
    /** Yield 1.3: a 78-block bowl 39 deep under a 47-block dome, the stem 169 tall and 19.5 wide at its foot. */
    private static final CraterShape FAT_MAN = CraterShape.of(NukeSettings.DEFAULT);
    private static final CraterShape SUNDIAL = CraterShape.of(
        new NukeSettings(NukeSettings.SUNDIAL_YIELD, 1, true, true, NukeSettings.MAX_FALLOUT, true));

    private static int squared(int distance) {
        return distance * distance;
    }

    @Test
    void chimneyRisesAsHighAsTheStemOverGroundZero() {
        assertEquals(47, FAT_MAN.domeTop(0));
        assertEquals(169, FAT_MAN.chimneyTop(0));
    }

    @Test
    void chimneyIsAsWideAsTheStemsFoot() {
        assertTrue(FAT_MAN.chimneyTop(squared(19)) > FAT_MAN.domeTop(squared(19)));
        assertEquals(0, FAT_MAN.chimneyTop(squared(20)));
        assertEquals(0, FAT_MAN.chimneyTop(squared(14) + squared(14)));
    }

    @Test
    void chimneyIsRoundedOnTop() {
        assertEquals(154, FAT_MAN.chimneyTop(squared(19)));
        assertEquals(157, FAT_MAN.chimneyTop(squared(18)));
    }

    @Test
    void chimneyStopsGrowingWithTheCloudWhileTheDomeDoesNot() {
        assertEquals(600, SUNDIAL.domeTop(0));
        assertEquals(390, SUNDIAL.chimneyTop(0));
        assertEquals(0, SUNDIAL.chimneyTop(squared(46)));
    }

    @Test
    void sundialsBowlIsTwoThousandBlocksAcrossButNoDeeperThanAnyOther() {
        assertEquals(1000, SUNDIAL.radius());
        assertEquals(150, SUNDIAL.bottom(0));
    }

    @Test
    void bowlDeepensTowardGroundZeroAndTheDomeKeepsALip() {
        assertEquals(39, FAT_MAN.bottom(0));
        assertEquals(0, FAT_MAN.bottom(squared(78)));
        assertEquals(3, FAT_MAN.domeTop(squared(78)));
    }
}
