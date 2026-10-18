package dev.ultrasplosive.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** TNT going off next to a nuke sets it off at once, no countdown. */
public final class TntIgnition {
    private TntIgnition() {
    }

    /** Called once an explosion has worked out what it hits, before it breaks anything. */
    public static void onDetonate(ServerLevel level, Explosion explosion) {
        Entity source = explosion.getDirectSourceEntity();
        if (!(source instanceof PrimedTnt) && !(source instanceof MinecartTNT)) {
            return;
        }

        Vec3 center = explosion.center();
        double reach = explosion.radius() + 1.0;
        BlockPos min = BlockPos.containing(center.x - reach, center.y - reach, center.z - reach);
        BlockPos max = BlockPos.containing(center.x + reach, center.y + reach, center.z + reach);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (!level.isLoaded(pos) || Vec3.atCenterOf(pos).distanceToSqr(center) > reach * reach) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof NukeBlock nuke) {
                nuke.detonateNow(level, pos.immutable(), state);
            }
        }
    }
}
