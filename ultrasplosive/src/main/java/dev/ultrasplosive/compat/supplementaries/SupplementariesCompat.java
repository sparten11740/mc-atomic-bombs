package dev.ultrasplosive.compat.supplementaries;

import dev.ultrasplosive.registry.ModBlocks;
import dev.ultrasplosive.registry.ModEntities;
import net.mehvahdjukaar.supplementaries.api.platform.RegisterFireBehaviorsEvent;
import net.mehvahdjukaar.supplementaries.common.block.fire_behaviors.SimpleProjectileBehavior;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Lets the Supplementaries cannon fire a Fat Man (regular or creative, both at the regular yield) as a
 * {@link FlyingNuke}. Only loaded when Supplementaries is installed: nothing outside this class names its types.
 */
public final class SupplementariesCompat {
    public static final String MOD_ID = "supplementaries";
    /** Launch speed relative to the cannon's power; its own cannonball uses 0.9, a bomb is a little slower. */
    private static final float LAUNCH_SPEED = 0.8F;

    private SupplementariesCompat() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SupplementariesCompat::onRegisterFireBehaviors);
    }

    private static void onRegisterFireBehaviors(RegisterFireBehaviorsEvent event) {
        // The behaviour aims and previews the arc by simulating the projectile, then fires a copy carrying the item.
        SimpleProjectileBehavior<FlyingNuke> behavior = new SimpleProjectileBehavior<>(ModEntities.FLYING_NUKE.get(), LAUNCH_SPEED);
        event.registerCannonBehavior(ModBlocks.NUKE_ITEM.get(), behavior);
        event.registerCannonBehavior(ModBlocks.CREATIVE_NUKE_ITEM.get(), behavior);
    }
}
