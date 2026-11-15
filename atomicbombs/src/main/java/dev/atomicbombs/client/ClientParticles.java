package dev.atomicbombs.client;

import dev.atomicbombs.registry.ModParticles;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;

/** Particle renderers for the mod's particle types; the loader's client entry point hands them to the game. */
public final class ClientParticles {
    private ClientParticles() {
    }

    public static void register(BiConsumer<SimpleParticleType, Function<SpriteSet, ParticleProvider<SimpleParticleType>>> providers) {
        providers.accept(ModParticles.NUKE_SMOKE.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.SMOKE));
        providers.accept(ModParticles.NUKE_FIRE.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.FIRE));
        providers.accept(ModParticles.NUKE_SMOKE_BIG.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.SMOKE, 2.0F));
        providers.accept(ModParticles.NUKE_SMOKE_HUGE.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.SMOKE, 4.0F));
        providers.accept(ModParticles.NUKE_FIRE_BIG.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.FIRE, 2.0F));
        providers.accept(ModParticles.NUKE_FIRE_HUGE.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.FIRE, 4.0F));
        providers.accept(ModParticles.NUKE_WAVE.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.WAVE));
        providers.accept(ModParticles.NUKE_WILSON.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.WILSON));
        providers.accept(ModParticles.NUKE_STEAM.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.STEAM));
        providers.accept(ModParticles.NUKE_EMBER.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.EMBER));
        providers.accept(ModParticles.NUKE_FIREBALL.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.FIREBALL));
        providers.accept(ModParticles.NUKE_FLAME.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.FLAME));
        providers.accept(ModParticles.NUKE_FLARE.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.FLAME, 4.5F));
        providers.accept(ModParticles.HULL_SHARD.get(), ShrapnelParticle.Provider::new);
    }
}
