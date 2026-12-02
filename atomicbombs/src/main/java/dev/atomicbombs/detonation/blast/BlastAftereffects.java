package dev.atomicbombs.detonation.blast;

import dev.atomicbombs.detonation.BlastScale;
import dev.atomicbombs.detonation.LevelTasks;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.registry.ModSounds;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What reaches people after the flash: the blast wave, which throws players and everything loose as the dust wall
 * (MushroomCloud) reaches them, and the sound, which arrives late with distance, then rolls on as a rumble.
 */
public final class BlastAftereffects {
    private static final double DISTANT_SOUND_RADIUS = ModSounds.DISTANT_BLAST_RANGE;
    /** How the wave's throw grows with yield: five times the yield throws about 3.6 times as hard. */
    private static final double PUSH_SCALING = 0.8;
    /** Past this yield (Sundial's) the wave throws no harder: a harder throw only means a deadlier landing. */
    private static final double MAX_PUSH_YIELD = 5.0;
    /** How hard the wave throws players, and other entities, outward and up per unit of its strength there. */
    private static final double PLAYER_PUSH = 2.8;
    private static final double PLAYER_LIFT = 0.65;
    private static final double ENTITY_PUSH = 2.3;
    private static final double ENTITY_LIFT = 0.55;
    private static final double RUMBLE_RADIUS = 1000.0;
    private static final int RUMBLE_LAG_TICKS = 25;
    /** The rolls after the first, deeper and fainter as the rumble comes back off the land. */
    private static final List<Roll> LATER_ROLLS = List.of(new Roll(150, 0.8F, 0.72F), new Roll(340, 0.65F, 0.62F));
    private static final int MAX_TARGET_ENTITIES = 512;
    /** Every blast gets its own, however many go off together: each throws at most so many entities. */
    private static final LevelTasks<Blast> BLASTS = LevelTasks.concurrent(Integer.MAX_VALUE);

    private BlastAftereffects() {
    }

    /** One later roll of the rumble: how long after the first, and how much fainter and deeper. */
    private record Roll(int ticks, float volume, float pitch) {
    }

    /** How many are running in a level. */
    public static int running(ServerLevel level) {
        return BLASTS.count(level);
    }

    public static void start(ServerLevel level, Vec3 center, NukeSettings settings) {
        BLASTS.add(level, new Blast(level, center, settings));
    }

    private record DelayedSound(ServerPlayer player, int tick, Holder<SoundEvent> sound, float volume, float pitch, boolean atListener) {
    }

    private static final class Blast implements LevelTasks.Task {
        private final Vec3 center;
        private final List<Entity> targets;
        private final List<DelayedSound> pendingSounds = new ArrayList<>();
        private final double knockbackRadius;
        /** The wave's strength before it falls off with distance. */
        private final double strength;
        private final Set<ServerPlayer> thrownPlayers = Collections.newSetFromMap(new IdentityHashMap<>());
        private int age;

        private Blast(ServerLevel level, Vec3 center, NukeSettings settings) {
            this.center = center;
            this.knockbackRadius = settings.scale(BlastScale.BLAST_WAVE_RADIUS);
            this.strength = Math.pow(Math.min(settings.yield(), MAX_PUSH_YIELD), PUSH_SCALING);
            double distantSoundRadius = settings.scale(DISTANT_SOUND_RADIUS);
            targets = new ArrayList<>(level.getEntitiesOfClass(Entity.class,
                new AABB(center, center).inflate(knockbackRadius),
                entity -> entity instanceof ItemEntity || entity instanceof LivingEntity && !(entity instanceof Player)));
            if (targets.size() > MAX_TARGET_ENTITIES) {
                targets.subList(MAX_TARGET_ENTITIES, targets.size()).clear();
            }
            double rumbleRadius = settings.scale(RUMBLE_RADIUS);
            for (ServerPlayer player : level.players()) {
                double distance = player.position().distanceTo(center);
                if (distance >= 16.0 && distance <= distantSoundRadius) {
                    pendingSounds.add(new DelayedSound(player, BlastScale.soundDelayTicks(distance), ModSounds.NUKE_BLAST_DISTANT.holder(),
                        1.0F, 1.0F, false));
                }
                if (distance <= rumbleRadius) {
                    // Sound lags light: the rumble rolls in a beat after the crack. Close by the crack drowns it out;
                    // out where the crack is faint the rumble is what they hear, at full strength for a long way
                    // before it dies off.
                    double closeBy = Math.clamp(distance / (0.15 * rumbleRadius), 0.0, 1.0);
                    double farOut = Math.clamp((distance - 0.5 * rumbleRadius) / (0.5 * rumbleRadius), 0.0, 1.0);
                    float volume = (float) (Mth.lerp(closeBy, 0.6, 1.0) * Mth.lerp(farOut, 1.0, 0.35));
                    int delay = BlastScale.soundDelayTicks(distance) + RUMBLE_LAG_TICKS;
                    pendingSounds.add(new DelayedSound(player, delay, ModSounds.NUKE_RUMBLE.holder(), volume,
                        0.9F + level.getRandom().nextFloat() * 0.2F, true));
                    for (Roll roll : LATER_ROLLS) {
                        pendingSounds.add(new DelayedSound(player, delay + roll.ticks(), ModSounds.NUKE_RUMBLE.holder(),
                            volume * roll.volume(), roll.pitch(), true));
                    }
                }
            }
        }

