package dev.atomicbombs.radiation;

import dev.atomicbombs.detonation.BlastSavedData;
import dev.atomicbombs.detonation.BlastScale;
import dev.atomicbombs.detonation.LevelTasks;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.registry.ModEffects;
import dev.atomicbombs.registry.ModParticles;
import dev.atomicbombs.registry.ModSounds;
import dev.atomicbombs.util.Nbt;
import dev.atomicbombs.util.Particles;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Fallout. For minutes after a nuke, players inside the blast area hear a faint Geiger counter ticking, and the
 * longer and closer they stay, the more dose they take. Dose turns into the Radiation effect in three stages and
 * bleeds off slowly once they leave. The clicks are played at the listener's own position (a hand-held counter
 * rather than a sound source at ground zero), louder toward the crater and with dose.
 */
public final class FalloutGeiger {
    /** How far from ground zero the fallout reaches, in blocks, for the regular Fat Man; it scales with the blast. */
    private static final double RADIUS = 110.0;
    /** How long after the blast the clicks, the dose and the embers begin. */
    private static final int START_DELAY_TICKS = 80;
    /** Ticks in a minute, as the bomb's settings give the fallout's length in minutes. */
    private static final int TICKS_PER_MINUTE = 20 * 60;
    /** Length of the clip in ticks; the server re-sends it on this cadence so the ticking is continuous. */
    private static final int CLIP_TICKS = 60;
    /** The clicks' volume at the edge of a zone, faint but there. */
    private static final float MIN_VOLUME = 0.08F;
    /** The clicks' volume at ground zero, before dose makes them louder still. */
    private static final float MAX_VOLUME = 0.45F;
    // Dose in arbitrary units: +4 per second at ground zero, -1 per second once clear. Thresholds pick the stage.
    /** Dose taken each second at ground zero; less further out and as the fallout fades. */
    private static final float DOSE_PER_SECOND = 4.0F;
    /** Dose lost each second once clear of every zone. */
    private static final float DOSE_DECAY_PER_SECOND = 1.0F;
    /** The most dose a player can carry, so it bleeds off within five minutes of leaving however long they stayed. */
    private static final float DOSE_MAX = 300.0F;
    /** The dose at which each level of the Radiation effect begins, from I to III. */
    private static final float[] STAGE_THRESHOLDS = { 8.0F, 45.0F, 120.0F };
    /** How long the Radiation effect lasts from its last renewal; it is renewed every second while the dose is high. */
    private static final int EFFECT_REFRESH_TICKS = 20 * 12;
    // Ground zero keeps glowing: embers lift off the molten floor, with the odd lava pop and wisp of smoke.
    /** How far from ground zero the embers rise, in blocks, for the regular Fat Man; it scales with the blast. */
    private static final double GLOW_RADIUS = 30.0;
    /** Embers a tick over the regular Fat Man's glow while it is fresh; more for bigger blasts, fewer as it fades. */
    private static final int EMBERS_PER_TICK = 3;
    /** Every blast leaves its own zone, however many go off: each costs a few distance checks and embers a tick. */
    private static final LevelTasks<Fallout> ZONES = LevelTasks.concurrent(Integer.MAX_VALUE);
    /** Dose belongs to the player, not the level: it travels through portals and only ends with death or logout. */
    private static final Map<UUID, Float> DOSES = new HashMap<>();

    private FalloutGeiger() {
    }

    /** How many are running in a level. */
    public static int running(ServerLevel level) {
        return ZONES.count(level);
    }

    /** A player's dose in arbitrary units: {@link #STAGE_THRESHOLDS} says what it does to them. */
    public static float dose(ServerPlayer player) {
        return DOSES.getOrDefault(player.getUUID(), 0.0F);
    }

    /** Lays a fallout zone over a blast, unless its settings have no fallout. */
    public static void start(ServerLevel level, Vec3 center, NukeSettings settings) {
        if (settings.falloutMinutes() <= 0) {
            return;
        }
        ZONES.add(level, new Fallout(center, settings.scale(RADIUS), settings.scale(GLOW_RADIUS), settings.falloutMinutes() * TICKS_PER_MINUTE));
    }

    /** The level's fallout zones, for {@link BlastSavedData}. */
    public static ListTag save(ServerLevel level) {
        ListTag list = new ListTag();
        for (Fallout zone : ZONES.in(level)) {
            CompoundTag tag = new CompoundTag();
            tag.putDouble("x", zone.center.x);
            tag.putDouble("y", zone.center.y);
            tag.putDouble("z", zone.center.z);
            tag.putDouble("radius", zone.radius);
            tag.putDouble("glowRadius", zone.glowRadius);
            tag.putInt("duration", zone.durationTicks);
            tag.putInt("age", zone.age);
            list.add(tag);
        }
        return list;
    }

