package dev.ultrasplosive.registry;

import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.radiation.RadiationEffect;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEffects {
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, Ultrasplosive.MOD_ID);

    public static final DeferredHolder<MobEffect, RadiationEffect> RADIATION = EFFECTS.register("radiation", RadiationEffect::new);

    private ModEffects() {
    }

    public static void register(IEventBus modEventBus) {
        EFFECTS.register(modEventBus);
    }
}
