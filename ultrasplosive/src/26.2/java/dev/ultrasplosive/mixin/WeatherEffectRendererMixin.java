package dev.ultrasplosive.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ultrasplosive.client.BlackRainRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Under the gloom the storm falls as black rain: {@link BlackRainRenderer} swaps in its own curtain once the game
 * has worked out where rain and snow fall this frame, and darkens it as it is drawn.
 */
@Mixin(WeatherEffectRenderer.class)
abstract class WeatherEffectRendererMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void ultrasplosive$blackRain(ClientLevel level, float partialTicks, Vec3 cameraPos, WeatherRenderState state, CallbackInfo ci) {
        BlackRainRenderer.extract(level, partialTicks, cameraPos, state);
    }

    @ModifyExpressionValue(method = "renderInstances", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;white(F)I"))
    private int ultrasplosive$blackRainColor(int color) {
        return BlackRainRenderer.tint(color);
    }
}
