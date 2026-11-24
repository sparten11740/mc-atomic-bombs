package dev.atomicbombs.compat.supplementaries;

import dev.atomicbombs.entity.FlyingNuke;
import dev.atomicbombs.registry.ModBlocks;
import dev.atomicbombs.registry.ModEntities;
import net.mehvahdjukaar.supplementaries.common.block.fire_behaviors.IFireItemBehaviorRegistry;
import net.mehvahdjukaar.supplementaries.common.block.fire_behaviors.SimpleProjectileBehavior;

/**
 * Lets the Supplementaries cannon fire a Fat Man (regular or creative, both at the regular yield) as a
 * {@link FlyingNuke}. Only loaded when Supplementaries is installed and asks for cannon behaviours, which it does
 * through an event on NeoForge and an entry point on Fabric (see each loader's SupplementariesHook): nothing else
 * names its types.
 */
public final class SupplementariesCompat {
    /** Supplementaries' mod id, to check whether it is installed. */
    public static final String MOD_ID = "supplementaries";
    /** Launch speed relative to the cannon's power; its own cannonball uses 0.9, a bomb is a little slower. */
    private static final float LAUNCH_SPEED = 0.8F;

    private SupplementariesCompat() {
    }

    /** Teaches the cannon to fire both Fat Man items; Supplementaries calls this through the loader's hook. */
    public static void registerFireBehaviors(IFireItemBehaviorRegistry registry) {
        // The behaviour aims and previews the arc by simulating the projectile, then fires a copy carrying the item.
        SimpleProjectileBehavior<FlyingNuke> behavior = new SimpleProjectileBehavior<>(ModEntities.FLYING_NUKE.get(), LAUNCH_SPEED);
        registry.registerCannonBehavior(ModBlocks.NUKE_ITEM.get(), behavior);
        registry.registerCannonBehavior(ModBlocks.CREATIVE_NUKE_ITEM.get(), behavior);
    }
}
