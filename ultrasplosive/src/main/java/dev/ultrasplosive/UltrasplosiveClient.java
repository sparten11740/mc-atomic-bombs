package dev.ultrasplosive;

import dev.ultrasplosive.block.CreativeNukeBlock;
import dev.ultrasplosive.block.SeekerBlock;
import dev.ultrasplosive.client.BlastEffectsClient;
import dev.ultrasplosive.client.BlastFogClient;
import dev.ultrasplosive.client.BlastGloomClient;
import dev.ultrasplosive.client.ClientParticles;
import dev.ultrasplosive.client.CreativeNukeClient;
import dev.ultrasplosive.client.DevAutoJoin;
import dev.ultrasplosive.client.FlyingNukeRenderer;
import dev.ultrasplosive.client.SeekerBombRenderer;
import dev.ultrasplosive.network.BlastEffectsPayload;
import dev.ultrasplosive.network.BlastFogPayload;
import dev.ultrasplosive.network.BlastGloomPayload;
import dev.ultrasplosive.network.ModNetwork;
import dev.ultrasplosive.registry.ModEntities;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector3f;

/**
 * The client half of the mod: everything that renders, plays sounds or opens screens. Like {@link Ultrasplosive},
 * the loader's client entry point calls {@link #init()} and forwards the client events below.
 */
public final class UltrasplosiveClient {
    /** Where entity renderers go; the loader's own registration method fits it. */
    public interface EntityRenderers {
        <E extends Entity> void register(EntityType<? extends E> type, EntityRendererProvider<E> provider);
    }

    private UltrasplosiveClient() {
    }

    public static void init() {
        CreativeNukeBlock.setPanelOpener(CreativeNukeClient::openPanel);
        SeekerBlock.setPanelOpener(CreativeNukeClient::openSeekerPanel);
        ModNetwork.setClientHandler(new ModNetwork.ClientHandler() {
            @Override
            public void blastEffects(BlastEffectsPayload payload) {
                BlastEffectsClient.receive(payload);
            }

            @Override
            public void blastFog(BlastFogPayload payload) {
                BlastFogClient.receive(payload);
            }

            @Override
            public void blastGloom(BlastGloomPayload payload) {
                BlastGloomClient.receive(payload);
            }
        });
    }

    public static void registerEntityRenderers(EntityRenderers renderers) {
        renderers.register(ModEntities.FLYING_NUKE.get(), FlyingNukeRenderer::new);
        renderers.register(ModEntities.SEEKER.get(), SeekerBombRenderer::new);
    }

    public static void registerParticleProviders(
        BiConsumer<SimpleParticleType, Function<SpriteSet, ParticleProvider<SimpleParticleType>>> providers) {
        ClientParticles.register(providers);
    }

    /** Models the loader has to bake although no block state uses them; read back with ClientPlatform.standaloneModel. */
    public static List<ResourceLocation> standaloneModels() {
        return FlyingNukeRenderer.MODELS;
    }

    /** At the end of each client tick. */
    public static void onClientTick() {
        BlastGloomClient.onClientTick();
    }

    /** After the rest of the HUD is drawn. */
    public static void onRenderGui(GuiGraphics graphics, DeltaTracker deltaTracker) {
        BlastEffectsClient.onRenderGui(graphics, deltaTracker);
    }

    /** Before a sound starts; returns the sound to play instead (usually the same one). */
    public static SoundInstance onPlaySound(SoundInstance sound) {
        return BlastEffectsClient.onPlaySound(sound);
    }

    public static BlastEffectsClient.CameraShake cameraShake(double partialTick) {
        return BlastEffectsClient.cameraShake(partialTick);
    }

    /** The fog distance this frame; null leaves the game's own fog alone. */
    public static BlastFogClient.FogRange onRenderFog(Camera camera, FogType type, float farPlaneDistance) {
        return BlastFogClient.onRenderFog(camera, type, farPlaneDistance);
    }

    /** Adjusts the fog colour this frame (red, green and blue in x, y and z): the dust first, then the gloom. */
    public static void onFogColor(Camera camera, Vector3f color) {
        BlastFogClient.onFogColor(camera, color);
        BlastGloomClient.onFogColor(camera, color);
    }

    public static void onScreenOpening(Screen screen) {
        DevAutoJoin.onScreenOpening(screen);
    }
}
