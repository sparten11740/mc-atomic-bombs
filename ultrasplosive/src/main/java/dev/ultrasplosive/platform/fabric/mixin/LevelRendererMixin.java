package dev.ultrasplosive.platform.fabric.mixin;

import dev.ultrasplosive.client.BlackRainRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Under the gloom the storm falls as black rain: {@link BlackRainRenderer} takes the weather pass first and, when
 * it draws, the regular rain and snow are skipped; otherwise they run as usual.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @Shadow
    private ClientLevel level;
    @Shadow
    private int ticks;

    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void ultrasplosive$blackRain(
        LightTexture lightTexture, float partialTick, double camX, double camY, double camZ, CallbackInfo ci
    ) {
        if (level != null && BlackRainRenderer.render(level, ticks, partialTick, lightTexture, camX, camY, camZ)) {
            ci.cancel();
        }
    }
}
