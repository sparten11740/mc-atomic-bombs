package dev.atomicbombs.detonation.terrain;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;

/**
 * One chunk's share of the bowl, cut from its sections without touching the level so that it can run off the server
 * thread: a section the bowl cuts through in every column becomes air at once, the others it reaches are rebuilt in
 * fresh sections without the blocks it cuts, and the new floor is dressed. The chunk's own sections are only read. What
 * has to happen on the server thread (swapping the new sections in, dropping block entities, telling the villagers'
 * points of interest) is handed back.
 */
final class BowlSectionCut {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** A block whose point of interest came or went, to report on the server thread. */
    record PoiChange(BlockPos pos, BlockState before, BlockState after) {
    }

    /** What a column's new floor becomes, or null to leave it; called off the server thread. */
    interface FloorDressing {
        @Nullable
        BlockState dress(BlockState floor, int x, int z, int distanceSquared);
    }

    /** The new sections, by index; null where a section is left as it was. */
    final LevelChunkSection[] replaced;
    /** Block entities whose blocks were cut. */
    final List<BlockPos> blockEntities = new ArrayList<>();
    final List<PoiChange> poiChanges = new ArrayList<>();
    /** The columns in which anything changed, by {@link CutRanges#column}. */
    final boolean[] changedColumns = new boolean[CutRanges.COLUMNS];
    /** The floor blocks dressed, by block. */
    final Reference2IntOpenHashMap<Block> dressed = new Reference2IntOpenHashMap<>();
    int removedBlocks;
    int unbreakableBlocks;

    private final LevelChunkSection[] sections;
    private final int minY;
    private final int chunkMinX;
    private final int chunkMinZ;
    private final CutRanges ranges;
    private final Supplier<PalettedContainer<BlockState>> emptyStates;

    private BowlSectionCut(
        LevelChunkSection[] sections, int minY, int chunkMinX, int chunkMinZ, CutRanges ranges,
        Supplier<PalettedContainer<BlockState>> emptyStates
    ) {
        this.sections = sections;
        this.minY = minY;
        this.chunkMinX = chunkMinX;
        this.chunkMinZ = chunkMinZ;
        this.ranges = ranges;
        this.emptyStates = emptyStates;
        this.replaced = new LevelChunkSection[sections.length];
    }

    /**
     * Cuts the bowl out of a chunk's sections (whose lowest y is minY) by its ranges and dresses the floor of every
     * bowl column. centerX and centerZ are ground zero, for the dressing's distance; emptyStates makes an all-air
     * block-state container (see {@link #emptyStates}).
     */
    static BowlSectionCut cut(
        LevelChunkSection[] sections, int minY, int chunkMinX, int chunkMinZ, CutRanges ranges, int centerX, int centerZ,
        Supplier<PalettedContainer<BlockState>> emptyStates, FloorDressing dressing
    ) {
        BowlSectionCut cut = new BowlSectionCut(sections, minY, chunkMinX, chunkMinZ, ranges, emptyStates);
        for (int index = 0; index < sections.length; index++) {
            cut.cutSection(index);
        }
        cut.dressFloor(centerX, centerZ, dressing);
        return cut;
    }

