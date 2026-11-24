package dev.atomicbombs.client;

import dev.atomicbombs.registry.ModParticles;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.phys.Vec3;

/**
 * Particle renderers for the mod's particle types, which the loader's client entry point hands to the game, and the
 * particles the client scatters round the camera itself.
 */
public final class ClientParticles {
    private ClientParticles() {
    }

    /** Hands each particle type's renderer to the loader, which registers them with the game. */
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

    /**
     * Ash drifting down round the camera: scattered over a square `spread` across, from `above` to `above + depth` over
     * the camera, and only out of open sky, so none falls under a roof or into a cave. Some of it white, if asked.
     */
    public static void fallingAsh(ClientLevel level, Vec3 camera, int count, double spread, double above, double depth, boolean white) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < count; i++) {
            double x = camera.x + (level.getRandom().nextDouble() - 0.5) * spread;
            double z = camera.z + (level.getRandom().nextDouble() - 0.5) * spread;
            double y = camera.y + above + level.getRandom().nextDouble() * depth;
            if (level.canSeeSky(pos.set(x, y, z))) {
                level.addParticle(white && level.getRandom().nextBoolean() ? ParticleTypes.WHITE_ASH : ParticleTypes.ASH, x, y, z, 0, 0, 0);
            }
        }
    }
}
