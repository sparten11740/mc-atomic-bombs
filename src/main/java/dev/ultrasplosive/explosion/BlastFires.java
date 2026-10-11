package dev.ultrasplosive.explosion;

import com.mojang.logging.LogUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;

public final class BlastFires {
    // Sizes for yield 1.0; the ring of fire and the number of fires scale with NukeSettings.yield.
    private static final int INNER_RADIUS = 60;
    private static final int OUTER_RADIUS = 90;
    private static final int MIN_Y_OFFSET = -8;
    private static final int MAX_Y_OFFSET = 36;
    private static final int CHECKS_PER_TICK = 2048;
    private static final int FIRES_PER_TICK = 64;
    private static final int FIRES_PER_BLAST = 768;
    private static final int RANDOM_FIRE_LIMIT = 192;
    private static final int MAX_FIRES_PER_BLAST = 6144;
    // Some of the fires keep sending up tall columns of smoke long after the flames themselves have died down.
    private static final int SMOKE_TICKS = 1800;
    private static final int SMOKE_SOURCE_STRIDE = 6;
    private static final int MAX_SMOKE_SOURCES = 120;
    private static final double SMOKE_VIEW_DISTANCE = 224.0;
    private static final long WORK_BUDGET_NANOS = 8_000_000L;
    private static final int UPDATE_FLAGS = Block.UPDATE_ALL;
    private static final Direction[] FACES = Direction.values();
    private static final Map<Integer, int[]> COLUMN_CACHE = new HashMap<>();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<ServerLevel, ArrayDeque<FireTask>> ACTIVE = new IdentityHashMap<>();

    private BlastFires() {
    }

    public static void start(ServerLevel level, BlockPos center, NukeSettings settings) {
        ACTIVE.computeIfAbsent(level, ignored -> new ArrayDeque<>())
            .add(new FireTask(level, center.immutable(), settings));
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ArrayDeque<FireTask> tasks = ACTIVE.get(level);
        if (tasks == null) {
            return;
        }
        tasks.removeIf(task -> task.advance(level));
        if (tasks.isEmpty()) {
            ACTIVE.remove(level);
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ACTIVE.remove(level);
        }
    }

