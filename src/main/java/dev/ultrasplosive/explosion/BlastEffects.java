package dev.ultrasplosive.explosion;

import dev.ultrasplosive.network.BlastEffectsPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public final class BlastEffects {
    private static final double SHAKE_RADIUS = 160.0;
    private static final double FLASH_RADIUS = 120.0;
    private static final double LOOK_THRESHOLD = 0.7;

    private BlastEffects() {
    }

    public static void trigger(ServerLevel level, Vec3 center, NukeSettings settings) {
        double shakeRadius = settings.scale(SHAKE_RADIUS);
        double flashRadius = settings.scale(FLASH_RADIUS);
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) {
                continue;
            }
            Vec3 from = player.getEyePosition();
            Vec3 towardBlast = center.subtract(from);
            double distance = towardBlast.length();
            if (distance >= shakeRadius) {
                continue;
            }
            // The flash is purely a client-side wash that never fully covers the screen, so a player facing the
            // blast is dazzled but still sees the fireball and shockwave through it. Its strength falls off with
            // distance and it only triggers with a clear line of sight while looking roughly toward the blast.
            boolean facing = distance < flashRadius
                && (distance < 1 || player.getLookAngle().dot(towardBlast.scale(1.0 / distance)) >= LOOK_THRESHOLD)
                && level.clip(new ClipContext(from, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                    .getType() == HitResult.Type.MISS;
            float flash = facing ? (float) (1 - distance / flashRadius) : 0;
            PacketDistributor.sendToPlayer(player, new BlastEffectsPayload((float) (1 - distance / shakeRadius), flash));
        }
    }
}
