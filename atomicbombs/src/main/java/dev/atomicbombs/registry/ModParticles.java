package dev.atomicbombs.registry;

import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;

/** The mod's particle types: the mushroom cloud's puffs, the blast's dust, steam and embers, and Sundial's fire. */
public final class ModParticles {
    /** Large, long-lived gray puff; the body of the mushroom cloud. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_SMOKE = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_smoke",
        ModParticles::simple
    );
    /** Same puff, but starts white-hot and cools to soot; used for the fireball and the glowing stem base. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_FIRE = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_fire",
        ModParticles::simple
    );
    /** The smoke puff of a larger cloud: the same number of puffs has to cover a much larger one. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_SMOKE_BIG = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_smoke_big",
        ModParticles::simple
    );
    /** The smoke puff for the largest clouds. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_SMOKE_HUGE = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_smoke_huge",
        ModParticles::simple
    );
    /** The fire puff for larger clouds. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_FIRE_BIG = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_fire_big",
        ModParticles::simple
    );
    /** The fire puff for the largest clouds. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_FIRE_HUGE = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_fire_huge",
        ModParticles::simple
    );
    /** Short-lived pale dust puff; the blast wave racing outward along the ground. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_WAVE = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_wave",
        ModParticles::simple
    );

    /** White condensation puff for the Wilson cloud dome around the fireball. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_WILSON = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_wilson",
        ModParticles::simple
    );

    /** Steam and spray for blasts on or under water. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_STEAM = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_steam",
        ModParticles::simple
    );

    /** Glowing embers drifting up from the crater floor. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_EMBER = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_ember",
        ModParticles::simple
    );
    /** Gnomon's fireball boiling out of Sundial's hull. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_FIREBALL = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_fireball",
        ModParticles::simple
    );
    /** A lick of flame streaming past a player caught inside a blast's fireball. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_FLAME = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_flame",
        ModParticles::simple
    );
    /** The same flame, larger: the white heat flaring at the heart of Gnomon's fireball on every beat. */
    public static final Registered<ParticleType<?>, SimpleParticleType> NUKE_FLARE = Platform.register(
        Registries.PARTICLE_TYPE,
        "nuke_flare",
        ModParticles::simple
    );
    /** A shard of Sundial's hull, flung out glowing as Gnomon goes off inside it. */
    public static final Registered<ParticleType<?>, SimpleParticleType> HULL_SHARD = Platform.register(
        Registries.PARTICLE_TYPE,
        "hull_shard",
        ModParticles::simple
    );

    private ModParticles() {
    }

    /**
     * A plain particle type that honours the particles setting. Its constructor is protected in vanilla (NeoForge opens
     * it up, Fabric does not), so each type is an anonymous subclass.
     */
    private static SimpleParticleType simple() {
        return new SimpleParticleType(false) {
        };
    }

    /** Loading the class registers everything above; the entry point calls this to make sure it is loaded. */
    public static void register() {
    }
}
