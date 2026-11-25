package dev.atomicbombs.block;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class MultiblockTest {
    private static final Direction[] FACINGS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    /** The middle (x, z) of the ground a bomb of that size covers from an anchor, built the way the bombs build. */
    private static double[] middleOfGround(BlockPos anchor, Direction facing, int segments, int columns) {
        BlockPos far = anchor.relative(facing, segments - 1).relative(facing.getClockWise(), columns - 1);
        double minX = Math.min(anchor.getX(), far.getX());
        double maxX = Math.max(anchor.getX(), far.getX()) + 1;
        double minZ = Math.min(anchor.getZ(), far.getZ());
        double maxZ = Math.max(anchor.getZ(), far.getZ()) + 1;
        return new double[] {(minX + maxX) / 2, (minZ + maxZ) / 2};
    }

    @Test
    void anEvenSizedBombIsCentredOnTheCornerNearestTheClick() {
        Vec3 click = new Vec3(100.3, 64.0, 200.8);
        for (Direction facing : FACINGS) {
            BlockPos anchor = Multiblock.centredAnchor(click, 64, facing, 8, 8);
            assertArrayEquals(new double[] {100, 201}, middleOfGround(anchor, facing, 8, 8), facing.toString());
            assertEquals(64, anchor.getY());
        }
    }

    @Test
    void anOddSizedBombIsCentredOnTheMiddleOfTheBlockClicked() {
        Vec3 click = new Vec3(-5.2, 70.0, 9.9);
        for (Direction facing : FACINGS) {
            BlockPos anchor = Multiblock.centredAnchor(click, 70, facing, 3, 5);
            assertArrayEquals(new double[] {-5.5, 9.5}, middleOfGround(anchor, facing, 3, 5), facing.toString());
        }
    }
}
