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
import net.minecraft.world.phys.Vec3;

/**
 * What Gnomon does to Sundial in the second before Sundial follows. It tears the hull apart from inside: shards of
 * the plating tumble out white-hot, sparks streak off, embers and molten drops fly. And it boils up a fireball where
 * the sphere stood, out of fierce, short-lived puffs thrown out from a ball that swells past the hull and throbs as it
 * goes, a flare at its heart on every beat, until the main blast swallows it. Anyone standing near is thrown clear.
 * SundialRenderer leaves the hull out meanwhile, and lights what still stands.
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
    /** It throbs: a beat every PULSE_TICKS, swelling and drawing back by PULSE_DEPTH of its radius. */
    private static final int PULSE_TICKS = 5;
    private static final double PULSE_DEPTH = 0.18;
    /** Puffs thrown out a tick on average (more on the swell of a beat, fewer as it draws back), and their speeds. */
    private static final int PUFFS_PER_TICK = 45;
    private static final double PUFF_SPEED_MIN = 0.15;
    private static final double PUFF_SPEED_MAX = 0.5;
    /** The white-hot puffs flaring at its heart on every beat. */
    private static final int HEART_PUFFS = 8;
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
        for (Spray spray : HULL_SPRAYS) {
            for (int i = 0; i < spray.count(); i++) {
                Vec3 out = randomDirection(random);
                packets.add(puff(spray.type().get(), center.add(out.scale(HULL_RADIUS)),
                    out.scale(Mth.lerp(random.nextDouble(), spray.minSpeed(), spray.maxSpeed())).add(0, 0.25, 0)));
            }
        }
        packets.add(Particles.farPacket(ParticleTypes.LAVA, center.x, center.y, center.z, 2.0F, 2.0F, 2.0F, 1.0F, HULL_DROPS));
        send(level, center, packets);
        FIREBALLS.add(level, new Fireball(center, level.getGameTime()));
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
            double beat = Math.sin(age * Mth.TWO_PI / PULSE_TICKS);
            double radius = Mth.lerp(grown, FIREBALL_START_RADIUS, FIREBALL_END_RADIUS) * (1.0 + PULSE_DEPTH * beat);
            List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
            int puffs = (int) Math.round(PUFFS_PER_TICK * (1.0 + 0.5 * beat));
            for (int i = 0; i < puffs; i++) {
                Vec3 out = randomDirection(random);
                // Most puffs break out near the surface; the rest keep the heart full.
                double reach = radius * (0.35 + 0.65 * Math.sqrt(random.nextDouble()));
                double speed = Mth.lerp(random.nextDouble(), PUFF_SPEED_MIN, PUFF_SPEED_MAX);
                packets.add(puff(ModParticles.NUKE_FIREBALL.get(), center.add(out.scale(reach)), out.scale(speed).add(0, 0.06, 0)));
            }
            if (age % PULSE_TICKS == 0) {
                for (int i = 0; i < HEART_PUFFS; i++) {
                    packets.add(puff(ModParticles.NUKE_FIREBALL.get(), center, randomDirection(random).scale(PUFF_SPEED_MIN)));
                }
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
