package dev.ultrasplosive.platform.fabric.mixin;

import dev.ultrasplosive.Ultrasplosive;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fabric API has no explosion event: tells the mod once an explosion has worked out what it hits, as NeoForge's does. */
@Mixin(Explosion.class)
abstract class ExplosionMixin {
    @Shadow
    @Final
    private Level level;

    @Inject(method = "explode", at = @At("TAIL"))
    private void ultrasplosive$onDetonate(CallbackInfo ci) {
        if (level instanceof ServerLevel serverLevel) {
            Ultrasplosive.onExplosionDetonate(serverLevel, (Explosion) (Object) this);
        }
    }
}