    /** A fresh all-air block-state container for one section; safe to make off the server thread. */
    static Supplier<PalettedContainer<BlockState>> emptyStates(Level level) {
        //? if >=1.21.11 {
        /*return level.palettedContainerFactory()::createForBlockStates;
        *///?} else {
        return () -> new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, AIR, PalettedContainer.Strategy.SECTION_STATES);
        //?}
    }

    private static boolean unbreakable(BlockState state) {
        return state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) < 0;
    }

    /** A block the cut cannot simply drop with its section: one it leaves standing or has to report. */
    private static boolean needsCare(BlockState state) {
        return state.hasBlockEntity() || PoiTypes.hasPoi(state) || unbreakable(state);
    }

    private void cutSection(int index) {
        LevelChunkSection section = sections[index];
        int sectionMinY = minY + index * 16;
        if (section.hasOnlyAir() || !ranges.touchesSection(sectionMinY)) {
            return;
        }
        if (ranges.coversSection(sectionMinY) && !section.getStates().maybeHas(BowlSectionCut::needsCare)) {
            section.getStates().count((state, count) -> {
                if (!state.isAir()) {
                    removedBlocks += count;
                }
            });
            replaced[index] = new LevelChunkSection(emptyStates.get(), section.getBiomes());
            Arrays.fill(changedColumns, true);
            return;
        }
        LevelChunkSection rebuilt = new LevelChunkSection(emptyStates.get(), section.getBiomes());
        boolean cutAny = false;
        for (int localZ = 0; localZ < 16; localZ++) {
            for (int localX = 0; localX < 16; localX++) {
                int column = CutRanges.column(localX, localZ);
                for (int localY = 0; localY < 16; localY++) {
                    BlockState state = section.getBlockState(localX, localY, localZ);
                    if (state.isAir()) {
                        continue;
                    }
                    int y = sectionMinY + localY;
                    if (y >= ranges.bottom(column) && y <= ranges.top(column)) {
                        if (!unbreakable(state)) {
                            report(state, AIR, chunkMinX + localX, y, chunkMinZ + localZ);
                            removedBlocks++;
                            changedColumns[column] = true;
                            cutAny = true;
                            continue;
                        }
                        unbreakableBlocks++;
                    }
                    rebuilt.setBlockState(localX, localY, localZ, state, false);
                }
            }
        }
        if (cutAny) {
            replaced[index] = rebuilt;
        }
    }

    /** Dresses the block under every bowl column's cut, in the cut's own section or a fresh copy of the chunk's. */
    private void dressFloor(int centerX, int centerZ, FloorDressing dressing) {
        for (int localZ = 0; localZ < 16; localZ++) {
            for (int localX = 0; localX < 16; localX++) {
                int column = CutRanges.column(localX, localZ);
                int floorY = ranges.bottom(column) - 1;
                if (!ranges.inBowl(column) || floorY < minY) {
                    continue;
                }
                int index = (floorY - minY) >> 4;
                BlockState floor = current(index).getBlockState(localX, floorY & 15, localZ);
                int x = chunkMinX + localX;
                int z = chunkMinZ + localZ;
                BlockState dressedState = dressing.dress(floor, x, z, (x - centerX) * (x - centerX) + (z - centerZ) * (z - centerZ));
                if (dressedState == null) {
                    continue;
                }
                writable(index).setBlockState(localX, floorY & 15, localZ, dressedState, false);
                report(floor, dressedState, x, floorY, z);
                dressed.addTo(dressedState.getBlock(), 1);
                changedColumns[column] = true;
            }
        }
    }

    /** Notes a block entity dropped or a point of interest gone or come with a block changing. */
    private void report(BlockState before, BlockState after, int x, int y, int z) {
        boolean poi = PoiTypes.hasPoi(before) || PoiTypes.hasPoi(after);
        if (!before.hasBlockEntity() && !poi) {
            return;
        }
        BlockPos pos = new BlockPos(x, y, z);
        if (before.hasBlockEntity()) {
            blockEntities.add(pos);
        }
        if (poi) {
            poiChanges.add(new PoiChange(pos, before, after));
        }
    }

    /** The section at an index as it stands in this cut so far. */
    private LevelChunkSection current(int index) {
        return replaced[index] != null ? replaced[index] : sections[index];
    }

    /**
     * The section at an index to write to: the cut's own, or a fresh copy of the chunk's made the first time. Never
     * PalettedContainer.copy(): its palette keeps the original's resize handler, so a write to it can grow the live
     * section's palette instead.
     */
    private LevelChunkSection writable(int index) {
        if (replaced[index] == null) {
            LevelChunkSection original = sections[index];
            LevelChunkSection copy = new LevelChunkSection(emptyStates.get(), original.getBiomes());
            for (int localY = 0; localY < 16; localY++) {
                for (int localZ = 0; localZ < 16; localZ++) {
                    for (int localX = 0; localX < 16; localX++) {
                        BlockState state = original.getBlockState(localX, localY, localZ);
                        if (!state.isAir()) {
                            copy.setBlockState(localX, localY, localZ, state, false);
                        }
                    }
                }
            }
            replaced[index] = copy;
        }
        return replaced[index];
    }
}
