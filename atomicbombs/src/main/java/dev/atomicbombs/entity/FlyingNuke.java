package dev.atomicbombs.entity;

import dev.atomicbombs.detonation.NukeDetonation;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.registry.ModBlocks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A Fat Man in flight, as fired from a Supplementaries cannon (drawn by FlyingNukeRenderer as the bomb itself). It
 * goes off as a full detonation wherever it first hits a block or an entity. The class does not touch
 * Supplementaries; only {@link SupplementariesCompat} does, so it is safe to register whether or not that mod is
 * installed.
 */
public class FlyingNuke extends ThrowableItemProjectile {
    /** A bomb falls faster than a snowball (0.03), which keeps the cannon's arcs believable. */
    private static final double GRAVITY = 0.05;

    /** The entity as the game creates it, the cannon included. */
    public FlyingNuke(EntityType<? extends FlyingNuke> type, Level level) {
        super(type, level);
    }

    @Override
    protected Item getDefaultItem() {
        return ModBlocks.NUKE_ITEM.get();
    }

    @Override
    protected double getDefaultGravity() {
        return GRAVITY;
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        // Supplementaries ticks a throwaway copy in a fake level to work out the arc; only the real one may go off.
        if (!(level() instanceof ServerLevel level) || level.getEntity(getUUID()) != this) {
            return;
        }
        Vec3 at = result.getLocation();
        discard();
        NukeDetonation.detonate(level, at, NukeSettings.DEFAULT);
    }
}
