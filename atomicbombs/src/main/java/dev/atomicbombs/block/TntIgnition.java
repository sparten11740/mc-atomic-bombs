package dev.atomicbombs.block;

import dev.atomicbombs.detonation.SympatheticDetonation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.Explosion;

/** TNT going off next to a bomb sets it off at once, no countdown. */
public final class TntIgnition {
    private TntIgnition() {
    }

    /** Called as an explosion goes off, before it breaks any blocks. */
    public static void onDetonate(ServerLevel level, Explosion explosion) {
        Entity source = explosion.getDirectSourceEntity();
        if (!(source instanceof PrimedTnt) && !(source instanceof MinecartTNT)) {
            return;
        }
        SympatheticDetonation.trigger(level, explosion.center(), explosion.radius() + 1.0);
    }
}
