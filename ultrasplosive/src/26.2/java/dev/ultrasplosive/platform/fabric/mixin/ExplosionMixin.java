package dev.ultrasplosive.platform.fabric.mixin;

import dev.ultrasplosive.Ultrasplosive;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fabric API has no explosion event: tells the mod as an explosion goes off, before it breaks anything. */
@Mixin(ServerExplosion.class)
abstract class ExplosionMixin {
    @Shadow
    @Final
    private ServerLevel level;

    @Inject(method = "explode", at = @At("HEAD"))
    private void ultrasplosive$onDetonate(CallbackInfoReturnable<Integer> cir) {
        Ultrasplosive.onExplosionDetonate(level, (ServerExplosion) (Object) this);
    }
}
