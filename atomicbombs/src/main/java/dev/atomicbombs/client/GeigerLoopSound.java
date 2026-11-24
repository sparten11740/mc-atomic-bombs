package dev.atomicbombs.client;

import dev.atomicbombs.registry.ModSounds;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** The faint Geiger counter that ticks in the background while a bomb's control panel is open (see PanelScreen). */
final class GeigerLoopSound extends AbstractTickableSoundInstance {
    /** Set when the panel closes; the sound stops on its next tick. */
    private boolean stopRequested;

    /** A quiet loop heard the same wherever the player stands. */
    GeigerLoopSound() {
        super(ModSounds.NUKE_GEIGER.get(), SoundSource.AMBIENT, RandomSource.create());
        this.looping = true;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
        this.volume = 0.22F;
        this.pitch = 1.0F;
    }

    /** Stops the loop on its next tick, as the sound engine expects a tickable sound to stop itself. */
    void requestStop() {
        stopRequested = true;
    }

    /** Stops once asked to. */
    @Override
    public void tick() {
        if (stopRequested) {
            stop();
        }
    }
}
