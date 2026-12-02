package dev.atomicbombs.client;

import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

/**
 * A sound played quieter and lower than it was meant to: as heard through blast-deafened ears, or not at all (volume
 * 0) in the silence before Sundial goes off (SundialCountdownClient). Only for fire-and-forget sounds; anything
 * ticked, looped or stopped by instance must not be wrapped (see BlastEffectsClient.onPlaySound).
 */
final class MuffledSound implements SoundInstance {
    /** The sound as it was meant to play, which everything but the volume and pitch is taken from. */
    private final SoundInstance original;
    /** What the original's volume is multiplied by. */
    private final float volumeScale;
    /** What the original's pitch is multiplied by. */
    private final float pitchScale;

    /** The original with its volume and pitch scaled. */
    MuffledSound(SoundInstance original, float volumeScale, float pitchScale) {
        this.original = original;
        this.volumeScale = volumeScale;
        this.pitchScale = pitchScale;
    }

    @Override
    //? if >=1.21.11 {
    /*public ResourceLocation getIdentifier() {
        return original.getIdentifier();
    }
    *///?} else {
    public ResourceLocation getLocation() {
        return original.getLocation();
    }
    //?}

    //? if >=26.4 {
    /*@Override
    public boolean resolveAndSelectSound(SoundManager manager) {
        return original.resolveAndSelectSound(manager);
    }

    @Nullable
    @Override
    public WeighedSoundEvents getSoundEvent() {
        return original.getSoundEvent();
    }
    *///?} else if >=26.3 {
    /*@Nullable
    @Override
    public WeighedSoundEvents getOrResolve(SoundManager manager) {
        return original.getOrResolve(manager);
    }

    @Nullable
    @Override
    public WeighedSoundEvents getSoundEvent() {
        return original.getSoundEvent();
    }
    *///?} else {
    @Nullable
    @Override
    public WeighedSoundEvents resolve(SoundManager manager) {
        return original.resolve(manager);
    }
    //?}

    @Nullable
    @Override
    public Sound getSound() {
        return original.getSound();
    }

    // NeoForge lets a sound supply its own audio stream; vanilla, and so Fabric, always opens the sound file.
    //? if neoforge {
    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary soundBuffers, Sound sound, boolean looping) {
        return original.getStream(soundBuffers, sound, looping);
    }
    //?}

    @Override
    public SoundSource getSource() {
        return original.getSource();
    }

    @Override
    public boolean isLooping() {
        return original.isLooping();
    }

    @Override
    public boolean isRelative() {
        return original.isRelative();
    }

    @Override
    public int getDelay() {
        return original.getDelay();
    }

    /** The original's volume, scaled down. */
    @Override
    public float getVolume() {
        return original.getVolume() * volumeScale;
    }

    /** The original's pitch, scaled down. */
    @Override
    public float getPitch() {
        return original.getPitch() * pitchScale;
    }

    @Override
    public double getX() {
        return original.getX();
    }

    @Override
    public double getY() {
        return original.getY();
    }

    @Override
    public double getZ() {
        return original.getZ();
    }

    @Override
    public Attenuation getAttenuation() {
        return original.getAttenuation();
    }

    @Override
    public boolean canStartSilent() {
        return original.canStartSilent();
    }

    @Override
    public boolean canPlaySound() {
        return original.canPlaySound();
    }
}
