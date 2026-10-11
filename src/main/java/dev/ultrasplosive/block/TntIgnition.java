package dev.ultrasplosive.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/** TNT going off next to a nuke sets it off at once, no countdown. */
public final class TntIgnition {
    private TntIgnition() {
    }

    public static void onDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Entity source = event.getExplosion().getDirectSourceEntity();
        if (!(source instanceof PrimedTnt) && !(source instanceof MinecartTNT)) {
            return;
        }

        Vec3 center = event.getExplosion().center();
        double reach = event.getExplosion().radius() + 1.0;
        BlockPos min = BlockPos.containing(center.x - reach, center.y - reach, center.z - reach);
        BlockPos max = BlockPos.containing(center.x + reach, center.y + reach, center.z + reach);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (!level.isLoaded(pos) || pos.getCenter().distanceToSqr(center) > reach * reach) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof NukeBlock nuke) {
                nuke.detonateNow(level, pos.immutable(), state);
            }
        }
    }
}
