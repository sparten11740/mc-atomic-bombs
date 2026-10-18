package dev.ultrasplosive.platform.fabric.mixin;

import dev.ultrasplosive.UltrasplosiveClient;
import dev.ultrasplosive.client.BlastEffectsClient;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The blast's camera shake. NeoForge has an event for the camera's angles; here the angles are turned once the
 * camera is set up for the frame, and the game builds the view from the camera's rotation right after.
 */
@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow
    private float xRot;
    @Shadow
    private float yRot;
    @Shadow
    @Final
    private Quaternionf rotation;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "setup", at = @At("TAIL"))
    private void ultrasplosive$shake(
        BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick, CallbackInfo ci
    ) {
        BlastEffectsClient.CameraShake shake = UltrasplosiveClient.cameraShake(partialTick);
        if (shake.yaw() == 0 && shake.pitch() == 0 && shake.roll() == 0) {
            return;
        }
        setRotation(yRot + shake.yaw(), xRot + shake.pitch());
        rotation.rotateZ(shake.roll() * Mth.DEG_TO_RAD);
    }
}
