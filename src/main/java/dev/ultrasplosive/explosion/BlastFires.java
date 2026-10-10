package dev.ultrasplosive.explosion;

import com.mojang.logging.LogUtils;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;

public final class BlastFires {
    private static final int INNER_RADIUS = 60;
    private static final int OUTER_RADIUS = 90;
    private static final int MIN_Y_OFFSET = -8;
    private static final int MAX_Y_OFFSET = 36;
    private static final int CHECKS_PER_TICK = 2048;
    private static final int FIRES_PER_TICK = 64;
    private static final int FIRES_PER_BLAST = 768;
        private static final int RANDOM_FIRE_LIMIT = 192;
    private static final long WORK_BUDGET_NANOS = 8_000_000L;
    private static final int UPDATE_FLAGS = Block.UPDATE_ALL;
    private static final Direction[] FACES = Direction.values();
    private static final int[] COLUMNS = makeColumns();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<ServerLevel, ArrayDeque<FireTask>> ACTIVE = new IdentityHashMap<>();

    private BlastFires() {
    }

    public static void start(ServerLevel level, BlockPos center) {
        ACTIVE.computeIfAbsent(level, ignored -> new ArrayDeque<>())
            .add(new FireTask(level, center.immutable()));
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ArrayDeque<FireTask> tasks = ACTIVE.get(level);
        if (tasks == null) {
            return;
        }
        FireTask task = tasks.peek();
        if (task != null && task.advance(level)) {
            LOGGER.info("Nuke fires at {} finished: {} fires placed (limit {}), {} positions examined",
                task.center, task.fires, FIRES_PER_BLAST, task.positionsExamined);
            tasks.remove();
        }
        if (tasks.isEmpty()) {
            ACTIVE.remove(level);
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ACTIVE.remove(level);
        }
    }

    private static int[] makeColumns() {
        int count = 0;
        for (int x = -OUTER_RADIUS; x <= OUTER_RADIUS; x++) {
            for (int z = -OUTER_RADIUS; z <= OUTER_RADIUS; z++) {
                int distance = x * x + z * z;
                if (distance >= INNER_RADIUS * INNER_RADIUS && distance <= OUTER_RADIUS * OUTER_RADIUS) {
                    count++;
                }
            }
        }
        int[] columns = new int[count];
        int index = 0;
        for (int x = -OUTER_RADIUS; x <= OUTER_RADIUS; x++) {
            for (int z = -OUTER_RADIUS; z <= OUTER_RADIUS; z++) {
                int distance = x * x + z * z;
                if (distance >= INNER_RADIUS * INNER_RADIUS && distance <= OUTER_RADIUS * OUTER_RADIUS) {
                    columns[index++] = ((x + OUTER_RADIUS) << 8) | (z + OUTER_RADIUS);
                }
            }
        }
        return columns;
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
        private final int firstColumn;
        private final int stride;
        private int column;
        private int y = MAX_Y_OFFSET;
        private int phase;
        private int fires;
        private int positionsExamined;
        private int checks;
        private int placedThisTick;

        private FireTask(ServerLevel level, BlockPos center) {
            this.center = center;
            this.firstColumn = level.random.nextInt(COLUMNS.length);
            int candidate;
            do {
                candidate = level.random.nextInt(COLUMNS.length - 1) + 1;
            } while (gcd(candidate, COLUMNS.length) != 1);
            this.stride = candidate;
        }

        private boolean advance(ServerLevel level) {
            long deadline = System.nanoTime() + WORK_BUDGET_NANOS;
            checks = 0;
            placedThisTick = 0;
            while (phase < 2 && fires < FIRES_PER_BLAST
                && checks < CHECKS_PER_TICK && placedThisTick < FIRES_PER_TICK) {
                if ((checks & 31) == 0 && System.nanoTime() >= deadline) {
                    break;
                }
                if (column == COLUMNS.length || phase == 0 && fires >= RANDOM_FIRE_LIMIT) {
                    phase++;
                    column = 0;
                    y = MAX_Y_OFFSET;
                    continue;
                }
                int currentColumn = column;
                int offset = COLUMNS[(int) ((firstColumn + (long) column * stride) % COLUMNS.length)];
                int x = center.getX() + (offset >>> 8) - OUTER_RADIUS;
                int z = center.getZ() + (offset & 255) - OUTER_RADIUS;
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
            return phase == 2 || fires == FIRES_PER_BLAST;
        }

        private void igniteAdjacent(ServerLevel level, BlockPos source) {
            int start = level.random.nextInt(FACES.length);
            for (int i = 0; i < FACES.length && checks < CHECKS_PER_TICK
                && placedThisTick < FIRES_PER_TICK && fires < FIRES_PER_BLAST; i++) {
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
                return true;
            }
            return false;
        }
    }
}
