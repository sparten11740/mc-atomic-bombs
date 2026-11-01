package dev.ultrasplosive.detonation.blast;

import dev.ultrasplosive.detonation.BlastScale;
import dev.ultrasplosive.detonation.LevelTasks;
import dev.ultrasplosive.detonation.NukeSettings;
import dev.ultrasplosive.registry.ModSounds;
import java.util.ArrayList;
import java.util.List;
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

public final class BlastAftereffects {
    private static final double DISTANT_SOUND_RADIUS = ModSounds.DISTANT_BLAST_RANGE;
    private static final double RUMBLE_RADIUS = 1000.0;
    private static final int RUMBLE_LAG_TICKS = 25;
    /** The rolls after the first, deeper and fainter as the rumble comes back off the land. */
    private static final List<Roll> LATER_ROLLS = List.of(new Roll(150, 0.8F, 0.72F), new Roll(340, 0.65F, 0.62F));
    private static final int MAX_ACTIVE = 4;
    private static final int MAX_TARGET_ENTITIES = 512;
    private static final LevelTasks<Blast> BLASTS = LevelTasks.concurrent(MAX_ACTIVE);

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
        private int age;

        private Blast(ServerLevel level, Vec3 center, NukeSettings settings) {
            this.center = center;
            this.knockbackRadius = settings.scale(BlastScale.BLAST_WAVE_RADIUS);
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
                    double closeBy = Mth.clamp(distance / (0.15 * rumbleRadius), 0.0, 1.0);
                    double farOut = Mth.clamp((distance - 0.5 * rumbleRadius) / (0.5 * rumbleRadius), 0.0, 1.0);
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
            // Entities are thrown as the dust wall (MushroomCloud) reaches them.
            if (age <= BlastScale.BLAST_WAVE_TICKS) {
                double waveRadius = knockbackRadius * BlastScale.waveProgress(age);
                targets.removeIf(entity -> shove(level, entity, waveRadius));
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
            double dx = entity.getX() - center.x;
            double dz = entity.getZ() - center.z;
            double horizontalDistance = Math.hypot(dx, dz);
            if (horizontalDistance > 0.001) {
                double falloff = 1.0 - distance / knockbackRadius;
                double push = 2.3 * falloff;
                entity.push(dx / horizontalDistance * push, 0.55 * falloff, dz / horizontalDistance * push);
            }
            return true;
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
