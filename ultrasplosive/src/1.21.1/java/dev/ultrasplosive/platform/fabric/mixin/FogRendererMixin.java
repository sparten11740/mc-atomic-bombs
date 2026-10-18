package dev.ultrasplosive.platform.fabric.mixin;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.ultrasplosive.UltrasplosiveClient;
import dev.ultrasplosive.client.BlastFogClient;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The dust fog and the fog colour, at the points where NeoForge fires its fog events. */
@Mixin(FogRenderer.class)
abstract class FogRendererMixin {
    @Shadow
    private static float fogRed;
    @Shadow
    private static float fogGreen;
    @Shadow
    private static float fogBlue;

    /** Just before the colour is applied; the earlier clearColor call is a branch that goes on to this one. */
    @Inject(method = "setupColor", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/systems/RenderSystem;clearColor(FFFF)V", ordinal = 1))
    private static void ultrasplosive$fogColor(
        Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorldAmount, CallbackInfo ci
    ) {
        Vector3f color = new Vector3f(fogRed, fogGreen, fogBlue);
        UltrasplosiveClient.onFogColor(camera, color);
        fogRed = color.x();
        fogGreen = color.y();
        fogBlue = color.z();
    }

    @Inject(method = "setupFog", at = @At("TAIL"))
    private static void ultrasplosive$fog(
        Camera camera, FogRenderer.FogMode mode, float farPlaneDistance, boolean thickFog, float partialTick, CallbackInfo ci
    ) {
        BlastFogClient.FogRange range =
            UltrasplosiveClient.onRenderFog(camera, camera.getFluidInCamera(), RenderSystem.getShaderFogEnd());
        if (range != null) {
            RenderSystem.setShaderFogStart(range.near());
            RenderSystem.setShaderFogEnd(range.far());
            RenderSystem.setShaderFogShape(FogShape.SPHERE);
        }
    }
}
