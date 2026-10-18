package dev.ultrasplosive.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ultrasplosive.client.NukeCloudParticle;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The game culls particles by their centre point, which suits specks; a cloud puff can be ten blocks across and
 * would vanish while most of it is still on screen, so those are culled by the box they fill.
 */
@Mixin(QuadParticleGroup.class)
abstract class QuadParticleGroupMixin {
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/culling/Frustum;pointInFrustum(DDD)Z"))
    private boolean ultrasplosive$cullPuffsBySize(
        Frustum frustum, double x, double y, double z, Operation<Boolean> original, @Local SingleQuadParticle particle
    ) {
        if (particle instanceof NukeCloudParticle puff) {
            return frustum.isVisible(puff.cullingBox());
        }
        return original.call(frustum, x, y, z);
    }
}
