package dev.atomicbombs;

import com.mojang.logging.LogUtils;
import dev.atomicbombs.block.SundialBlock;
import dev.atomicbombs.client.BlastEffectsClient;
import dev.atomicbombs.client.BlastFogClient;
import dev.atomicbombs.client.FogRange;
import dev.atomicbombs.client.BlastGloomClient;
import dev.atomicbombs.client.ClientLevels;
import dev.atomicbombs.client.ClientParticles;
import dev.atomicbombs.client.DevAutoJoin;
import dev.atomicbombs.client.FireballClient;
import dev.atomicbombs.client.FlyingNukeRenderer;
import dev.atomicbombs.client.NuclearWinterClient;
import dev.atomicbombs.client.Panels;
import dev.atomicbombs.client.SeekerBombRenderer;
import dev.atomicbombs.client.ShockFrontClient;
import dev.atomicbombs.client.SirenClient;
import dev.atomicbombs.client.SkyPlumeClient;
import dev.atomicbombs.client.SundialCountdownClient;
import dev.atomicbombs.client.SundialModels;
import dev.atomicbombs.client.SundialQuakeClient;
import dev.atomicbombs.client.SundialRenderer;
import dev.atomicbombs.client.compat.BlockpilotCommands;
import dev.atomicbombs.network.BlastEffectsPayload;
import dev.atomicbombs.network.BlastFogPayload;
import dev.atomicbombs.network.BlastGloomPayload;
import dev.atomicbombs.network.ModNetwork;
import dev.atomicbombs.network.NuclearWinterPayload;
import dev.atomicbombs.network.ShockFrontPayload;
import dev.atomicbombs.network.SirenPayload;
import dev.atomicbombs.network.SkyPlumePayload;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.registry.ModBlockEntities;
import dev.atomicbombs.registry.ModEntities;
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
//? if <26.4
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
//? if >=26.4 {
/*import dev.atomicbombs.block.SundialBlockEntity;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
*///?}
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector3f;
//? if >=1.21.6 && <26.1
/*import org.joml.Vector4f;*/
import org.slf4j.Logger;

/**
 * The client half of the mod: everything that renders, plays sounds or opens screens. Like {@link AtomicBombs},
 * the loader's client entry point calls {@link #init()} and forwards the client events below.
 */
public final class AtomicBombsClient {
    /** Where entity renderers go: the loader's own registration or, from 26.4, {@code registerEntityRenderer}. */
    public interface EntityRenderers {
        <E extends Entity> void register(EntityType<? extends E> type, EntityRendererProvider<E> provider);
    }

    private static final Logger LOGGER = LogUtils.getLogger();
    //? if >=1.21.6 && <26.1 {
    /*// This frame's fog colour once adjusted, which the sky meets at the horizon: the game keeps none to read back
    // until 26.1 puts it in the frame's render state.
    private static final Vector4f FOG_COLOR = new Vector4f(0.0F, 0.0F, 0.0F, 1.0F);
    *///?}

    private AtomicBombsClient() {
    }

    public static void init() {
        Panels.install();
        SundialBlock.setClientTicker(SundialCountdownClient::onSundialTick);
        ModNetwork.onClient(BlastEffectsPayload.TYPE, BlastEffectsClient::receive);
        ModNetwork.onClient(BlastEffectsPayload.TYPE, SundialQuakeClient::receive);
        ModNetwork.onClient(BlastFogPayload.TYPE, BlastFogClient::receive);
        ModNetwork.onClient(BlastGloomPayload.TYPE, BlastGloomClient::receive);
        ModNetwork.onClient(NuclearWinterPayload.TYPE, NuclearWinterClient::receive);
        ModNetwork.onClient(SkyPlumePayload.TYPE, SkyPlumeClient::receive);
        ModNetwork.onClient(SkyPlumePayload.TYPE, FireballClient::receive);
        ModNetwork.onClient(ShockFrontPayload.TYPE, ShockFrontClient::receive);
        ModNetwork.onClient(SirenPayload.TYPE, SirenClient::receive);
        // Everything that belongs to one level lets go of it as the player leaves.
        ClientLevels.onChange(BlastEffectsClient::forget);
        ClientLevels.onChange(BlastFogClient::forget);
        ClientLevels.onChange(BlastGloomClient::forget);
        ClientLevels.onChange(FireballClient::forget);
        ClientLevels.onChange(NuclearWinterClient::forget);
        ClientLevels.onChange(ShockFrontClient::forget);
        ClientLevels.onChange(SirenClient::forget);
        ClientLevels.onChange(SkyPlumeClient::forget);
        ClientLevels.onChange(SundialCountdownClient::forget);
        if (Platform.isModLoaded(BlockpilotCommands.MOD_ID)) {
            registerBlockpilotCommands();
        }
    }

