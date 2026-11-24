package dev.atomicbombs.client;

import dev.atomicbombs.detonation.BlastScale;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.network.ShockFrontPayload;
import dev.atomicbombs.registry.ModParticles;
import dev.atomicbombs.registry.ModSounds;
import dev.atomicbombs.util.ClientClock;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Sundial's shock front as it reaches the rest of the dimension: a wall of dust that rises over the horizon in the
 * direction of the blast, races across the land and rolls over the player with the roar. The server only says where
 * the blast was ({@link ShockFrontPayload}); each client runs the front out from there at the speed of sound (the
 * roar is sent at the same speed, so the two arrive together), and raises the dust itself, only where the front is
 * crossing land in view. Near ground zero the blast's own dust wall (MushroomCloud) is the front; this one starts
 * where that one ends, and thins out as it runs out of strength thousands of blocks on.
 *
 * <p>The front tears chips off the ground it crosses near the player, and as it passes it engulfs them: the blast's
 * dust fog ({@link BlastFogClient}) closes in for a few seconds and the wind roars past, then it clears.
 */
public final class ShockFrontClient {
    /** How fast the front runs, in blocks per tick: with the roar, which the client hears at the same speed. */
    private static final double SPEED = BlastScale.SOUND_BLOCKS_PER_TICK;
    /** Inside this the local blast's own dust wall is the front; the far one starts where it ends. */
    private static final double INNER_RADIUS = BlastScale.BLAST_WAVE_RADIUS * NukeSettings.SUNDIAL_YIELD;
    /** How far out the front still raises dust; the wall thins toward it (the quake is felt as far). */
    private static final double REACH = 12_000.0;
    /** The wall is raised this far along the front either side of the player, or to the render distance if less. */
    private static final double VIEW = 256.0;
    /** Puffs per tick along the full VIEW of wall, scaled down with a shorter render distance. */
    private static final int PUFFS_PER_TICK = 64;
    /** How high the wall of dust stands above the ground, with most of it low down. */
    private static final double WALL_HEIGHT = 36.0;
    /** Within this of the camera the front also tears chips off the ground it crosses. */
    private static final double TORN_GROUND_REACH = 48.0;
    /** Chips torn off per tick, at most, while the front is that close. */
    private static final int TORN_GROUND_PER_TICK = 20;
    /** How long the dust hangs round the player after the front has rolled over them, before it clears. */
    private static final int ENGULF_TICKS = 80;
    /** The fronts still running, or still hanging round the player as dust. */
    private static final List<Front> FRONTS = new ArrayList<>();

    private ShockFrontClient() {
    }

    /** One blast's front: where it set out from and when, and whether it has passed the player yet. */
    private static final class Front {
        /** Ground zero. */
        private final Vec3 center;
        /** Client time the front set out. */
        private final long started;
        /** Whether it has reached the player. */
        private boolean passed;
        /** Where the dust closed in round the player as the front passed; null until then, and once it has cleared. */
        private BlockPos engulfedAt;
        /** Client time the dust closed in round the player. */
        private long engulfedSince;

        /** A front setting out from center at a client time. */
        private Front(Vec3 center, long started) {
            this.center = center;
            this.started = started;
        }
    }

    /** Sundial's front has set out: runs it out from ground zero from now. */
    public static void receive(ShockFrontPayload payload) {
        ClientLevel level = ClientLevels.current();
        if (level != null) {
            FRONTS.add(new Front(new Vec3(payload.x(), payload.y(), payload.z()), ClientClock.ticks(level)));
        }
    }

