package dev.atomicbombs.detonation.terrain;

import com.mojang.logging.LogUtils;
import dev.atomicbombs.detonation.BlastScale;
import dev.atomicbombs.detonation.LevelTasks;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.detonation.TickBudget;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.util.Particles;
import dev.atomicbombs.util.WorldBounds;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

public final class BlastFires {
    // Sizes for yield 1.0; the ring of fire and the number of fires scale with NukeSettings.yield.
    // The ring of fires runs from the crater edge out to the end of the thermal pulse.
    private static final int INNER_RADIUS = BlastScale.CRATER_RADIUS;
    private static final int OUTER_RADIUS = BlastScale.THERMAL_RADIUS;
    /**
     * Each column is scanned from its top down to this far under the ground beneath any canopy (overhangs, cave
     * mouths, the foot of a wall), however high or low it lies.
     */
    private static final int FLAME_DEPTH = 8;
    private static final int CHECKS_PER_TICK = 2048;
    private static final int FIRES_PER_TICK = 64;
    private static final int FIRES_PER_BLAST = 768;
    /** The share of a blast's fires scattered over the open ground; the rest go to whatever burns. */
    private static final double SCATTERED_SHARE = 0.25;
    private static final int MAX_FIRES_PER_BLAST = 6144;
    // Some of the fires keep sending up tall columns of smoke long after the flames themselves have died down.
    private static final int SMOKE_TICKS = 1800;
    private static final int SMOKE_SOURCE_STRIDE = 6;
    private static final int MAX_SMOKE_SOURCES = 120;
    /** How close to a smoke column a player has to be to be sent it. */
    private static final double SMOKE_VIEW_DISTANCE = 224.0;
    /** Wall time per tick for placing fires, all rings together. */
    private static final TickBudget BUDGET = new TickBudget(8_000_000L);
    private static final int UPDATE_FLAGS = Block.UPDATE_ALL;
    private static final Direction[] FACES = Direction.values();

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final LevelTasks<FireTask> FIRES = LevelTasks.concurrent(Integer.MAX_VALUE);

    private BlastFires() {
    }

    /** How many are running in a level. */
    public static int running(ServerLevel level) {
        return FIRES.count(level);
    }

    public static void start(ServerLevel level, BlockPos center, NukeSettings settings) {
        FIRES.add(level, new FireTask(level, center.immutable(), settings));
    }

    /** The greatest common divisor, for a stride that visits every column of the ring once. */
    private static int gcd(int first, int second) {
        while (second != 0) {
            int remainder = first % second;
            first = second;
            second = remainder;
        }
        return first;
    }

    /** The two passes over the ring: scattered fires on the open ground, then everything flammable. */
    private enum Phase {
        TERRAIN, FLAMMABLES, DONE;

        Phase next() {
            return values()[ordinal() + 1];
        }
    }

    private static final class FireTask implements LevelTasks.Task {
        private final BlockPos center;
        private final int innerRadius;
        private final int outerRadius;
        /** The square round the ring the scan walks, its side and its column count. */
        private final int side;
        private final int columns;
        private final int firesPerBlast;
        private final int randomFireLimit;
        private final int firstColumn;
        private final int stride;
        private int column;
        /** The column being scanned: where it is, and the scan's height and lowest height; not scanning until set. */
        private boolean scanning;
        private int columnX;
        private int columnZ;
        private int y;
        private int bottom;
        private Phase phase = Phase.TERRAIN;
        private int fires;
        private int positionsExamined;
        private int checks;
        private int placedThisTick;
        private final List<BlockPos> smokeSources = new ArrayList<>();
        private boolean placed;
        private int smokeTicks;