    /** Puts back the zones {@link #save} wrote, from {@link BlastSavedData}. */
    public static void load(ServerLevel level, List<CompoundTag> list) {
        for (CompoundTag tag : list) {
            Fallout zone = new Fallout(new Vec3(Nbt.getDouble(tag, "x"), Nbt.getDouble(tag, "y"), Nbt.getDouble(tag, "z")),
                Nbt.getDouble(tag, "radius"), Nbt.getDouble(tag, "glowRadius"), Math.max(1, Nbt.getInt(tag, "duration")));
            zone.age = Nbt.getInt(tag, "age");
            ZONES.add(level, zone);
        }
    }

    /** Dose and the Geiger clicks; the zones themselves age and glow as level tasks. */
    public static void onLevelTick(ServerLevel level) {
        boolean anyZone = ZONES.count(level) > 0;
        if (!anyZone && DOSES.isEmpty()) {
            return;
        }
        Iterable<Fallout> zones = ZONES.in(level);
        if (level.getGameTime() % 20 == 0) {
            updateDoses(level, zones);
        }
        if (!anyZone) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            // Stagger players so a crowd does not all restart the clip on the same tick.
            if (Math.floorMod(level.getGameTime() + player.getId() * 7L, CLIP_TICKS) != 0) {
                continue;
            }
            // Overlapping zones do not stack; the player hears the strongest reading, louder as dose builds.
            float volume = 0;
            for (Fallout zone : zones) {
                volume = Math.max(volume, zone.volumeFor(player));
            }
            float dose = DOSES.getOrDefault(player.getUUID(), 0.0F);
            volume *= 1.0F + Math.min(1.0F, dose / STAGE_THRESHOLDS[2]);
            if (volume > 0) {
                float pitch = 0.96F + level.getRandom().nextFloat() * 0.08F;
                player.connection.send(new ClientboundSoundPacket(
                    ModSounds.NUKE_GEIGER.holder(), SoundSource.AMBIENT,
                    player.getX(), player.getEyeY(), player.getZ(), Math.min(1.0F, volume), pitch, level.getRandom().nextLong()
                ));
            }
        }
    }

    /** Once a second: accumulate dose inside zones, bleed it off outside, and keep the Radiation effect in step. */
    private static void updateDoses(ServerLevel level, Iterable<Fallout> zones) {
        for (ServerPlayer player : level.players()) {
            // A body lying at ground zero does not keep soaking up dose for the player who respawns.
            if (!player.isAlive()) {
                continue;
            }
            float exposure = 0;
            for (Fallout zone : zones) {
                exposure = Math.max(exposure, zone.exposureFor(player));
            }
            float dose = DOSES.getOrDefault(player.getUUID(), 0.0F);
            if (exposure > 0) {
                dose = Math.min(DOSE_MAX, dose + exposure * DOSE_PER_SECOND);
            } else {
                dose = Math.max(0.0F, dose - DOSE_DECAY_PER_SECOND);
            }
            if (dose <= 0) {
                DOSES.remove(player.getUUID());
                continue;
            }
            DOSES.put(player.getUUID(), dose);

            // Creative players get the effect too, for the vignette and the Geiger ramp; the effect itself skips
            // damage and hunger for anyone invulnerable. Spectators are not really there.
            if (player.isSpectator()) {
                continue;
            }
            for (int stage = STAGE_THRESHOLDS.length - 1; stage >= 0; stage--) {
                if (dose >= STAGE_THRESHOLDS[stage]) {
                    player.addEffect(new MobEffectInstance(ModEffects.RADIATION.holder(), EFFECT_REFRESH_TICKS, stage, false, true, true));
                    break;
                }
            }
        }
    }

    /** Death ends the dose: the respawned player starts clean instead of dying again from the old body's reading. */
    public static void onPlayerDeath(ServerPlayer player) {
        DOSES.remove(player.getUUID());
    }

    /** Logging out ends the dose, so the map does not keep players who have gone. */
    public static void onPlayerLoggedOut(ServerPlayer player) {
        DOSES.remove(player.getUUID());
    }

    /** The map is static; without this a single-player dose would follow the player into the next world. */
    public static void onServerStopped() {
        DOSES.clear();
    }

    /** One blast's fallout zone: it glows, doses whoever stands in it and fades out over its duration. */
    private static final class Fallout implements LevelTasks.Task {
        /** Ground zero. */
        private final Vec3 center;
        /** How far the dose and the clicks reach. */
        private final double radius;
        /** How far the embers rise. */
        private final double glowRadius;
        /** How long the fallout lasts once it has begun. */
        private final int durationTicks;
        /** The reading fades out over the last quarter of the fallout, at most a minute. */
        private final int decayTicks;
        /** Ticks since the blast, the start delay included. */
        private int age;

        /** A zone just laid; {@link FalloutGeiger#load} sets the age of one saved part way through. */
        private Fallout(Vec3 center, double radius, double glowRadius, int durationTicks) {
            this.center = center;
            this.radius = radius;
            this.glowRadius = glowRadius;
            this.durationTicks = durationTicks;
            this.decayTicks = Math.min(TICKS_PER_MINUTE, Math.max(1, durationTicks / 4));
        }

        /** Ages the zone and sends its embers; done once the fallout has run its course. */
        @Override
        public boolean tick(ServerLevel level) {
            if (++age > START_DELAY_TICKS + durationTicks) {
                return true;
            }
            emitAfterglow(level);
            return false;
        }

        /** Embers off the crater floor, fading with the fallout; only sent to players close enough to see them. */
        private void emitAfterglow(ServerLevel level) {
            if (age < START_DELAY_TICKS) {
                return;
            }
            List<ServerPlayer> viewers = level.players().stream()
                .filter(player -> player.position().distanceToSqr(center) <= BlastScale.LINGER_VIEW_DISTANCE * BlastScale.LINGER_VIEW_DISTANCE)
                .toList();
            if (viewers.isEmpty()) {
                return;
            }
            int remaining = START_DELAY_TICKS + durationTicks - age;
            float fade = Math.clamp(remaining / (float) decayTicks, 0.0F, 1.0F);
            RandomSource random = level.getRandom();
            int embers = (int) Math.ceil(EMBERS_PER_TICK * Math.sqrt(glowRadius / GLOW_RADIUS) * (0.3 + 0.7 * fade));
            for (int i = 0; i < embers; i++) {
                double distance = glowRadius * Math.sqrt(random.nextDouble());
                double angle = random.nextDouble() * Mth.TWO_PI;
                double x = center.x + Math.cos(angle) * distance;
                double z = center.z + Math.sin(angle) * distance;
                BlockPos probe = BlockPos.containing(x, center.y, z);
                if (!level.isLoaded(probe)) {
                    continue;
                }
                double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, probe.getX(), probe.getZ()) + 0.1;
                // The first ember of the tick also carries the occasional wisp of smoke and lava pop.
                boolean smoke = i == 0 && age % 2 == 0;
                boolean pop = i == 0 && age % 9 == 0;
                for (ServerPlayer player : viewers) {
                    Particles.sendFar(level, player, ModParticles.NUKE_EMBER.get(), x, y, z, 0,
                        (random.nextDouble() - 0.5) * 0.01, 0.025 + random.nextDouble() * 0.03, (random.nextDouble() - 0.5) * 0.01, 1.0);
                    if (smoke) {
                        Particles.sendFar(level, player, ParticleTypes.SMOKE, x, y + 0.3, z, 2, 0.6, 0.2, 0.6, 0.01);
                    }
                    if (pop) {
                        Particles.sendFar(level, player, ParticleTypes.LAVA, x, y, z, 1, 0.3, 0.1, 0.3, 0.0);
                    }
                }
            }
        }

        /** 0..1: how hot the ground is where this player stands, falling off with distance and decaying over time. */
        private float exposureFor(ServerPlayer player) {
            if (age < START_DELAY_TICKS || player.isSpectator()) {
                return 0;
            }
            double distance = player.position().distanceTo(center);
            if (distance >= radius) {
                return 0;
            }
            double proximity = 1.0 - distance / radius;
            int remaining = START_DELAY_TICKS + durationTicks - age;
            float decay = Math.clamp(remaining / (float) decayTicks, 0.0F, 1.0F);
            return (float) (proximity * proximity) * decay;
        }

        /** How loud the clicks are for this player: from faint at the edge to MAX_VOLUME at ground zero; 0 outside. */
        private float volumeFor(ServerPlayer player) {
            float exposure = exposureFor(player);
            return exposure > 0 ? MIN_VOLUME + (MAX_VOLUME - MIN_VOLUME) * exposure : 0;
        }
    }
}
