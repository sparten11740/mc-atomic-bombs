package dev.atomicbombs.platform.fabric.mixin;

import dev.atomicbombs.AtomicBombsClient;
import dev.atomicbombs.client.BlastEffectsClient;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
//? if <26.1 {
/*import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
*///?}
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The blast's camera shake. NeoForge has an event for the camera's angles; here the angles are turned once the
 * camera has lined up with its entity for the frame, before the view and the culling are worked out from them (up to
 * 1.21.11 at the end of the camera's setup, which the game builds the view from right after).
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

    //? if >=26.1 {
    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void atomicbombs$shake(float partialTick, CallbackInfo ci) {
    //?} else {
    /*@Inject(method = "setup", at = @At("TAIL"))
    private void atomicbombs$shake(Level level, Entity entity, boolean detached, boolean mirrored, float partialTick, CallbackInfo ci) {
    *///?}
        BlastEffectsClient.CameraShake shake = AtomicBombsClient.cameraShake(partialTick);
        if (shake.yaw() == 0 && shake.pitch() == 0 && shake.roll() == 0) {
            return;
        }
        setRotation(yRot + shake.yaw(), xRot + shake.pitch());
        rotation.rotateZ(shake.roll() * Mth.DEG_TO_RAD);
    }
}