    /**
     * Moves each front on: engulfs the player as it reaches them and clears the dust after, raises its wall and tears
     * the ground while it is in view, and drops it once it has run its reach.
     */
    public static void onClientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = ClientLevels.current();
        if (level == null || minecraft.player == null || minecraft.isPaused() || FRONTS.isEmpty()) {
            return;
        }
        long now = ClientClock.ticks(level);
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        double view = Math.min(VIEW, minecraft.options.getEffectiveRenderDistance() * 16.0);
        for (Iterator<Front> iterator = FRONTS.iterator(); iterator.hasNext();) {
            Front front = iterator.next();
            if (front.engulfedAt != null && now - front.engulfedSince >= ENGULF_TICKS) {
                BlockPos at = front.engulfedAt;
                BlastFogClient.engulf(at, false);
                front.engulfedAt = null;
            }
            double radius = (now - front.started) * SPEED;
            if (radius > REACH) {
                if (front.engulfedAt == null) {
                    iterator.remove();
                }
                continue;
            }
            double distance = Math.hypot(camera.x - front.center.x, camera.z - front.center.z);
            if (!front.passed && radius >= distance) {
                front.passed = true;
                if (distance >= INNER_RADIUS) {
                    engulf(level, front, camera, now);
                }
            }
            if (radius < INNER_RADIUS || Math.abs(radius - distance) > view + SPEED) {
                continue;
            }
            raiseDust(level, front, radius, camera, view);
            tearGround(level, front, radius, camera, distance);
        }
    }

    /**
     * The wall where the front crosses the land in view: puffs of dust spread evenly along the arc of the front
     * nearest the camera, from the ground up, thrown onward a little slower than the front itself so they fall behind
     * it into a bank of dust that lingers after the wall has gone by. The near blast's dust wall is raised the same
     * way, by the server, in MushroomCloud.emitShockwave; this is its far twin.
     */
    private static void raiseDust(ClientLevel level, Front front, double radius, Vec3 camera, double view) {
        RandomSource random = level.getRandom();
        float strength = (float) (1.0 - (radius / REACH) * (radius / REACH));
        int count = Math.round(PUFFS_PER_TICK * strength * (float) (view / VIEW));
        // The angle of the point on the front nearest the camera; the wall is raised along the arc either side of it.
        double toCamera = Math.atan2(camera.z - front.center.z, camera.x - front.center.x);
        BlockPos.MutableBlockPos column = new BlockPos.MutableBlockPos();
        for (int i = 0; i < count; i++) {
            // Stratified along the arc (one puff per slice, jittered) so the wall has neither gaps nor spokes.
            double along = ((i + random.nextDouble()) / count * 2.0 - 1.0) * view;
            double angle = toCamera + along / radius;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            // Spread back over the ground the front crossed this tick, so the wall is solid between ticks.
            double reach = radius - random.nextDouble() * SPEED;
            double x = front.center.x + cos * reach;
            double z = front.center.z + sin * reach;
            if (!level.isLoaded(column.set(x, camera.y, z))) {
                continue;
            }
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ());
            double y = ground + 0.5 + Math.pow(random.nextDouble(), 1.6) * WALL_HEIGHT;
            double outward = SPEED * (0.45 + 0.35 * random.nextDouble());
            // Every third puff is thrown higher so the wall has a rolling, tumbling top edge.
            double lift = i % 3 == 0 ? 0.35 + random.nextDouble() * 0.15 : 0.08 + random.nextDouble() * 0.12;
            level.addAlwaysVisibleParticle(ModParticles.NUKE_WAVE.get(), true, x, y, z,
                cos * outward - sin * 0.03, lift, sin * outward + cos * 0.03);
        }
    }

    /** Close by, the front tears up the ground it crosses: chips of whatever it is passing over fly with it. */
    private static void tearGround(ClientLevel level, Front front, double radius, Vec3 camera, double distance) {
        if (Math.abs(radius - distance) > TORN_GROUND_REACH) {
            return;
        }
        RandomSource random = level.getRandom();
        double toCamera = Math.atan2(camera.z - front.center.z, camera.x - front.center.x);
        BlockPos.MutableBlockPos under = new BlockPos.MutableBlockPos();
        for (int i = 0; i < TORN_GROUND_PER_TICK; i++) {
            double along = (random.nextDouble() * 2.0 - 1.0) * TORN_GROUND_REACH;
            double angle = toCamera + along / radius;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double reach = radius - random.nextDouble() * SPEED;
            double x = front.center.x + cos * reach;
            double z = front.center.z + sin * reach;
            if (camera.distanceToSqr(x, camera.y, z) > TORN_GROUND_REACH * TORN_GROUND_REACH
                || !level.isLoaded(under.set(x, camera.y, z))) {
                continue;
            }
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, under.getX(), under.getZ());
            BlockState surface = level.getBlockState(under.setY(ground - 1));
            if (surface.isAir() || !surface.getFluidState().isEmpty()) {
                continue;
            }
            BlockParticleOption chips = new BlockParticleOption(ParticleTypes.BLOCK, surface);
            for (int chip = 0; chip < 3; chip++) {
                double chipX = x + (random.nextDouble() - 0.5) * 2.0;
                double chipZ = z + (random.nextDouble() - 0.5) * 2.0;
                double jitterX = (random.nextDouble() - 0.5) * 0.5;
                double jitterZ = (random.nextDouble() - 0.5) * 0.5;
                level.addAlwaysVisibleParticle(chips, true, chipX, ground + 0.5 + random.nextDouble(), chipZ,
                    cos * 1.5 + jitterX, 0.6 + random.nextDouble() * 0.8, sin * 1.5 + jitterZ);
            }
        }
    }

    /**
     * The front rolls over the player: under the open sky the dust closes in round them for a few seconds and the
     * wind roars past. Under a roof or underground only the roar reaches them.
     */
    private static void engulf(ClientLevel level, Front front, Vec3 camera, long now) {
        BlockPos at = BlockPos.containing(camera);
        if (!level.canSeeSky(at)) {
            return;
        }
        level.playLocalSound(camera.x, camera.y, camera.z, ModSounds.NUKE_WIND.get(), SoundSource.WEATHER, 1.2F,
            0.8F + level.getRandom().nextFloat() * 0.2F, false);
        BlastFogClient.engulf(at, true);
        front.engulfedAt = at;
        front.engulfedSince = now;
    }

    /** Drops every front as the player leaves the level. */
    public static void forget() {
        FRONTS.clear();
    }
}