    /** An optional extra: a Blockpilot whose API has moved on loses the commands, and the game carries on without them. */
    private static void registerBlockpilotCommands() {
        try {
            BlockpilotCommands.register();
        } catch (LinkageError | RuntimeException e) {
            LOGGER.warn("Could not add the Atomic Bombs commands to this version of Blockpilot", e);
        }
    }

    public static void registerEntityRenderers(EntityRenderers renderers) {
        renderers.register(ModEntities.FLYING_NUKE.get(), FlyingNukeRenderer::new);
        renderers.register(ModEntities.SEEKER.get(), SeekerBombRenderer::new);
    }

    //? if >=26.4 {
    /*/^* Puts an entity's renderer in the game's registry of them, under the entity type's id. *^/
    public static <E extends Entity> void registerEntityRenderer(EntityType<? extends E> type,
        EntityRendererProvider<E> provider) {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, BuiltInRegistries.ENTITY_TYPE.getKey(type),
            provider);
    }

    *///?}
    /**
     * Hands the block entity renderers to the game; the loader calls this once the block entity types exist. Both
     * loaders' own registration only passes them on to the vanilla registry.
     */
    public static void registerBlockEntityRenderers() {
        //? if >=26.4 {
        /*BlockEntityRendererProvider<SundialBlockEntity, SundialRenderer.State> sundial = SundialRenderer::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,
            BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(ModBlockEntities.SUNDIAL.get()), sundial);
        *///?} else {
        BlockEntityRenderers.register(ModBlockEntities.SUNDIAL.get(), SundialRenderer::new);
        //?}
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
        ClientLevels.current();
        BlastEffectsClient.onClientTick();
        BlastGloomClient.onClientTick();
        NuclearWinterClient.onClientTick();
        ShockFrontClient.onClientTick();
        FireballClient.onClientTick();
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

    /**
     * The fog distance this frame, the nearest of the fire round the player, the dust and the winter haze; null leaves
     * the game's own fog alone.
     */
    public static FogRange onRenderFog(Camera camera, FogType type, float farPlaneDistance) {
        FogRange fire = FireballClient.onRenderFog(camera, type, farPlaneDistance);
        FogRange dust = BlastFogClient.onRenderFog(camera, type, farPlaneDistance);
        FogRange nearest = fire != null && (dust == null || fire.far() < dust.far()) ? fire : dust;
        float haze = NuclearWinterClient.hazeFar(camera, type, farPlaneDistance);
        if (haze <= 0 || nearest != null && nearest.far() <= haze) {
            return nearest;
        }
        // The haze starts close in once the winter has set in; a light one starts near its far edge, as the game's does.
        return new FogRange(haze * Mth.lerp(NuclearWinterClient.hazeDepth(), 0.9F, 0.2F), haze);
    }

    /**
     * Adjusts the fog colour this frame (red, green and blue in x, y and z): the dust first, then the gloom, the winter,
     * the fire on the horizon, and last the fire round the player, which drowns out the rest.
     */
    public static void onFogColor(Camera camera, Vector3f color) {
        // Under water or lava the game's own fog colour stands.
        if (camera.getFluidInCamera() != FogType.NONE) {
            return;
        }
        BlastFogClient.onFogColor(camera, color);
        BlastGloomClient.onFogColor(camera, color);
        NuclearWinterClient.onFogColor(camera, color);
        SkyPlumeClient.onFogColor(camera, color);
        FireballClient.onFogColor(camera, color);
        //? if >=1.21.6 && <26.1
        /*FOG_COLOR.set(color.x(), color.y(), color.z(), 1.0F);*/
    }

    //? if >=1.21.6 && <26.1 {
    /*public static Vector4f fogColor() {
        return FOG_COLOR;
    }
    *///?}

    public static void onScreenOpening(Screen screen) {
        DevAutoJoin.onScreenOpening(screen);
    }
}
