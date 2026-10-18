package dev.ultrasplosive.platform.fabric.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.ultrasplosive.client.BlastLightmap;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets the blast tint the lightmap in any dimension. NeoForge has a hook for this per lightmap entry; here each
 * entry is adjusted just before gamma is applied to it. The locals are the entry's colour and its sky and block
 * light levels (the outer and inner loop), by slot, as the 1.21.1 method lays them out.
 */
@Mixin(LightTexture.class)
abstract class LightTextureMixin {
    @Inject(method = "updateLightTexture", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/Options;gamma()Lnet/minecraft/client/OptionInstance;"))
    private void ultrasplosive$adjustForBlast(float partialTicks, CallbackInfo ci,
        @Local(index = 12) Vector3f colors, @Local(index = 13) int skyLight, @Local(index = 14) int blockLight) {
        BlastLightmap.adjust(blockLight, skyLight, colors);
    }
}
