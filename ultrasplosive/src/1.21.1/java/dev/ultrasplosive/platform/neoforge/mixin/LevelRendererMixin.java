package dev.ultrasplosive.platform.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ultrasplosive.client.BlackRainRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Under the gloom the storm falls as black rain: {@link BlackRainRenderer} takes the weather pass first and, when
 * it draws, the dimension's own weather (vanilla's or another mod's) is skipped; otherwise it runs as usual.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @WrapOperation(method = "renderSnowAndRain", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;renderSnowAndRain(Lnet/minecraft/client/multiplayer/ClientLevel;IFLnet/minecraft/client/renderer/LightTexture;DDD)Z"))
    private boolean ultrasplosive$blackRain(
        DimensionSpecialEffects effects, ClientLevel level, int ticks, float partialTick, LightTexture lightTexture,
        double camX, double camY, double camZ, Operation<Boolean> original
    ) {
        return BlackRainRenderer.render(level, ticks, partialTick, lightTexture, camX, camY, camZ)
            || original.call(effects, level, ticks, partialTick, lightTexture, camX, camY, camZ);
    }
}
