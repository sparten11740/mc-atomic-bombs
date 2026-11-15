package dev.atomicbombs.mixin;

import dev.atomicbombs.client.BlastLightmap;
//? if >=26.1 {
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
//?} else {
/*import net.minecraft.client.renderer.LightTexture;
*///?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
//? if >=26.1 {
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//?} else {
/*import org.spongepowered.asm.mixin.injection.ModifyArg;
*///?}

/**
 * Lets the blast tint the lightmap in any dimension, once the game has worked out its own values for the frame: from
 * 26.1 in the render state they are gathered in, before that as LightTexture writes them out for the lightmap shader
 * (the ambient light first, then the sky's strength).
 */
//? if >=26.1 {
@Mixin(LightmapRenderStateExtractor.class)
//?} else {
/*@Mixin(LightTexture.class)
*///?}
abstract class LightmapMixin {
    //? if >=26.1 {
    @Inject(method = "extract", at = @At("TAIL"))
    private void atomicbombs$adjustForBlast(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
        // The values are only worked out again (and the lightmap redrawn) once per tick.
        if (state.needsUpdate) {
            BlastLightmap.adjust(state);
        }
    }
    //?} else {
    /*// The game only works the values out again (and redraws the lightmap) once per tick.
    @ModifyArg(method = "updateLightTexture", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/buffers/Std140Builder;putFloat(F)Lcom/mojang/blaze3d/buffers/Std140Builder;", ordinal = 0))
    private float atomicbombs$ambientLight(float ambientLight) {
        return BlastLightmap.ambientLight(ambientLight);
    }

    @ModifyArg(method = "updateLightTexture", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/buffers/Std140Builder;putFloat(F)Lcom/mojang/blaze3d/buffers/Std140Builder;", ordinal = 1))
    private float atomicbombs$skyFactor(float skyFactor) {
        return BlastLightmap.skyFactor(skyFactor);
    }
    *///?}
}
