package dev.atomicbombs.platform.fabric.mixin;

//? if <26.1
/*import com.llamalad7.mixinextras.sugar.Local;*/
import dev.atomicbombs.AtomicBombsClient;
import dev.atomicbombs.client.FogRange;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
//? if >=26.1
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The dust fog and the fog colour, where NeoForge fires its fog events: once the game has worked out its own. Up to
 * 1.21.11 the fog is written out for the shaders within setupFog, so it is changed just before that.
 */
@Mixin(FogRenderer.class)
abstract class FogRendererMixin {
    //? if >=26.1 {
    @Inject(method = "computeFogColor", at = @At("TAIL"))
    private void atomicbombs$fogColor(
        Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorldAmount, Vector4f color, CallbackInfo ci
    ) {
        atomicbombs$adjustColor(camera, color);
    }

    @Inject(method = "setupFog", at = @At("RETURN"))
    private void atomicbombs$fog(
        Camera camera, int renderDistance, DeltaTracker deltaTracker, float darkenWorldAmount, ClientLevel level,
        //? if >=26.4
        /*boolean bossFog,*/
        CallbackInfoReturnable<FogData> cir
    ) {
        atomicbombs$adjustFog(camera, cir.getReturnValue());
    }
    //?} else {
    /*@Inject(method = "computeFogColor", at = @At("RETURN"))
    private void atomicbombs$fogColor(
        Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorldAmount, CallbackInfoReturnable<Vector4f> cir
    ) {
        atomicbombs$adjustColor(camera, cir.getReturnValue());
    }

    @Inject(method = "setupFog", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/systems/RenderSystem;getDevice()Lcom/mojang/blaze3d/systems/GpuDevice;"))
    private void atomicbombs$fog(
        Camera camera, int renderDistance, DeltaTracker deltaTracker, float darkenWorldAmount, ClientLevel level,
        CallbackInfoReturnable<Vector4f> cir, @Local FogData fog
    ) {
        atomicbombs$adjustFog(camera, fog);
    }
    *///?}

    @Unique
    private static void atomicbombs$adjustColor(Camera camera, Vector4f color) {
        Vector3f rgb = new Vector3f(color.x(), color.y(), color.z());
        AtomicBombsClient.onFogColor(camera, rgb);
        color.set(rgb.x(), rgb.y(), rgb.z(), color.w());
    }

    @Unique
    private static void atomicbombs$adjustFog(Camera camera, FogData fog) {
        FogRange range = AtomicBombsClient.onRenderFog(camera, camera.getFluidInCamera(), fog.environmentalEnd);
        if (range != null) {
            range.applyTo(fog);
        }
    }
}
