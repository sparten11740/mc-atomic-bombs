package dev.ultrasplosive.platform.fabric.mixin;

import dev.ultrasplosive.UltrasplosiveClient;
import dev.ultrasplosive.client.BlastFogClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The dust fog and the fog colour, where NeoForge fires its fog events: once the game has worked out its own. */
@Mixin(FogRenderer.class)
abstract class FogRendererMixin {
    @Inject(method = "computeFogColor", at = @At("TAIL"))
    private void ultrasplosive$fogColor(
        Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorldAmount, Vector4f color, CallbackInfo ci
    ) {
        Vector3f rgb = new Vector3f(color.x(), color.y(), color.z());
        UltrasplosiveClient.onFogColor(camera, rgb);
        color.set(rgb.x(), rgb.y(), rgb.z(), color.w());
    }

    @Inject(method = "setupFog", at = @At("RETURN"))
    private void ultrasplosive$fog(
        Camera camera, int renderDistance, DeltaTracker deltaTracker, float darkenWorldAmount, ClientLevel level,
        CallbackInfoReturnable<FogData> cir
    ) {
        FogData fog = cir.getReturnValue();
        BlastFogClient.FogRange range = UltrasplosiveClient.onRenderFog(camera, camera.getFluidInCamera(), fog.environmentalEnd);
        if (range != null) {
            range.applyTo(fog);
        }
    }
}
