package dev.ultrasplosive.client;

import dev.ultrasplosive.registry.ModSounds;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** The faint Geiger counter that ticks in the background while the creative bomb's control panel is open. */
final class GeigerLoopSound extends AbstractTickableSoundInstance {
    private boolean stopRequested;

    GeigerLoopSound() {
        super(ModSounds.NUKE_GEIGER.get(), SoundSource.AMBIENT, RandomSource.create());
        this.looping = true;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
        this.volume = 0.22F;
        this.pitch = 1.0F;
    }

    void requestStop() {
        stopRequested = true;
    }

    @Override
    public void tick() {
        if (stopRequested) {
            stop();
        }
    }
}
