package dev.ultrasplosive.platform.fabric;

import dev.ultrasplosive.compat.supplementaries.SupplementariesCompat;
import net.mehvahdjukaar.supplementaries.api.IFireItemBehaviorProvider;
import net.mehvahdjukaar.supplementaries.common.block.fire_behaviors.IFireItemBehaviorRegistry;
import net.minecraft.core.RegistryAccess;

/**
 * On Fabric, Supplementaries asks for cannon behaviours through its {@code supplementaries:register_fire_behaviors}
 * entry point, which fabric.mod.json lists this under. Only loaded when Supplementaries calls it.
 */
public final class SupplementariesHook implements IFireItemBehaviorProvider {
    @Override
    public void register(RegistryAccess registryAccess, IFireItemBehaviorRegistry registry) {
        SupplementariesCompat.registerFireBehaviors(registry);
    }
}
