package dev.ultrasplosive;

import com.mojang.logging.LogUtils;
import dev.ultrasplosive.block.CreativeNukeBlock;
import dev.ultrasplosive.block.SeekerBlock;
import dev.ultrasplosive.block.SundialBlock;
import dev.ultrasplosive.client.BlastEffectsClient;
import dev.ultrasplosive.client.BlastFogClient;
import dev.ultrasplosive.client.BlastGloomClient;
import dev.ultrasplosive.client.ClientParticles;
import dev.ultrasplosive.client.CreativeNukeClient;
import dev.ultrasplosive.client.DevAutoJoin;
import dev.ultrasplosive.client.FlyingNukeRenderer;
import dev.ultrasplosive.client.NuclearWinterClient;
import dev.ultrasplosive.client.SeekerBombRenderer;
import dev.ultrasplosive.client.SkyPlumeClient;
import dev.ultrasplosive.client.SundialCountdownClient;
import dev.ultrasplosive.client.SundialModels;
import dev.ultrasplosive.client.SundialRenderer;
import dev.ultrasplosive.compat.blockpilot.BlockpilotCommands;
import dev.ultrasplosive.network.BlastEffectsPayload;
import dev.ultrasplosive.network.BlastFogPayload;
import dev.ultrasplosive.network.BlastGloomPayload;
import dev.ultrasplosive.network.ModNetwork;
import dev.ultrasplosive.network.NuclearWinterPayload;
import dev.ultrasplosive.network.SundialPlumePayload;
import dev.ultrasplosive.platform.Platform;
import dev.ultrasplosive.registry.ModBlockEntities;
import dev.ultrasplosive.registry.ModEntities;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector3f;
import org.slf4j.Logger;

/**
 * The client half of the mod: everything that renders, plays sounds or opens screens. Like {@link Ultrasplosive},
 * the loader's client entry point calls {@link #init()} and forwards the client events below.
 */
public final class UltrasplosiveClient {
    /** Where entity renderers go; the loader's own registration method fits it. */
    public interface EntityRenderers {
        <E extends Entity> void register(EntityType<? extends E> type, EntityRendererProvider<E> provider);
    }

    private static final Logger LOGGER = LogUtils.getLogger();

    private UltrasplosiveClient() {
    }

    public static void init() {
        CreativeNukeBlock.setPanelOpener(CreativeNukeClient::openPanel);
        SeekerBlock.setPanelOpener(CreativeNukeClient::openSeekerPanel);
        SundialBlock.setPanelOpener(CreativeNukeClient::openSundialPanel);
        SundialBlock.setClientTicker(SundialCountdownClient::onSundialTick);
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

            @Override
            public void nuclearWinter(NuclearWinterPayload payload) {
                NuclearWinterClient.receive(payload);
            }

            @Override
            public void sundialPlume(SundialPlumePayload payload) {
                SkyPlumeClient.receive(payload);
            }
        });
        if (Platform.isModLoaded(BlockpilotCommands.MOD_ID)) {
            registerBlockpilotCommands();
        }
    }

    /** An optional extra: a Blockpilot whose API has moved on loses the commands, and the game carries on without them. */
    private static void registerBlockpilotCommands() {
        try {
            BlockpilotCommands.register();
        } catch (LinkageError | RuntimeException e) {
            LOGGER.warn("Could not add the Ultrasplosive commands to this version of Blockpilot", e);
        }
    }

    public static void registerEntityRenderers(EntityRenderers renderers) {
        renderers.register(ModEntities.FLYING_NUKE.get(), FlyingNukeRenderer::new);
        renderers.register(ModEntities.SEEKER.get(), SeekerBombRenderer::new);
    }

    /**
     * Hands the block entity renderers to the game; the loader calls this once the block entity types exist. Both
     * loaders' own registration only passes them on to the vanilla registry.
     */
    public static void registerBlockEntityRenderers() {
        BlockEntityRenderers.register(ModBlockEntities.SUNDIAL.get(), SundialRenderer::new);
    }

    public static void registerParticleProviders(
        BiConsumer<SimpleParticleType, Function<SpriteSet, ParticleProvider<SimpleParticleType>>> providers) {
        ClientParticles.register(providers);
    }

    /** Models the loader has to bake although no block state uses them; read back with ClientPlatform.standaloneModel. */
    public static List<ResourceLocation> standaloneModels() {
        return Stream.concat(FlyingNukeRenderer.MODELS.stream(), SundialModels.ALL.stream()).toList();
    }

    /** At the end of each client tick. */
    public static void onClientTick() {
        BlastGloomClient.onClientTick();
        NuclearWinterClient.onClientTick();
    }

    /** After the rest of the HUD is drawn. */
    public static void onRenderGui(GuiGraphics graphics, DeltaTracker deltaTracker) {
        BlastEffectsClient.onRenderGui(graphics, deltaTracker);
        NuclearWinterClient.onRenderGui(graphics);
    }

    /** Before a sound starts; returns the sound to play instead (usually the same one). */
    public static SoundInstance onPlaySound(SoundInstance sound) {
        return BlastEffectsClient.onPlaySound(SundialCountdownClient.onPlaySound(sound));
    }

    public static BlastEffectsClient.CameraShake cameraShake(double partialTick) {
        return BlastEffectsClient.cameraShake(partialTick);
    }

    /** The fog distance this frame, the nearer of the dust and the winter haze; null leaves the game's own fog alone. */
    public static BlastFogClient.FogRange onRenderFog(Camera camera, FogType type, float farPlaneDistance) {
        BlastFogClient.FogRange dust = BlastFogClient.onRenderFog(camera, type, farPlaneDistance);
        float haze = NuclearWinterClient.hazeFar(camera, type, farPlaneDistance);
        if (haze <= 0 || dust != null && dust.far() <= haze) {
            return dust;
        }
        // The haze starts close in once the winter has set in; a light one starts near its far edge, as the game's does.
        return new BlastFogClient.FogRange(haze * Mth.lerp(NuclearWinterClient.hazeDepth(), 0.9F, 0.2F), haze);
    }

    /**
     * Adjusts the fog colour this frame (red, green and blue in x, y and z): the dust first, then the gloom, the winter
     * and the fire on the horizon.
     */
    public static void onFogColor(Camera camera, Vector3f color) {
        BlastFogClient.onFogColor(camera, color);
        BlastGloomClient.onFogColor(camera, color);
        NuclearWinterClient.onFogColor(camera, color);
        SkyPlumeClient.onFogColor(camera, color);
    }

    public static void onScreenOpening(Screen screen) {
        DevAutoJoin.onScreenOpening(screen);
    }
}
