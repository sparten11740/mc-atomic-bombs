package dev.atomicbombs.detonation.terrain;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CutRangesTest {
    /** Every column cut from bottom to top. */
    private static CutRanges allColumns(int bottom, int top) {
        CutRanges ranges = new CutRanges();
        for (int localX = 0; localX < 16; localX++) {
            for (int localZ = 0; localZ < 16; localZ++) {
                ranges.set(localX, localZ, bottom, top);
            }
        }
        return ranges;
    }

    @Test
    void aChunkOutsideTheBowlTouchesNothing() {
        CutRanges ranges = new CutRanges();
        assertFalse(ranges.inBowl(CutRanges.column(3, 7)));
        assertFalse(ranges.touchesSection(0));
        assertFalse(ranges.coversSection(0));
    }

    @Test
    void sectionsInsideEveryColumnsCutAreCoveredAndTheEdgesOnlyTouched() {
        CutRanges ranges = allColumns(-7, 319);
        assertTrue(ranges.coversSection(0));
        assertTrue(ranges.coversSection(304));
        assertFalse(ranges.coversSection(-16), "the floor's section is only cut down to -7");
        assertTrue(ranges.touchesSection(-16));
        assertFalse(ranges.touchesSection(-32));
    }

    @Test
    void oneShallowColumnKeepsItsSectionsFromBeingCovered() {
        CutRanges ranges = allColumns(0, 100);
        ranges.set(5, 9, 40, 100);
        assertFalse(ranges.coversSection(32));
        assertTrue(ranges.coversSection(48));
        assertTrue(ranges.touchesSection(32));
    }

    @Test
    void aBowlColumnThatCutsNothingTouchesNoSectionButStaysInTheBowl() {
        CutRanges ranges = new CutRanges();
        ranges.set(0, 0, 70, 69);
        assertTrue(ranges.inBowl(CutRanges.column(0, 0)));
        assertFalse(ranges.touchesSection(64));
    }
}
