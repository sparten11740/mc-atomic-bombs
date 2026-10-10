package dev.ultrasplosive.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ExplosionEvent;

public final class TntIgnition {
    private TntIgnition() {
    }

    public static void onDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)
            || !(event.getExplosion().getDirectSourceEntity() instanceof PrimedTnt)) {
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
                nuke.ignite(level, pos, state);
            }
        }
    }
}
