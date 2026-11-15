package dev.atomicbombs.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.atomicbombs.client.BlackRainRenderer;
//? if >=26.2
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
//? if <26.2
/*import net.minecraft.world.level.Level;*/
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Under the gloom the storm falls as black rain: {@link BlackRainRenderer} swaps in its own curtain once the game
 * has worked out where rain and snow fall this frame, and darkens it as it is drawn (from 26.3, as its vertices are
 * written).
 */
@Mixin(WeatherEffectRenderer.class)
abstract class WeatherEffectRendererMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    //? if >=26.2 {
    private void atomicbombs$blackRain(ClientLevel level, float partialTicks, Vec3 cameraPos, WeatherRenderState state, CallbackInfo ci) {
    //?} else {
    /*private void atomicbombs$blackRain(Level level, int ticks, float partialTicks, Vec3 cameraPos, WeatherRenderState state, CallbackInfo ci) {
    *///?}
        BlackRainRenderer.extract(level, partialTicks, cameraPos, state);
    }

    //? if >=26.3 {
    /*@ModifyExpressionValue(method = "prepareInstances", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;white(F)I"))
    *///?} else {
    @ModifyExpressionValue(method = "renderInstances", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;white(F)I"))
    //?}
    private int atomicbombs$blackRainColor(int color) {
        return BlackRainRenderer.tint(color);
    }
}