        private FireTask(ServerLevel level, BlockPos center, NukeSettings settings) {
            this.center = center;
            this.innerRadius = settings.scale(INNER_RADIUS);
            this.outerRadius = settings.scale(OUTER_RADIUS);
            this.side = 2 * outerRadius + 1;
            this.columns = side * side;
            // The ring's area grows with the square of the yield, so the fire budget does too, within reason.
            double area = settings.yield() * settings.yield();
            this.firesPerBlast = (int) Math.min(MAX_FIRES_PER_BLAST, Math.round(FIRES_PER_BLAST * area));
            this.randomFireLimit = (int) Math.round(firesPerBlast * SCATTERED_SHARE);
            this.firstColumn = level.getRandom().nextInt(columns);
            int candidate;
            do {
                candidate = level.getRandom().nextInt(columns - 1) + 1;
            } while (gcd(candidate, columns) != 1);
            this.stride = candidate;
        }

        /** Places fires until the budget is spent, then keeps the smoke columns going; true when all done. */
        @Override
        public boolean tick(ServerLevel level) {
            if (!placed) {
                placed = place(level);
                if (placed) {
                    LOGGER.debug("Nuke fires at {} finished: {} fires placed (limit {}), {} positions examined, {} smoke columns",
                        center, fires, firesPerBlast, positionsExamined, smokeSources.size());
                }
                return false;
            }
            smoke(level);
            return smokeTicks >= SMOKE_TICKS || smokeSources.isEmpty();
        }

        /** Tall thin smoke from a sample of the fires, thinning out as the blaze burns down. */
        private void smoke(ServerLevel level) {
            smokeTicks++;
            if (smokeTicks % 3 != 0) {
                return;
            }
            // Only players near the ring at all are worth checking against each column.
            Vec3 middle = Vec3.atCenterOf(center);
            double nearRing = outerRadius + SMOKE_VIEW_DISTANCE;
            List<ServerPlayer> viewers = level.players().stream()
                .filter(player -> player.position().distanceToSqr(middle) <= nearRing * nearRing)
                .toList();
            if (viewers.isEmpty()) {
                return;
            }
            double fade = 1.0 - smokeTicks / (double) SMOKE_TICKS;
            for (BlockPos source : smokeSources) {
                if (level.getRandom().nextDouble() > 0.3 + 0.7 * fade) {
                    continue;
                }
                double x = source.getX() + 0.5;
                double y = source.getY() + 0.6;
                double z = source.getZ() + 0.5;
                for (ServerPlayer player : viewers) {
                    if (player.distanceToSqr(x, y, z) > SMOKE_VIEW_DISTANCE * SMOKE_VIEW_DISTANCE) {
                        continue;
                    }
                    Particles.sendFar(level, player, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, x, y, z, 0, 0.0, 0.09, 0.0, 1.0);
                    if (level.getRandom().nextInt(4) == 0) {
                        Particles.sendFar(level, player, ParticleTypes.LARGE_SMOKE, x, y + 1.0, z, 2, 0.4, 0.5, 0.4, 0.01);
                    }
                }
            }
        }

        private boolean place(ServerLevel level) {
            long deadline = BUDGET.deadline(level);
            checks = 0;
            placedThisTick = 0;
            while (phase != Phase.DONE && fires < firesPerBlast
                && checks < CHECKS_PER_TICK && placedThisTick < FIRES_PER_TICK) {
                if ((checks & 31) == 0 && System.nanoTime() >= deadline) {
                    break;
                }
                if (column == columns || phase == Phase.TERRAIN && fires >= randomFireLimit) {
                    phase = phase.next();
                    column = 0;
                    scanning = false;
                    continue;
                }
                if (!scanning) {
                    // Terrain fires only sample one column in fourteen, so the scattered fires do not form a carpet.
                    if (phase == Phase.TERRAIN && level.getRandom().nextInt(14) != 0) {
                        column++;
                        continue;
                    }
                    checks++;
                    if (!startColumn(level)) {
                        column++;
                        continue;
                    }
                }
                int currentColumn = column;
                BlockPos pos = new BlockPos(columnX, y, columnZ);
                stepDown();
                checks++;
                if (!WorldBounds.containsLoaded(level, pos)) {
                    continue;
                }
                positionsExamined++;
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || state.hasBlockEntity()) {
                    continue;
                }
                if (phase == Phase.FLAMMABLES) {
                    if (flammableOnAnyFace(level, pos, state)) {
                        igniteAdjacent(level, pos);
                    }
                } else if (state.isSolidRender(level, pos) && state.getDestroySpeed(level, pos) >= 0) {
                    // Only the highest exposed solid in a sampled column gets a terrain fire.
                    if (igniteAbove(level, pos) && column == currentColumn) {
                        column++;
                        scanning = false;
                    }
                }
            }
            return phase == Phase.DONE || fires >= firesPerBlast;
        }

