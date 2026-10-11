package dev.ultrasplosive.explosion;

import dev.ultrasplosive.sound.ModSounds;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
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
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

public final class BlastAftereffects {
    // Matches the visual blast wave in MushroomCloud so entities are thrown as the dust wall reaches them.
    private static final double KNOCKBACK_RADIUS = 160.0;
    private static final double DISTANT_SOUND_RADIUS = ModSounds.DISTANT_BLAST_RANGE;
    private static final double RUMBLE_RADIUS = 400.0;
    private static final int RUMBLE_LAG_TICKS = 25;
    private static final int SHOCKWAVE_TICKS = 70;
    private static final int MAX_ACTIVE_BLASTS = 4;
    private static final int MAX_TARGET_ENTITIES = 512;
    private static final Map<ServerLevel, List<Blast>> ACTIVE = new IdentityHashMap<>();

    private BlastAftereffects() {
    }

    public static void start(ServerLevel level, Vec3 center, NukeSettings settings) {
        List<Blast> blasts = ACTIVE.computeIfAbsent(level, ignored -> new ArrayList<>());
        if (blasts.size() < MAX_ACTIVE_BLASTS) {
            blasts.add(new Blast(level, center, settings));
        }
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        List<Blast> blasts = ACTIVE.get(level);
        if (blasts == null) {
            return;
        }
        for (Iterator<Blast> iterator = blasts.iterator(); iterator.hasNext();) {
            if (iterator.next().tick(level)) {
                iterator.remove();
            }
        }
        if (blasts.isEmpty()) {
            ACTIVE.remove(level);
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ACTIVE.remove(level);
        }
    }

    private record DelayedSound(ServerPlayer player, int tick, Holder<SoundEvent> sound, float volume, float pitch, boolean atListener) {
    }

    private static final class Blast {
        private final Vec3 center;
        private final List<Entity> targets;
        private final List<DelayedSound> pendingSounds = new ArrayList<>();
        private final double knockbackRadius;
        private int age;

        private Blast(ServerLevel level, Vec3 center, NukeSettings settings) {
            this.center = center;
            this.knockbackRadius = settings.scale(KNOCKBACK_RADIUS);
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
                    pendingSounds.add(new DelayedSound(player, (int) Math.ceil(distance / 8.0), ModSounds.NUKE_BLAST_DISTANT, 1.0F, 1.0F, false));
                }
                if (distance <= rumbleRadius) {
                    // Sound lags light: the rumble rolls in a beat after the crack, and the further out the listener
                    // the more the rumble dominates what they hear.
                    float volume = (float) Mth.clamp(0.45 + 0.75 * (distance / rumbleRadius), 0.45, 1.2);
                    int delay = (int) Math.ceil(distance / 8.0) + RUMBLE_LAG_TICKS;
                    pendingSounds.add(new DelayedSound(player, delay, ModSounds.NUKE_RUMBLE, volume, 0.9F + level.random.nextFloat() * 0.2F, true));
                }
            }
        }

        private boolean tick(ServerLevel level) {
            age++;
            if (age <= SHOCKWAVE_TICKS) {
                double progress = age / (double) SHOCKWAVE_TICKS;
                double waveRadius = knockbackRadius * (1.0 - (1.0 - progress) * (1.0 - progress));
                targets.removeIf(entity -> shove(level, entity, waveRadius));
            }
            pendingSounds.removeIf(sound -> sound.tick() <= age && play(level, sound));
            // On the last wave tick the front reaches the knockback radius, so every target has been dealt with.
            return age >= SHOCKWAVE_TICKS && pendingSounds.isEmpty();
        }

        /** Throws an entity once the front has reached it; true when it is done with (thrown, gone or out of range). */
        private boolean shove(ServerLevel level, Entity entity, double waveRadius) {
            if (entity.isRemoved() || entity.level() != level) {
                return true;
            }
            double distance = entity.position().distanceTo(center);
            if (distance <= 12.0 || distance >= knockbackRadius) {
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
                    sound.sound(), SoundSource.BLOCKS, x, y, z, sound.volume(), sound.pitch(), level.random.nextLong()
                ));
            }
            return true;
        }
    }
}
