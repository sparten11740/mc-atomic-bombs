package dev.atomicbombs.detonation;

import dev.atomicbombs.detonation.blast.BlastEffects;
import dev.atomicbombs.registry.ModParticles;
import dev.atomicbombs.util.Particles;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * What Gnomon does to Sundial in the second before Sundial follows. It tears the hull apart from inside: shards of
 * the plating tumble out white-hot, sparks streak off, embers and molten drops fly. And it boils up a fireball where
 * the sphere stood, out of fierce, short-lived puffs that swirl out of a ball swelling past the hull and cool to black
 * smoke round it. The fireball beats: on every beat it bursts out afresh, white-hot, its heart flaring, with a shower
 * of sparks and a ring of white racing out along the ground, and what already burns swells and flares with it
 * (NukeCloudParticle), until the main blast swallows it all. Anyone standing near is thrown clear. SundialRenderer
 * leaves the hull out meanwhile, and lights what still stands.
 */
public final class GnomonBurst {
    /** How far out from the sphere's centre the hull is: SPHERE_RADIUS in create_sundial_model.mjs (48 px). */
    private static final double HULL_RADIUS = 3.0;
    /** What the hull throws off as it bursts: shards of plating, sparks and embers. */
    private static final List<Spray> HULL_SPRAYS = List.of(
        new Spray(ModParticles.HULL_SHARD::get, 220, 0.6, 1.8),
        new Spray(() -> ParticleTypes.FIREWORK, 160, 1.2, 2.6),
        new Spray(ModParticles.NUKE_EMBER::get, 120, 0.4, 1.2));
    /** Molten drops, scattered round the hull. */
    private static final int HULL_DROPS = 60;
    /** The fireball boils until Sundial follows, and a little into its blast, so the two run into each other. */
    private static final int FIREBALL_TICKS = SundialDetonation.SECONDARY_DELAY_TICKS + 6;
    /** Its radius in blocks as it breaks out of the hull, and as Sundial follows. */
    private static final double FIREBALL_START_RADIUS = 1.0;
    private static final double FIREBALL_END_RADIUS = 6.5;
    /** It beats every PULSE_TICKS, swelling by PULSE_DEPTH of its radius on the beat and drawing back till the next. */
    private static final int PULSE_TICKS = 5;
    private static final double PULSE_DEPTH = 0.25;
    /** Puffs thrown out on a beat, and on each tick between two beats, where they only keep the fire fed. */
    private static final int BEAT_PUFFS = 150;
    private static final int PUFFS_PER_TICK = 28;
    /** Their speeds in blocks per tick; a beat throws them up to BEAT_KICK times faster on top. */
    private static final double PUFF_SPEED_MIN = 0.15;
    private static final double PUFF_SPEED_MAX = 0.5;
    private static final double BEAT_KICK = 0.5;
    /** How fast a puff is thrown sideways at most, so the fire churns, and how fast its heat lifts it. */
    private static final double SWIRL = 0.3;
    private static final double RISE = 0.08;
    /** The white-hot flares thrown out from its heart on every beat, and their speeds. */
    private static final int HEART_FLARES = 24;
    private static final double FLARE_SPEED_MIN = 0.2;
    private static final double FLARE_SPEED_MAX = 0.55;
    /** What the fireball throws off its surface on every beat. */
    private static final List<Spray> BEAT_SPRAYS = List.of(
        new Spray(() -> ParticleTypes.FIREWORK, 40, 1.0, 2.4),
        new Spray(ModParticles.NUKE_EMBER::get, 30, 0.4, 1.2));
    /**
     * The shock ring every beat sends out along the ground: how many puffs, how far out it starts (clear of the
     * frame, an 8 by 8 block footprint) and how fast it sets off, in blocks per tick. Small white puffs that are gone
     * in a second: a ring of the blast wave's dust stood round the fireball as a wall and hid it.
     */
    private static final int RING_PUFFS = 72;
    private static final double RING_START = 6.0;
    private static final double RING_SPEED = 1.6;
    /**
     * Everyone this close is driven clear, creative players and fliers too: shoved outward by SHOVE every tick of the
     * burst until they are out past it, and lifted off their feet by LIFT if they stand on the ground. One throw
     * cannot do it: the game sends a player no faster than 3.9 blocks a tick, and the ground brakes them at once.
     */
    private static final double THROW_REACH = 50.0;
    private static final double SHOVE = 1.2;
    private static final double LIFT = 0.6;
    /** Players further than this see nothing of the burst: the game draws no particle beyond it. */
    private static final double SEND_DISTANCE = 512.0;
    private static final LevelTasks<Fireball> FIREBALLS = LevelTasks.concurrent(Integer.MAX_VALUE);

    private GnomonBurst() {
    }

    /** Particles thrown straight out from all over the hull: which, how many, and their speeds in blocks per tick. */
    private record Spray(Supplier<? extends ParticleOptions> type, int count, double minSpeed, double maxSpeed) {
    }

    public static void start(ServerLevel level, Vec3 center) {
        RandomSource random = level.getRandom();
        List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
        spray(packets, HULL_SPRAYS, center, HULL_RADIUS, random);
        packets.add(Particles.farPacket(ParticleTypes.LAVA, center.x, center.y, center.z, 2.0F, 2.0F, 2.0F, 1.0F, HULL_DROPS));
        send(level, center, packets);
        FIREBALLS.add(level, new Fireball(center, level.getGameTime()));
    }

