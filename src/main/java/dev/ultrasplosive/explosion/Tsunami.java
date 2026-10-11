package dev.ultrasplosive.explosion;

import dev.ultrasplosive.particle.ModParticles;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * A tsunami faked out of blocks: a ring of water raised above the sea surface races outward from ground zero and
 * is cleared again behind the crest, so a ridge appears to travel across the water. It throws spray, shoves
 * whatever floats in its path, and where it meets low ground it leaves a sheet of flowing water that drains away
 * on its own over the following seconds.
 */
public final class Tsunami {
    private static final int START_DELAY_TICKS = 30;
    /** Blocks per tick; the wave only moves every STEP_TICKS, covering SPEED * STEP_TICKS at once. */
    private static final double SPEED = 1.4;
    private static final int STEP_TICKS = 4;
    private static final double RANGE = 150.0;
    private static final double MAX_RANGE = 280.0;
    private static final double START_RADIUS = 66.0;
    private static final int MAX_HEIGHT = 2;
    /** Steps a crest ring stays raised before it is dropped behind the wave. */
    private static final int CREST_LAG_STEPS = 1;
    /**
     * The crest is built from flowing (non-source) water: it looks the same, but if anything ever ticks it, it
     * drains away instead of spawning new sources and leaving a permanent raised sea.
     */
    private static final int CREST_LEVEL = 1;
    /** Columns raised per step; beyond this circumference the ring thins out rather than costing more. */
    private static final int MAX_COLUMNS_PER_STEP = 1300;
    private static final int RUNUP_HEIGHT = 3;
    private static final int RUNUP_LEVEL = 2;
    private static final int MAX_ACTIVE = 3;
    /** Length of ring the entity search covers with one box. */
    private static final double ARC_LENGTH = 32.0;
    private static final Map<ServerLevel, List<Wave>> ACTIVE = new IdentityHashMap<>();

    private Tsunami() {
    }

    public static void start(ServerLevel level, Vec3 center, NukeSettings settings, BlastEnvironment environment) {
        List<Wave> waves = ACTIVE.computeIfAbsent(level, ignored -> new ArrayList<>());
        if (waves.size() < MAX_ACTIVE) {
            waves.add(new Wave(level, center, settings, environment));
        }
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        List<Wave> waves = ACTIVE.get(level);
        if (waves == null) {
            return;
        }
        for (Iterator<Wave> iterator = waves.iterator(); iterator.hasNext();) {
            if (iterator.next().tick(level)) {
                iterator.remove();
            }
        }
        if (waves.isEmpty()) {
            ACTIVE.remove(level);
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ACTIVE.remove(level);
        }
    }

