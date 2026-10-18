package dev.ultrasplosive.platform.fabric.mixin;

import dev.ultrasplosive.UltrasplosiveClient;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Lets the blast swap a sound for a muffled one as it starts, as NeoForge's sound event does. */
@Mixin(SoundEngine.class)
abstract class SoundEngineMixin {
    @ModifyVariable(method = "play", at = @At("HEAD"), argsOnly = true)
    private SoundInstance ultrasplosive$muffle(SoundInstance sound) {
        return UltrasplosiveClient.onPlaySound(sound);
    }
}
