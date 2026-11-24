package dev.atomicbombs.detonation.terrain;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BurnShadowsTest {
    private static final int RADIUS = 120;
    /** The fireball 60 blocks over flat ground at y 64. */
    private static final double FIREBALL_Y = 124.5;
    private static final int GROUND = 65;
    private static final int WORLD_TOP = 320;

    private static BurnShadows over(BurnShadows.Heights heights) {
        return new BurnShadows(FIREBALL_Y, WORLD_TOP, heights);
    }

    @Test
    void flatGroundIsAllInTheOpen() {
        BurnShadows shadows = over((dx, dz) -> GROUND);
        for (int distance = 1; distance <= RADIUS; distance++) {
            assertFalse(shadows.shadowed(distance, 0));
            assertFalse(shadows.shadowed(0, -distance));
        }
    }

    @Test
    void groundRisingAwayFromTheBlastFacesItAndStaysInTheOpen() {
        BurnShadows shadows = over((dx, dz) -> GROUND + Math.abs(dx) / 3);
        for (int distance = 1; distance <= RADIUS; distance++) {
            assertFalse(shadows.shadowed(distance, 0));
        }
    }

    @Test
    void aWallCastsAShadowAsLongAsTheFireballsAngleGives() {
        // A wall 10 high and 11 wide at x 60: the line over it from 59.5 up falls 49.5 / 60 per block, so it meets
        // the ground about 12 blocks further out.
        BurnShadows shadows = over((dx, dz) -> dx == 60 && Math.abs(dz) <= 5 ? GROUND + 10 : GROUND);
        assertFalse(shadows.shadowed(59, 0));
        assertTrue(shadows.shadowed(61, 0));
        assertTrue(shadows.shadowed(71, 0));
        assertFalse(shadows.shadowed(74, 0));
        assertFalse(shadows.shadowed(61, 20), "beside the wall's end there is nothing in the way");
    }

    @Test
    void aValleyBehindARidgeIsInShadow() {
        BurnShadows shadows = over((dx, dz) -> dx >= 40 && dx < 50 ? GROUND + 20 : dx >= 50 ? GROUND - 10 : GROUND);
        assertTrue(shadows.shadowed(55, 0));
        assertTrue(shadows.shadowed(80, 0));
    }

    @Test
    void groundNotLoadedNeitherCastsNorTakesAShadow() {
        BurnShadows shadows = over((dx, dz) -> dx == 60 ? BurnShadows.UNKNOWN : GROUND);
        assertFalse(shadows.shadowed(60, 0));
        assertFalse(shadows.shadowed(61, 0));
    }

    @Test
    void shadowsLongerThanTheLookInAreCutShort() {
        BurnShadows shadows = over((dx, dz) -> dx == 20 ? GROUND + 55 : GROUND);
        assertTrue(shadows.shadowed(60, 0));
        assertFalse(shadows.shadowed(20 + BurnShadows.MAX_LENGTH + 1, 0));
    }
}