        /**
         * Starts scanning the current column of the square round the ring, in the order the stride walks them: from its
         * top, treetops included, down to FLAME_DEPTH under its ground. False if it lies outside the ring or its chunk
         * is not loaded.
         */
        private boolean startColumn(ServerLevel level) {
            int offset = (int) ((firstColumn + (long) column * stride) % columns);
            int dx = offset % side - outerRadius;
            int dz = offset / side - outerRadius;
            int distanceSquared = dx * dx + dz * dz;
            if (distanceSquared < innerRadius * innerRadius || distanceSquared > outerRadius * outerRadius) {
                return false;
            }
            columnX = center.getX() + dx;
            columnZ = center.getZ() + dz;
            if (!level.hasChunk(SectionPos.blockToSectionCoord(columnX), SectionPos.blockToSectionCoord(columnZ))) {
                return false;
            }
            y = level.getHeight(Heightmap.Types.WORLD_SURFACE, columnX, columnZ) - 1;
            bottom = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, columnX, columnZ) - 1 - FLAME_DEPTH;
            scanning = true;
            return true;
        }

        /** Moves the scan one block down its column, or on to the next column once past the bottom. */
        private void stepDown() {
            y--;
            if (y < bottom) {
                column++;
                scanning = false;
            }
        }

        /** Flammability is queried on every face to include modded wood and vegetation that burn only on some. */
        private static boolean flammableOnAnyFace(ServerLevel level, BlockPos pos, BlockState state) {
            int faceStart = level.getRandom().nextInt(FACES.length);
            for (int i = 0; i < FACES.length; i++) {
                if (Platform.isFlammable(state, level, pos, FACES[(faceStart + i) % FACES.length])) {
                    return true;
                }
            }
            return false;
        }

        private void igniteAdjacent(ServerLevel level, BlockPos source) {
            int start = level.getRandom().nextInt(FACES.length);
            for (int i = 0; i < FACES.length && checks < CHECKS_PER_TICK
                && placedThisTick < FIRES_PER_TICK && fires < firesPerBlast; i++) {
                BlockPos target = source.relative(FACES[(start + i) % FACES.length]);
                if (tryIgnite(level, target)) {
                    return;
                }
            }
        }

        private boolean igniteAbove(ServerLevel level, BlockPos source) {
            return checks < CHECKS_PER_TICK && placedThisTick < FIRES_PER_TICK
                && tryIgnite(level, source.above());
        }

        private boolean tryIgnite(ServerLevel level, BlockPos target) {
            checks++;
            if (target.getY() <= WorldBounds.minY(level) || target.getY() >= WorldBounds.maxYExclusive(level) - 1
                || !level.getWorldBorder().isWithinBounds(target) || !level.isLoaded(target)) {
                return false;
            }
            // Fire survival checks may consult adjacent blocks; don't cross unloaded chunk edges.
            for (Direction face : FACES) {
                if (!level.isLoaded(target.relative(face))) {
                    return false;
                }
            }
            if (!level.getBlockState(target).isAir()) {
                return false;
            }
            BlockState fire = BaseFireBlock.getState(level, target);
            if (!fire.canSurvive(level, target)) {
                return false;
            }
            if (level.setBlock(target, fire, UPDATE_FLAGS)) {
                fires++;
                placedThisTick++;
                if (fires % SMOKE_SOURCE_STRIDE == 0 && smokeSources.size() < MAX_SMOKE_SOURCES) {
                    smokeSources.add(target.immutable());
                }
                return true;
            }
            return false;
        }
    }
}
