package dev.atomicbombs.client;

import dev.atomicbombs.detonation.NuclearWinter;
import dev.atomicbombs.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * The nuclear winter's endless wind, at the player's ear: as loud as the winter is strong out under the open sky,
 * and muffled to a moan under a roof. It stops by itself when the winter lifts or the player leaves its level.
 */
final class WinterWindSound extends AbstractTickableSoundInstance {
    /** The wind's volume under the open sky at the winter's full strength. */
    private static final float OUTSIDE_VOLUME = 0.8F;
    /** The same under a roof. */
    private static final float INSIDE_VOLUME = 0.2F;
    /** How much of the way to its new volume the wind goes each tick: it rises and falls over a second or two. */
    private static final float EASE = 0.05F;
    /** The level whose winter this is; the wind stops once the player is no longer in it. */
    private final ClientLevel level;

    /** A wind for the winter in a level, starting almost silent and rising to its volume. */
    WinterWindSound(ClientLevel level) {
        super(ModSounds.WINTER_WIND.get(), SoundSource.WEATHER, RandomSource.create());
        this.level = level;
        this.looping = true;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
        this.volume = 0.01F;
    }

    /** Eases toward the volume for the winter's strength and whether the player is under the sky, or stops. */
    @Override
    public void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        float strength = NuclearWinter.strength(level);
        if (minecraft.level != level || minecraft.player == null || strength <= 0) {
            stop();
            return;
        }
        boolean outside = level.canSeeSky(BlockPos.containing(minecraft.player.getEyePosition()));
        float target = strength * (outside ? OUTSIDE_VOLUME : INSIDE_VOLUME);
        volume = Math.max(0.01F, volume + (target - volume) * EASE);
    }
}