    /** Every (x, z) column in the ring between the two radii, packed as two 16-bit offsets from -outer. */
    private static int[] columnsFor(int inner, int outer) {
        return COLUMN_CACHE.computeIfAbsent(outer, ignored -> {
            int count = 0;
            for (int x = -outer; x <= outer; x++) {
                for (int z = -outer; z <= outer; z++) {
                    int distance = x * x + z * z;
                    if (distance >= inner * inner && distance <= outer * outer) {
                        count++;
                    }
                }
            }
            int[] columns = new int[count];
            int index = 0;
            for (int x = -outer; x <= outer; x++) {
                for (int z = -outer; z <= outer; z++) {
                    int distance = x * x + z * z;
                    if (distance >= inner * inner && distance <= outer * outer) {
                        columns[index++] = ((x + outer) << 16) | (z + outer);
                    }
                }
            }
            return columns;
        });
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            int remainder = a % b;
            a = b;
            b = remainder;
        }
        return a;
    }

    private static final class FireTask {
        private final BlockPos center;
        private final int outerRadius;
        private final int[] columns;
        private final int firesPerBlast;
        private final int randomFireLimit;
        private final int firstColumn;
        private final int stride;
        private int column;
        private int y = MAX_Y_OFFSET;
        private int phase;
        private int fires;
        private int positionsExamined;
        private int checks;
        private int placedThisTick;
        private final List<BlockPos> smokeSources = new ArrayList<>();
        private boolean placed;
        private int smokeTicks;

        private FireTask(ServerLevel level, BlockPos center, NukeSettings settings) {
            this.center = center;
            this.outerRadius = settings.scale(OUTER_RADIUS);
            this.columns = columnsFor(settings.scale(INNER_RADIUS), outerRadius);
            // The ring's area grows with the square of the yield, so the fire budget does too, within reason.
            double area = settings.yield() * settings.yield();
            this.firesPerBlast = (int) Math.min(MAX_FIRES_PER_BLAST, Math.round(FIRES_PER_BLAST * area));
            this.randomFireLimit = (int) Math.round(RANDOM_FIRE_LIMIT * area);
            this.firstColumn = level.random.nextInt(columns.length);
            int candidate;
            do {
                candidate = level.random.nextInt(columns.length - 1) + 1;
            } while (gcd(candidate, columns.length) != 1);
            this.stride = candidate;
        }

        /** Places fires until the budget is spent, then keeps the smoke columns going; true when all done. */
        private boolean advance(ServerLevel level) {
            if (!placed) {
                placed = place(level);
                if (placed) {
                    LOGGER.info("Nuke fires at {} finished: {} fires placed (limit {}), {} positions examined, {} smoke columns",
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
            List<ServerPlayer> viewers = level.players().stream()
                .filter(player -> player.position().distanceToSqr(center.getCenter()) <= SMOKE_VIEW_DISTANCE * SMOKE_VIEW_DISTANCE)
                .toList();
            if (viewers.isEmpty()) {
                return;
            }
            double fade = 1.0 - smokeTicks / (double) SMOKE_TICKS;
            for (BlockPos source : smokeSources) {
                if (level.random.nextDouble() > 0.3 + 0.7 * fade) {
                    continue;
                }
                double x = source.getX() + 0.5;
                double y = source.getY() + 0.6;
                double z = source.getZ() + 0.5;
                for (ServerPlayer player : viewers) {
                    level.sendParticles(player, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, x, y, z, 0, 0.0, 0.09, 0.0, 1.0);
                    if (level.random.nextInt(4) == 0) {
                        level.sendParticles(player, ParticleTypes.LARGE_SMOKE, true, x, y + 1.0, z, 2, 0.4, 0.5, 0.4, 0.01);
                    }
                }
            }
        }

        private boolean place(ServerLevel level) {
            long deadline = System.nanoTime() + WORK_BUDGET_NANOS;
            checks = 0;
            placedThisTick = 0;
            while (phase < 2 && fires < firesPerBlast
                && checks < CHECKS_PER_TICK && placedThisTick < FIRES_PER_TICK) {
                if ((checks & 31) == 0 && System.nanoTime() >= deadline) {
                    break;
                }
                if (column == columns.length || phase == 0 && fires >= randomFireLimit) {
                    phase++;
                    column = 0;
                    y = MAX_Y_OFFSET;
                    continue;
                }
                int currentColumn = column;
                int offset = columns[(int) ((firstColumn + (long) column * stride) % columns.length)];
                int x = center.getX() + (offset >>> 16) - outerRadius;
                int z = center.getZ() + (offset & 0xFFFF) - outerRadius;
                if (phase == 0 && y == MAX_Y_OFFSET && level.random.nextInt(14) != 0) {
                    column++;
                    continue;
                }
                BlockPos pos = new BlockPos(x, center.getY() + y, z);
                y--;
                if (y < MIN_Y_OFFSET) {
                    column++;
                    y = MAX_Y_OFFSET;
                }
                checks++;
                if (pos.getY() < level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight()
                    || !level.getWorldBorder().isWithinBounds(pos) || !level.isLoaded(pos)) {
                    continue;
                }
                positionsExamined++;
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || state.hasBlockEntity()) {
                    continue;
                }
                if (phase == 1) {
                    // Flammability is queried on every face to include modded wood and vegetation.
                    int faceStart = level.random.nextInt(FACES.length);
                    boolean flammable = false;
                    for (int i = 0; i < FACES.length; i++) {
                        if (state.getFlammability(level, pos, FACES[(faceStart + i) % FACES.length]) > 0) {
                            flammable = true;
                            break;
                        }
                    }
                    if (flammable) {
                        igniteAdjacent(level, pos);
                    }
                } else if (state.isSolidRender(level, pos) && state.getDestroySpeed(level, pos) >= 0) {
                    // Only the highest exposed solid in a sampled column gets a terrain fire.
                    if (igniteAbove(level, pos) && column == currentColumn) {
                        column++;
                        y = MAX_Y_OFFSET;
                    }
                }
            }
            return phase == 2 || fires >= firesPerBlast;
        }

        private void igniteAdjacent(ServerLevel level, BlockPos source) {
            int start = level.random.nextInt(FACES.length);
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
            if (target.getY() <= level.getMinBuildHeight() || target.getY() >= level.getMaxBuildHeight() - 1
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
