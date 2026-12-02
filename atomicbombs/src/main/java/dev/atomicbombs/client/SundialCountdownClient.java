package dev.atomicbombs.client;

import dev.atomicbombs.block.SundialBlockEntity;
import dev.atomicbombs.detonation.SundialDetonation;
import dev.atomicbombs.util.ClientClock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
//? if >=26.4
/*import net.minecraft.core.Holder;*/
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The last seconds of Sundial's countdown, for everyone within earshot of its siren who has it loaded: a heartbeat
 * that quickens through the final five seconds, then, two seconds before the flash, every sound in the world stops
 * dead. Nothing plays in that silence; the next thing anyone hears is Gnomon.
 */
public final class SundialCountdownClient {
    /** The heartbeat starts this long before the flash. */
    private static final int HEARTBEAT_TICKS = 100;
    /** The silence falls this long before the flash. */
    private static final int SILENCE_TICKS = 40;
    /** Ticks between beats as the heartbeat starts. */
    private static final float BEAT_START = 20.0F;
    /** Ticks between beats just before the silence. */
    private static final float BEAT_END = 7.0F;
    /** The level the silence has fallen in, whose clock silentUntil is by. */
    private static ClientLevel silentLevel;
    /** Client time the silence ends at, as Gnomon goes off. */
    private static long silentUntil = Long.MIN_VALUE;
    /** Client time the next heartbeat is due. */
    private static long nextBeat = Long.MIN_VALUE;

    private SundialCountdownClient() {
    }

    /** Forgets the silence and the heartbeat's rhythm as the player leaves the level, whose clock they were set by. */
    public static void forget() {
        silentLevel = null;
        silentUntil = Long.MIN_VALUE;
        nextBeat = Long.MIN_VALUE;
    }

    /** Every client tick for every loaded Sundial anchor (SundialBlock's client ticker). */
    public static void onSundialTick(SundialBlockEntity entity) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || entity.getLevel() != level || minecraft.player == null || !entity.isArmed()) {
            return;
        }
        Vec3 center = Vec3.atCenterOf(entity.getBlockPos());
        if (minecraft.player.position().distanceToSqr(center) > SundialDetonation.SIREN_RANGE * SundialDetonation.SIREN_RANGE) {
            return;
        }
        long now = ClientClock.ticks(level);
        long remaining = entity.remainingTicks(now);
        if (remaining <= 0) {
            return;
        }
        if (remaining <= SILENCE_TICKS) {
            if (silentLevel != level || now >= silentUntil) {
                minecraft.getSoundManager().stop();
            }
            silentLevel = level;
            silentUntil = now + remaining + 1;
        } else if (remaining <= HEARTBEAT_TICKS && now >= nextBeat) {
            float progress = 1.0F - (remaining - SILENCE_TICKS) / (float) (HEARTBEAT_TICKS - SILENCE_TICKS);
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(
                //? if >=26.4 {
                /*Holder.direct(SoundEvents.WARDEN_HEARTBEAT),
                *///?} else {
                SoundEvents.WARDEN_HEARTBEAT,
                //?}
                1.0F, 0.6F + 0.4F * progress));
            nextBeat = now + Math.round(Mth.lerp(progress, BEAT_START, BEAT_END));
        }
    }

    /** During the silence, any sound that starts plays at no volume; returns the sound to play instead. */
    public static SoundInstance onPlaySound(SoundInstance sound) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || level != silentLevel || ClientClock.ticks(level) >= silentUntil) {
            return sound;
        }
        // Sounds the game keeps a handle on cannot be wrapped (see BlastEffectsClient.onPlaySound).
        if (sound instanceof TickableSoundInstance || sound.isLooping() || sound.getDelay() > 0) {
            return sound;
        }
        return new MuffledSound(sound, 0.0F, 1.0F);
    }
}
