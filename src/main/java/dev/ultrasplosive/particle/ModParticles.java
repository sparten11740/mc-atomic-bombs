package dev.ultrasplosive.particle;

import dev.ultrasplosive.Ultrasplosive;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModParticles {
    private static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, Ultrasplosive.MOD_ID);

    /** Large, long-lived gray puff; the body of the mushroom cloud. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> NUKE_SMOKE = PARTICLES.register(
        "nuke_smoke",
        () -> new SimpleParticleType(false)
    );
    /** Same puff, but starts white-hot and cools to soot; used for the fireball and the glowing stem base. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> NUKE_FIRE = PARTICLES.register(
        "nuke_fire",
        () -> new SimpleParticleType(false)
    );
    /** Short-lived pale dust puff; the blast wave racing outward along the ground. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> NUKE_WAVE = PARTICLES.register(
        "nuke_wave",
        () -> new SimpleParticleType(false)
    );

    /** White condensation puff for the Wilson cloud dome around the fireball. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> NUKE_WILSON = PARTICLES.register(
        "nuke_wilson",
        () -> new SimpleParticleType(false)
    );

    /** Steam and spray for blasts on or under water. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> NUKE_STEAM = PARTICLES.register(
        "nuke_steam",
        () -> new SimpleParticleType(false)
    );

    /** Glowing embers drifting up from the crater floor. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> NUKE_EMBER = PARTICLES.register(
        "nuke_ember",
        () -> new SimpleParticleType(false)
    );

    /** Black rain under the cloud. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> NUKE_RAIN = PARTICLES.register(
        "nuke_rain",
        () -> new SimpleParticleType(false)
    );

    private ModParticles() {
    }

    public static void register(IEventBus modEventBus) {
        PARTICLES.register(modEventBus);
    }
}