    /**
     * 0..1 how far the fireball is swollen a number of ticks into the burst: all the way on a beat, back to rest by
     * the next. Its puffs throb by the same measure of their own age.
     */
    public static double swell(int ticks) {
        double rest = 1.0 - (ticks % PULSE_TICKS) / (double) PULSE_TICKS;
        return rest * rest;
    }

    /** Throws each spray straight out from all over a sphere of a radius. */
    private static void spray(
        List<Packet<? super ClientGamePacketListener>> packets, List<Spray> sprays, Vec3 center, double radius, RandomSource random
    ) {
        for (Spray spray : sprays) {
            for (int i = 0; i < spray.count(); i++) {
                Vec3 out = randomDirection(random);
                packets.add(puff(spray.type().get(), center.add(out.scale(radius)),
                    out.scale(Mth.lerp(random.nextDouble(), spray.minSpeed(), spray.maxSpeed())).add(0, 0.25, 0)));
            }
        }
    }

    /** A ring of white puffs set off outward along the ground round the bomb. */
    private static void shockRing(List<Packet<? super ClientGamePacketListener>> packets, ServerLevel level, Vec3 center, RandomSource random) {
        for (int i = 0; i < RING_PUFFS; i++) {
            // One puff per slice of the ring, jittered: no gaps, no spokes.
            double angle = (i + random.nextDouble()) * Mth.TWO_PI / RING_PUFFS;
            Vec3 out = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
            Vec3 at = center.add(out.scale(RING_START));
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(at.x), Mth.floor(at.z));
            packets.add(puff(ParticleTypes.POOF, new Vec3(at.x, ground + 0.3, at.z), out.scale(RING_SPEED * (0.85 + 0.3 * random.nextDouble()))));
        }
    }

    /** Shoves everyone still near the bomb outward, however close they stood, until they are out past THROW_REACH. */
    private static void driveClear(ServerLevel level, Vec3 center) {
        for (ServerPlayer player : level.players()) {
            Vec3 away = player.position().subtract(center).multiply(1.0, 0.0, 1.0);
            double distance = away.length();
            if (player.isSpectator() || distance >= THROW_REACH) {
                continue;
            }
            Vec3 direction = distance < 0.01 ? new Vec3(1.0, 0.0, 0.0) : away.scale(1.0 / distance);
            // Lifted once, not again while the server still has them standing where they were.
            boolean standing = player.onGround() && player.getDeltaMovement().y <= 0.0;
            BlastEffects.fling(player, direction.scale(SHOVE).add(0.0, standing ? LIFT : 0.0, 0.0));
        }
    }

    /** The fireball boiling up where the sphere stood. */
    private record Fireball(Vec3 center, long started) implements LevelTasks.Task {
        @Override
        public boolean tick(ServerLevel level) {
            long age = level.getGameTime() - started;
            if (age >= FIREBALL_TICKS) {
                return true;
            }
            RandomSource random = level.getRandom();
            double grown = 1.0 - Math.pow(1.0 - age / (double) FIREBALL_TICKS, 2.0);
            double swell = swell((int) age);
            boolean beat = age % PULSE_TICKS == 0;
            double radius = Mth.lerp(grown, FIREBALL_START_RADIUS, FIREBALL_END_RADIUS) * (1.0 + PULSE_DEPTH * swell);
            List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
            int puffs = beat ? BEAT_PUFFS : PUFFS_PER_TICK;
            for (int i = 0; i < puffs; i++) {
                Vec3 out = randomDirection(random);
                // A beat's puffs break out at the surface, where they show; the rest keep the heart full.
                double reach = radius * (beat ? 0.8 + 0.2 * random.nextDouble() : 0.35 + 0.65 * Math.sqrt(random.nextDouble()));
                double speed = Mth.lerp(random.nextDouble(), PUFF_SPEED_MIN, PUFF_SPEED_MAX) * (1.0 + BEAT_KICK * swell);
                Vec3 swirl = out.cross(randomDirection(random)).scale(SWIRL);
                packets.add(puff(ModParticles.NUKE_FIREBALL.get(), center.add(out.scale(reach)), out.scale(speed).add(swirl).add(0, RISE, 0)));
            }
            if (beat) {
                for (int i = 0; i < HEART_FLARES; i++) {
                    Vec3 out = randomDirection(random);
                    packets.add(puff(ModParticles.NUKE_FLARE.get(), center.add(out.scale(radius * 0.3 * random.nextDouble())),
                        out.scale(Mth.lerp(random.nextDouble(), FLARE_SPEED_MIN, FLARE_SPEED_MAX))));
                }
                spray(packets, BEAT_SPRAYS, center, radius, random);
                shockRing(packets, level, center, random);
            }
            send(level, center, packets);
            driveClear(level, center);
            return false;
        }
    }

    /** Uniform over all directions. */
    private static Vec3 randomDirection(RandomSource random) {
        return new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize();
    }

    /** One particle with exactly this velocity. */
    private static Packet<? super ClientGamePacketListener> puff(ParticleOptions type, Vec3 at, Vec3 velocity) {
        return Particles.farPacket(type, at.x, at.y, at.z, (float) velocity.x, (float) velocity.y, (float) velocity.z, 1.0F, 0);
    }

    /** One bundle to every player near enough to see it. */
    private static void send(ServerLevel level, Vec3 center, List<Packet<? super ClientGamePacketListener>> packets) {
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(center) <= SEND_DISTANCE * SEND_DISTANCE) {
                player.connection.send(new ClientboundBundlePacket(packets));
            }
        }
    }
}