        @Override
        public boolean tick(ServerLevel level) {
            age++;
            // Players and entities are thrown as the dust wall (MushroomCloud) reaches them.
            if (age <= BlastScale.BLAST_WAVE_TICKS) {
                double waveRadius = knockbackRadius * BlastScale.waveProgress(age);
                targets.removeIf(entity -> shove(level, entity, waveRadius));
                for (ServerPlayer player : level.players()) {
                    throwPlayer(level, player, waveRadius);
                }
            }
            pendingSounds.removeIf(sound -> sound.tick() <= age && play(level, sound));
            // On the last wave tick the front reaches the knockback radius, so every target has been dealt with.
            return age >= BlastScale.BLAST_WAVE_TICKS && pendingSounds.isEmpty();
        }

        /** Throws an entity once the front has reached it; true when it is done with (thrown, gone or out of range). */
        private boolean shove(ServerLevel level, Entity entity, double waveRadius) {
            if (entity.isRemoved() || entity.level() != level) {
                return true;
            }
            double distance = entity.position().distanceTo(center);
            if (distance <= BlastScale.WAVE_DEAD_ZONE || distance >= knockbackRadius) {
                return true;
            }
            if (distance > waveRadius) {
                return false;
            }
            Vec3 throwVelocity = throwVelocity(entity, distance, ENTITY_PUSH, ENTITY_LIFT);
            if (throwVelocity != null) {
                entity.push(throwVelocity.x, throwVelocity.y, throwVelocity.z);
            }
            return true;
        }

        /** Throws a player once the front reaches them, with the wind roaring past, louder the closer they stood. */
        private void throwPlayer(ServerLevel level, ServerPlayer player, double waveRadius) {
            double distance = player.position().distanceTo(center);
            if (player.isSpectator() || distance >= knockbackRadius || distance > waveRadius || !thrownPlayers.add(player)) {
                return;
            }
            double falloff = 1.0 - distance / knockbackRadius;
            player.connection.send(new ClientboundSoundPacket(
                ModSounds.NUKE_WIND.holder(), SoundSource.WEATHER, player.getX(), player.getEyeY(), player.getZ(),
                (float) (0.5 + 0.7 * falloff), 0.85F + level.getRandom().nextFloat() * 0.3F, level.getRandom().nextLong()
            ));
            Vec3 throwVelocity = distance <= BlastScale.WAVE_DEAD_ZONE ? null : throwVelocity(player, distance, PLAYER_PUSH, PLAYER_LIFT);
            if (throwVelocity != null) {
                BlastEffects.fling(player, throwVelocity);
            }
        }

        /**
         * How hard the wave throws something at a distance: outward from ground zero and up, harder for a bigger blast,
         * not just further. Null right above ground zero, where there is no outward.
         */
        @Nullable
        private Vec3 throwVelocity(Entity entity, double distance, double push, double lift) {
            double dx = entity.getX() - center.x;
            double dz = entity.getZ() - center.z;
            double horizontalDistance = Math.hypot(dx, dz);
            if (horizontalDistance < 0.001) {
                return null;
            }
            double force = (1.0 - distance / knockbackRadius) * strength;
            return new Vec3(dx / horizontalDistance * push * force, lift * force, dz / horizontalDistance * push * force);
        }

        /** Plays a due sound to its listener if they are still here; always consumes it. */
        private boolean play(ServerLevel level, DelayedSound sound) {
            ServerPlayer player = sound.player();
            if (player.level() == level && !player.isRemoved()) {
                // Positional sounds play from ground zero; the rumble is felt everywhere and plays at the ear.
                double x = sound.atListener() ? player.getX() : center.x;
                double y = sound.atListener() ? player.getEyeY() : center.y;
                double z = sound.atListener() ? player.getZ() : center.z;
                player.connection.send(new ClientboundSoundPacket(
                    sound.sound(), SoundSource.BLOCKS, x, y, z, sound.volume(), sound.pitch(), level.getRandom().nextLong()
                ));
            }
            return true;
        }
    }
}
