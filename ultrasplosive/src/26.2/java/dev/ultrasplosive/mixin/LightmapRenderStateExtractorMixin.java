package dev.ultrasplosive.mixin;

import dev.ultrasplosive.client.BlastLightmap;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets the blast tint the lightmap in any dimension, once the game has worked out its own values for the frame. */
@Mixin(LightmapRenderStateExtractor.class)
abstract class LightmapRenderStateExtractorMixin {
    @Inject(method = "extract", at = @At("TAIL"))
    private void ultrasplosive$adjustForBlast(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
        // The values are only worked out again (and the lightmap redrawn) once per tick.
        if (state.needsUpdate) {
            BlastLightmap.adjust(state);
        }
    }
}