    /**
     * Sets a crest block straight into its chunk section: no onPlace, no neighbour or shape updates. Any regular
     * setBlock of water schedules a fluid tick (LiquidBlock.onPlace runs whatever the flags), and thousands of
     * those per step made the crest spread and flow. Heightmaps, light and clients are kept in step by hand.
     */
    private static void setQuietly(ServerLevel level, BlockPos pos, BlockState state) {
        LevelChunk chunk = level.getChunkAt(pos);
        LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(pos.getY()));
        boolean wasEmpty = section.hasOnlyAir();
        int x = pos.getX() & 15;
        int z = pos.getZ() & 15;
        if (section.setBlockState(x, pos.getY() & 15, z, state, false) == state) {
            return;
        }
        for (Map.Entry<Heightmap.Types, Heightmap> heightmap : chunk.getHeightmaps()) {
            heightmap.getValue().update(x, pos.getY(), z, state);
        }
        chunk.setUnsaved(true);
        ThreadedLevelLightEngine light = level.getChunkSource().getLightEngine();
        if (wasEmpty != section.hasOnlyAir()) {
            light.updateSectionStatus(SectionPos.of(pos), section.hasOnlyAir());
        }
        light.checkBlock(pos);
        level.getChunkSource().blockChanged(pos);
    }

    private static final class Wave {
        private final Vec3 center;
        private final double startRadius;
        private final double range;
        private final double heightScale;
        private final Deque<List<BlockPos>> crests = new ArrayDeque<>();
        private final Set<UUID> pushed = new HashSet<>();
        private int seaLevel;
        private int age;
        private double radius;

        private Wave(ServerLevel level, Vec3 center, NukeSettings settings, BlastEnvironment environment) {
            this.center = center;
            this.startRadius = settings.scale(START_RADIUS);
            this.range = Math.min(MAX_RANGE, settings.scale(RANGE));
            // Open sea gets the full wave; a blast beside a lake makes a smaller one.
            this.heightScale = Mth.clamp(environment.waterFraction() * 1.3, 0.4, 1.0) * Math.min(1.0, settings.yield());
            this.seaLevel = level.getSeaLevel();
            this.radius = startRadius;
        }

        private boolean tick(ServerLevel level) {
            age++;
            if (age < START_DELAY_TICKS || (age - START_DELAY_TICKS) % STEP_TICKS != 0) {
                return false;
            }
            // The wave moves in jumps: one thin ring is raised at the new radius and the previous ring is dropped.
            // Touching the sea only every few ticks is what keeps clients from rebuilding the same chunk sections
            // twenty times a second; at ~28 blocks per second the eye still reads it as a moving crest.
            double previous = radius;
            radius = Math.min(range, previous + SPEED * STEP_TICKS);

            // Every raised position was air before, so air is always the right thing to put back, whatever the
            // water there has turned into since.
            List<BlockPos> raisedNow = new ArrayList<>();
            crests.addLast(raisedNow);
            while (crests.size() > CREST_LAG_STEPS) {
                for (BlockPos pos : crests.pollFirst()) {
                    if (level.isLoaded(pos) && level.getBlockState(pos).getBlock() == Blocks.WATER) {
                        setQuietly(level, pos, Blocks.AIR.defaultBlockState());
                    }
                }
            }
            if (previous >= range) {
                return crests.stream().allMatch(List::isEmpty);
            }

            RandomSource random = level.random;
            double progress = (radius - startRadius) / (range - startRadius);
            // Two blocks high near the crater at full strength, one block for the rest of the run.
            int height = progress < 0.35 && heightScale > 0.7 ? MAX_HEIGHT : 1;
            int columns = (int) Math.min(MAX_COLUMNS_PER_STEP, Math.ceil(Mth.TWO_PI * radius));
            double spin = age * 0.37;
            Set<Long> visited = new HashSet<>();
            for (int i = 0; i < columns; i++) {
                double angle = (i + 0.5) * Mth.TWO_PI / columns + spin;
                double cos = Math.cos(angle);
                double sin = Math.sin(angle);
                int x = Mth.floor(center.x + cos * radius);
                int z = Mth.floor(center.z + sin * radius);
                if (!visited.add(BlockPos.asLong(x, 0, z))) {
                    continue;
                }
                raiseColumn(level, random, x, z, height, cos, sin, raisedNow);
            }

            shoveEntities(level, previous);
            if (age % (STEP_TICKS * 4) == 0 && !raisedNow.isEmpty()) {
                BlockPos at = raisedNow.get(random.nextInt(raisedNow.size()));
                level.playSound(null, at.getX(), at.getY(), at.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 3.0F, 0.6F + random.nextFloat() * 0.2F);
            }
            return false;
        }

        private void raiseColumn(ServerLevel level, RandomSource random, int x, int z, int height, double cos, double sin, List<BlockPos> raisedNow) {
            BlockPos probe = new BlockPos(x, seaLevel, z);
            if (!level.isLoaded(probe) || !level.getWorldBorder().isWithinBounds(probe)) {
                return;
            }
            int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            BlockPos top = new BlockPos(x, surface - 1, z);
            BlockState topState = level.getBlockState(top);
            if (topState.getFluidState().is(FluidTags.WATER)) {
                seaLevel = top.getY();
                // Open water: stack water on the surface to form the crest.
                BlockState crest = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, CREST_LEVEL);
                for (int dy = 0; dy < height; dy++) {
                    BlockPos pos = top.above(1 + dy);
                    if (pos.getY() >= level.getMaxBuildHeight() || !level.getBlockState(pos).isAir()) {
                        break;
                    }
                    setQuietly(level, pos, crest);
                    raisedNow.add(pos);
                }
                if (random.nextInt(10) == 0) {
                    double y = top.getY() + height + 0.5;
                    for (ServerPlayer player : level.players()) {
                        if (player.position().distanceToSqr(x, y, z) < 256 * 256) {
                            level.sendParticles(player, ModParticles.NUKE_STEAM.get(), true, x + 0.5, y, z + 0.5, 0, cos * 0.2, 0.15, sin * 0.2, 1.0);
                            level.sendParticles(player, ParticleTypes.SPLASH, true, x + 0.5, y, z + 0.5, 12, 1.2, 0.4, 1.2, 0.3);
                        }
                    }
                }
            } else if (!topState.isAir() && topState.getFluidState().isEmpty() && top.getY() <= seaLevel + RUNUP_HEIGHT) {
                // Low shore: the wave runs up as a sheet of flowing water that drains on its own.
                BlockPos pos = top.above();
                if (pos.getY() < level.getMaxBuildHeight() && level.getBlockState(pos).isAir()) {
                    level.setBlock(pos, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, RUNUP_LEVEL), Block.UPDATE_ALL);
                }
            }
        }

        /**
         * Anything afloat in the band the crest just crossed is carried outward and lifted. The band is searched
         * as a chain of small boxes along the ring rather than one box over the whole disc, which at full range
         * meant walking every entity section in a square 560 blocks across.
         */
        private void shoveEntities(ServerLevel level, double previous) {
            double inner = Math.max(0.0, previous - 2);
            double outer = radius + 2;
            // A multiple of four keeps every arc inside one quadrant, so its corners bound it.
            int arcs = 4 * Math.max(2, (int) Math.ceil(Mth.TWO_PI * outer / ARC_LENGTH / 4));
            for (int i = 0; i < arcs; i++) {
                double from = i * Mth.TWO_PI / arcs;
                double to = (i + 1) * Mth.TWO_PI / arcs;
                double x0 = Math.min(Math.min(Math.cos(from) * inner, Math.cos(to) * inner), Math.min(Math.cos(from) * outer, Math.cos(to) * outer));
                double x1 = Math.max(Math.max(Math.cos(from) * inner, Math.cos(to) * inner), Math.max(Math.cos(from) * outer, Math.cos(to) * outer));
                double z0 = Math.min(Math.min(Math.sin(from) * inner, Math.sin(to) * inner), Math.min(Math.sin(from) * outer, Math.sin(to) * outer));
                double z1 = Math.max(Math.max(Math.sin(from) * inner, Math.sin(to) * inner), Math.max(Math.sin(from) * outer, Math.sin(to) * outer));
                AABB box = new AABB(center.x + x0, seaLevel - 3, center.z + z0, center.x + x1, seaLevel + 6, center.z + z1);
                for (Entity entity : level.getEntities((Entity) null, box, e -> !e.isSpectator() && !pushed.contains(e.getUUID()))) {
                    double dx = entity.getX() - center.x;
                    double dz = entity.getZ() - center.z;
                    double distance = Math.hypot(dx, dz);
                    if (distance < inner || distance > outer || !pushed.add(entity.getUUID())) {
                        continue;
                    }
                    double push = 0.9 * heightScale;
                    entity.push(dx / distance * push, 0.45 * heightScale, dz / distance * push);
                    entity.hurtMarked = true;
                }
            }
        }
    }
}
