package dev.atomicbombs.registry;

import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import dev.atomicbombs.radiation.RadiationEffect;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;

/** The mod's mob effects. */
public final class ModEffects {
    /** Radiation sickness, what a fallout dose does to a player; see RadiationEffect. */
    public static final Registered<MobEffect, RadiationEffect> RADIATION =
        Platform.register(Registries.MOB_EFFECT, "radiation", RadiationEffect::new);

    private ModEffects() {
    }

    /** Loading the class registers everything above; the entry point calls this to make sure it is loaded. */
    public static void register() {
    }
}
