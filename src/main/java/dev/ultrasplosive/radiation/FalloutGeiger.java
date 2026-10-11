package dev.ultrasplosive.radiation;

import dev.ultrasplosive.detonation.BlastSavedData;
import dev.ultrasplosive.detonation.BlastScale;
import dev.ultrasplosive.detonation.LevelTasks;
import dev.ultrasplosive.detonation.NukeSettings;
import dev.ultrasplosive.registry.ModEffects;
import dev.ultrasplosive.registry.ModParticles;
import dev.ultrasplosive.registry.ModSounds;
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
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Fallout. For minutes after a nuke, players inside the blast area hear a faint Geiger counter ticking, and the
 * longer and closer they stay, the more dose they take. Dose turns into the Radiation effect in three stages and
 * bleeds off slowly once they leave. The clicks are played at the listener's own position (a hand-held counter
 * rather than a sound source at ground zero), louder toward the crater and with dose.
 */
public final class FalloutGeiger {
    private static final double RADIUS = 110.0;
    private static final int START_DELAY_TICKS = 80;
    private static final int TICKS_PER_MINUTE = 20 * 60;
    /** Length of the clip in ticks; the server re-sends it on this cadence so the ticking is continuous. */
    private static final int CLIP_TICKS = 60;
    private static final float MIN_VOLUME = 0.08F;
    private static final float MAX_VOLUME = 0.45F;
    private static final int MAX_ACTIVE = 4;
    // Dose in arbitrary units: +4 per second at ground zero, -1 per second once clear. Thresholds pick the stage.
    private static final float DOSE_PER_SECOND = 4.0F;
    private static final float DOSE_DECAY_PER_SECOND = 1.0F;
    private static final float DOSE_MAX = 300.0F;
    private static final float[] STAGE_THRESHOLDS = { 8.0F, 45.0F, 120.0F };
    private static final int EFFECT_REFRESH_TICKS = 20 * 12;
    // Ground zero keeps glowing: embers lift off the molten floor, with the odd lava pop and wisp of smoke.
    private static final double GLOW_RADIUS = 30.0;
    private static final int EMBERS_PER_TICK = 3;
    private static final LevelTasks<Fallout> ZONES = LevelTasks.concurrent(MAX_ACTIVE);
    /** Dose belongs to the player, not the level: it travels through portals and only ends with death or logout. */
    private static final Map<UUID, Float> DOSES = new HashMap<>();

    private FalloutGeiger() {
    }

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

    public static void load(ServerLevel level, ListTag list) {
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            Fallout zone = new Fallout(new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z")),
                tag.getDouble("radius"), tag.getDouble("glowRadius"), Math.max(1, tag.getInt("duration")));
            zone.age = tag.getInt("age");
            ZONES.add(level, zone);
        }
    }

    /** Dose and the Geiger clicks; the zones themselves age and glow as level tasks. */
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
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
                float pitch = 0.96F + level.random.nextFloat() * 0.08F;
                player.connection.send(new ClientboundSoundPacket(
                    ModSounds.NUKE_GEIGER, SoundSource.AMBIENT,
                    player.getX(), player.getEyeY(), player.getZ(), Math.min(1.0F, volume), pitch, level.random.nextLong()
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
                    player.addEffect(new MobEffectInstance(ModEffects.RADIATION, EFFECT_REFRESH_TICKS, stage, false, true, true));
                    break;
                }
            }
        }
    }


    /** Death ends the dose: the respawned player starts clean instead of dying again from the old body's reading. */
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            DOSES.remove(player.getUUID());
        }
    }

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        DOSES.remove(event.getEntity().getUUID());
    }

    /** The map is static; without this a single-player dose would follow the player into the next world. */
    public static void onServerStopped(ServerStoppedEvent event) {
        DOSES.clear();
    }

    private static final class Fallout implements LevelTasks.Task {
        private final Vec3 center;
        private final double radius;
        private final double glowRadius;
        private final int durationTicks;
        /** The reading fades out over the last quarter of the fallout, at most a minute. */
        private final int decayTicks;
        private int age;

        private Fallout(Vec3 center, double radius, double glowRadius, int durationTicks) {
            this.center = center;
            this.radius = radius;
            this.glowRadius = glowRadius;
            this.durationTicks = durationTicks;
            this.decayTicks = Math.min(TICKS_PER_MINUTE, Math.max(1, durationTicks / 4));
        }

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
            float fade = Mth.clamp(remaining / (float) decayTicks, 0.0F, 1.0F);
            RandomSource random = level.random;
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
                    level.sendParticles(player, ModParticles.NUKE_EMBER.get(), true, x, y, z, 0,
                        (random.nextDouble() - 0.5) * 0.01, 0.025 + random.nextDouble() * 0.03, (random.nextDouble() - 0.5) * 0.01, 1.0);
                    if (smoke) {
                        level.sendParticles(player, ParticleTypes.SMOKE, true, x, y + 0.3, z, 2, 0.6, 0.2, 0.6, 0.01);
                    }
                    if (pop) {
                        level.sendParticles(player, ParticleTypes.LAVA, true, x, y, z, 1, 0.3, 0.1, 0.3, 0.0);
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
            float decay = Mth.clamp(remaining / (float) decayTicks, 0.0F, 1.0F);
            return (float) (proximity * proximity) * decay;
        }

        private float volumeFor(ServerPlayer player) {
            float exposure = exposureFor(player);
            return exposure > 0 ? MIN_VOLUME + (MAX_VOLUME - MIN_VOLUME) * exposure : 0;
        }
    }
}
