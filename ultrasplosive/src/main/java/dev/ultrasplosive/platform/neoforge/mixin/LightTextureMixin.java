package dev.ultrasplosive.platform.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ultrasplosive.client.BlastLightmap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lets the blast tint the lightmap in any dimension, after whatever the dimension's own effects (vanilla's or
 * another mod's) did to it, instead of replacing the overworld's effects to get the same hook.
 */
@Mixin(LightTexture.class)
abstract class LightTextureMixin {
    @WrapOperation(method = "updateLightTexture", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;adjustLightmapColors(Lnet/minecraft/client/multiplayer/ClientLevel;FFFFIILorg/joml/Vector3f;)V"))
    private void ultrasplosive$adjustForBlast(
        DimensionSpecialEffects effects, ClientLevel level, float partialTicks, float skyDarken, float blockLightRedFlicker,
        float skyLight, int pixelX, int pixelY, Vector3f colors, Operation<Void> original
    ) {
        original.call(effects, level, partialTicks, skyDarken, blockLightRedFlicker, skyLight, pixelX, pixelY, colors);
        BlastLightmap.adjust(pixelX, pixelY, colors);
    }
}
