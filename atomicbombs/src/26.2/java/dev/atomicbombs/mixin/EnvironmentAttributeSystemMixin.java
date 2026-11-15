package dev.atomicbombs.mixin;

import dev.atomicbombs.detonation.NuclearWinterAttributes;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lays the nuclear winter over every level's sky, light and weather, after the game's own weather layers. */
@Mixin(EnvironmentAttributeSystem.class)
abstract class EnvironmentAttributeSystemMixin {
    @Inject(method = "addDefaultLayers", at = @At("TAIL"))
    private static void atomicbombs$addNuclearWinter(EnvironmentAttributeSystem.Builder builder, Level level, CallbackInfo ci) {
        NuclearWinterAttributes.addLayers(builder, level);
    }
}
