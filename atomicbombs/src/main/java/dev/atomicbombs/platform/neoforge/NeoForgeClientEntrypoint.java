package dev.atomicbombs.platform.neoforge;

import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.AtomicBombsClient;
import dev.atomicbombs.client.BlastEffectsClient;
import dev.atomicbombs.client.FogRange;
import dev.atomicbombs.platform.ClientPlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;
//? if >=26.4 {
/*import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.particle.ParticleResources;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
*///?} else {
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
//?}
//? if >=1.21.5 {
/*import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;
*///?} else {
import com.mojang.blaze3d.shaders.FogShape;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
//?}
//? if >=1.21.9 {
/*import net.neoforged.neoforge.client.network.ClientPacketDistributor;
*///?} else {
import net.neoforged.neoforge.network.PacketDistributor;
//?}

/** The client half on NeoForge: forwards NeoForge's client events to {@link AtomicBombsClient}. */
@Mod(value = AtomicBombs.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeClientEntrypoint {
    //? if >=1.21.5
    /*private static final Map<ResourceLocation, StandaloneModelKey<BlockStateModel>> STANDALONE_MODELS = new HashMap<>();*/

    public NeoForgeClientEntrypoint(IEventBus modEventBus) {
        ClientPlatform.install(new ClientPlatform.Services() {
            @Override
            public void sendToServer(CustomPacketPayload payload) {
                //? if >=1.21.9 {
                /*ClientPacketDistributor.sendToServer(payload);
                *///?} else {
                PacketDistributor.sendToServer(payload);
                //?}
            }

            @Override
            //? if >=1.21.5 {
            /*public BlockStateModel standaloneModel(ResourceLocation id) {
                StandaloneModelKey<BlockStateModel> key = STANDALONE_MODELS.get(id);
                return key != null ? Minecraft.getInstance().getModelManager().getStandaloneModel(key) : null;
            }
            *///?} else {
            public BakedModel standaloneModel(ResourceLocation id) {
                return Minecraft.getInstance().getModelManager().getModel(ModelResourceLocation.standalone(id));
            }
            //?}
        });
        AtomicBombsClient.init();

        //? if >=26.4 {
        /*// 26.4 keeps these in registries of the client's own, filled once the types they are for exist.
        modEventBus.addListener(RegisterEvent.class, event -> {
            event.register(ClientRegistries.PARTICLE_PROVIDER, registry -> AtomicBombsClient.registerParticleProviders(
                (type, provider) -> registry.register(BuiltInRegistries.PARTICLE_TYPE.getKey(type),
                    ParticleResources.instantiateSpriteParticleRegistration(type, provider::apply))));
            event.register(ClientRegistries.ENTITY_RENDERER,
                registry -> AtomicBombsClient.registerEntityRenderers(AtomicBombsClient::registerEntityRenderer));
            event.register(ClientRegistries.BLOCK_ENTITY_RENDERER,
                registry -> AtomicBombsClient.registerBlockEntityRenderers());
        });
        *///?} else {
        modEventBus.addListener(RegisterParticleProvidersEvent.class,
            event -> AtomicBombsClient.registerParticleProviders((type, provider) -> event.registerSpriteSet(type, provider::apply)));
        modEventBus.addListener(EntityRenderersEvent.RegisterRenderers.class, event -> {
            AtomicBombsClient.registerEntityRenderers(event::registerEntityRenderer);
            AtomicBombsClient.registerBlockEntityRenderers();
        });
        //?}
        //? if >=1.21.5 {
        /*modEventBus.addListener(ModelEvent.RegisterStandalone.class, event -> {
            for (ResourceLocation id : AtomicBombsClient.standaloneModels()) {
                StandaloneModelKey<BlockStateModel> key = new StandaloneModelKey<>(id::toString);
                STANDALONE_MODELS.put(id, key);
                event.register(key, SimpleUnbakedStandaloneModel.blockStateModel(id));
            }
        });
        *///?} else {
        modEventBus.addListener(ModelEvent.RegisterAdditional.class, event -> {
            for (ResourceLocation id : AtomicBombsClient.standaloneModels()) {
                event.register(ModelResourceLocation.standalone(id));
            }
        });
        //?}

        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> AtomicBombsClient.onClientTick());
        NeoForge.EVENT_BUS.addListener(RenderGuiEvent.Post.class,
            event -> AtomicBombsClient.onRenderGui(event.getGuiGraphics(), event.getPartialTick()));
        NeoForge.EVENT_BUS.addListener(PlaySoundEvent.class, event -> {
            if (event.getSound() != null) {
                event.setSound(AtomicBombsClient.onPlaySound(event.getSound()));
            }
        });
        NeoForge.EVENT_BUS.addListener(ViewportEvent.ComputeCameraAngles.class, event -> {
            BlastEffectsClient.CameraShake shake = AtomicBombsClient.cameraShake(event.getPartialTick());
            event.setYaw(event.getYaw() + shake.yaw());
            event.setPitch(event.getPitch() + shake.pitch());
            event.setRoll(event.getRoll() + shake.roll());
        });
        NeoForge.EVENT_BUS.addListener(ViewportEvent.RenderFog.class, event -> {
            FogRange range = AtomicBombsClient.onRenderFog(
                event.getCamera(), event.getCamera().getFluidInCamera(), event.getFarPlaneDistance());
            if (range != null) {
                //? if >=1.21.6 {
                /*range.applyTo(event.getFogData());
                *///?} else {
                event.setNearPlaneDistance(range.near());
                event.setFarPlaneDistance(range.far());
                event.setFogShape(FogShape.SPHERE);
                event.setCanceled(true);
                //?}
            }
        });
        NeoForge.EVENT_BUS.addListener(ViewportEvent.ComputeFogColor.class, event -> {
            Vector3f color = new Vector3f(event.getRed(), event.getGreen(), event.getBlue());
            AtomicBombsClient.onFogColor(event.getCamera(), color);
            event.setRed(color.x());
            event.setGreen(color.y());
            event.setBlue(color.z());
        });
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Opening.class, event -> AtomicBombsClient.onScreenOpening(event.getNewScreen()));
    }
}
