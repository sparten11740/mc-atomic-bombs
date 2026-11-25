package dev.atomicbombs.detonation.terrain;

import java.util.Arrays;

/**
 * How far the bowl reaches in each column of one chunk: the lowest and highest y it cuts, or nothing outside the bowl.
 * A bowl column may cut nothing (its top under its bottom) and still have its floor dressed.
 */
final class CutRanges {
    /** Columns in a chunk, indexed by {@link #column}. */
    static final int COLUMNS = 256;
    private static final int SECTION_HEIGHT = 16;

    private final int[] bottoms = new int[COLUMNS];
    private final int[] tops = new int[COLUMNS];

    CutRanges() {
        Arrays.fill(bottoms, Integer.MAX_VALUE);
        Arrays.fill(tops, Integer.MIN_VALUE);
    }

    static int column(int localX, int localZ) {
        return localZ << 4 | localX;
    }

    /** Puts a column in the bowl, cutting from bottom up to top (nothing if top is under bottom). */
    void set(int localX, int localZ, int bottom, int top) {
        bottoms[column(localX, localZ)] = bottom;
        tops[column(localX, localZ)] = top;
    }

    boolean inBowl(int column) {
        return bottoms[column] != Integer.MAX_VALUE;
    }

    int bottom(int column) {
        return bottoms[column];
    }

    int top(int column) {
        return tops[column];
    }

    /** Whether every column is cut through the whole section starting at sectionMinY. */
    boolean coversSection(int sectionMinY) {
        int sectionMaxY = sectionMinY + SECTION_HEIGHT - 1;
        for (int column = 0; column < COLUMNS; column++) {
            if (bottoms[column] > sectionMinY || tops[column] < sectionMaxY) {
                return false;
            }
        }
        return true;
    }

    /** Whether any column is cut somewhere in the section starting at sectionMinY. */
    boolean touchesSection(int sectionMinY) {
        int sectionMaxY = sectionMinY + SECTION_HEIGHT - 1;
        for (int column = 0; column < COLUMNS; column++) {
            if (bottoms[column] <= tops[column] && bottoms[column] <= sectionMaxY && tops[column] >= sectionMinY) {
                return true;
            }
        }
        return false;
    }
}
