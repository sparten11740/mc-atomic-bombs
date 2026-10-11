package dev.ultrasplosive.client;

import dev.ultrasplosive.particle.ModParticles;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

/** Particle renderers for the mod's particle types; registered by UltrasplosiveClient. */
public final class ClientParticles {
    private ClientParticles() {
    }

    public static void onRegisterParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.NUKE_SMOKE.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.SMOKE));
        event.registerSpriteSet(ModParticles.NUKE_FIRE.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.FIRE));
        event.registerSpriteSet(ModParticles.NUKE_WAVE.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.WAVE));
        event.registerSpriteSet(ModParticles.NUKE_WILSON.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.WILSON));
        event.registerSpriteSet(ModParticles.NUKE_STEAM.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.STEAM));
        event.registerSpriteSet(ModParticles.NUKE_EMBER.get(), sprites -> new NukeCloudParticle.Provider(sprites, NukeCloudParticle.Kind.EMBER));
    }
}
