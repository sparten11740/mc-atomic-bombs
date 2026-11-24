package dev.atomicbombs.client;

import dev.atomicbombs.registry.ModSounds;
import dev.atomicbombs.util.ClientClock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * The ground wave of Sundial's blast, heard underfoot as the quake runs through: the hit as it arrives, then the
 * ground rumbling, grinding and cracking for the half minute the camera heaves. The clip's body is steady; this
 * shapes it tick by tick to the same envelope BlastEffectsClient gives the heavy shake, surging in the same waves
 * and dying away with it, so what is heard is what is felt. Played at the player's ear, since the ground is
 * everywhere, and never muffled by deafness, which leaves looping and ticking sounds alone.
 */
final class SundialQuakeSound extends AbstractTickableSoundInstance {
    /** How loud the ground gets right under the blast. */
    private static final float MAX_VOLUME = 1.0F;
    /** The level the quake shakes; the sound stops if the player leaves it. */
    private final ClientLevel level;
    /** Client time the quake reached the player. */
    private final long started;
    /** 0..1: how hard the quake shakes the player, as the shake payload said. */
    private final float intensity;

    /** A quake of an intensity reaching the player in a level now. */
    SundialQuakeSound(ClientLevel level, float intensity) {
        super(ModSounds.SUNDIAL_QUAKE.get(), SoundSource.BLOCKS, RandomSource.create());
        this.level = level;
        this.started = ClientClock.ticks(level);
        this.intensity = intensity;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
        // A faint quake far out is also a slower one: the ground rolls rather than cracks.
        this.pitch = 0.85F + 0.15F * intensity;
        this.volume = volumeAt(0);
    }

    /** How hard this quake shakes the player, to tell a stronger arrival from a weaker one. */
    float intensity() {
        return intensity;
    }

    /** A stronger quake has arrived over this one; the engine drops it on its next tick. */
    void cut() {
        stop();
    }

    /** Follows the shake's envelope, and stops when the shake is over or the player has left the level. */
    @Override
    public void tick() {
        long elapsed = ClientClock.ticks(level) - started;
        if (Minecraft.getInstance().level != level || elapsed >= BlastEffectsClient.HEAVY_SHAKE_TICKS) {
            stop();
            return;
        }
        volume = volumeAt(elapsed);
    }

    /** As loud as the ground is shaking at a moment, on the heavy shake's own envelope. */
    private float volumeAt(long elapsed) {
        return (float) Math.max(0.01, MAX_VOLUME * BlastEffectsClient.heavyShake(elapsed, intensity));
    }
}
