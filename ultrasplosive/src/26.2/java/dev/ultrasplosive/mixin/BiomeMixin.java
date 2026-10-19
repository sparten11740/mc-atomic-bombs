package dev.ultrasplosive.mixin;

import dev.ultrasplosive.detonation.NuclearWinter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * In Sundial's nuclear winter no biome is warm enough to rain: what falls is snow, which settles and freezes the water
 * as in any cold biome. The game asks this from the server, the client's weather renderer and world generation alike.
 */
@Mixin(Biome.class)
abstract class BiomeMixin {
    @Inject(method = "warmEnoughToRain", at = @At("HEAD"), cancellable = true)
    private void ultrasplosive$nuclearWinter(BlockPos pos, int seaLevel, CallbackInfoReturnable<Boolean> cir) {
        if (NuclearWinter.snowsEverywhere()) {
            cir.setReturnValue(false);
        }
    }
}
