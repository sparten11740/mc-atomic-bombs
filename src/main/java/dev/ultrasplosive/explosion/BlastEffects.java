package dev.ultrasplosive.explosion;

import dev.ultrasplosive.network.BlastEffectsPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public final class BlastEffects {
    private static final double SHAKE_RADIUS = 120.0;
    private static final double FLASH_RADIUS = 96.0;
    private static final double LOOK_THRESHOLD = 0.7;

    private BlastEffects() {
    }

    public static void trigger(ServerLevel level, Vec3 center) {
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) {
                continue;
            }
            Vec3 from = player.getEyePosition();
            Vec3 towardBlast = center.subtract(from);
            double distance = towardBlast.length();
            if (distance >= SHAKE_RADIUS) {
                continue;
            }
            boolean flash = distance < FLASH_RADIUS
                && (distance < 1 || player.getLookAngle().dot(towardBlast.scale(1.0 / distance)) >= LOOK_THRESHOLD)
                && level.clip(new ClipContext(from, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                    .getType() == HitResult.Type.MISS;
            if (flash) {
                int blindTicks = Math.max(30, (int) (95 * (1 - distance / FLASH_RADIUS)));
                player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, blindTicks, 0, false, false));
            }
            PacketDistributor.sendToPlayer(player, new BlastEffectsPayload((float) (1 - distance / SHAKE_RADIUS), flash));
        }
    }
}
