package dev.ultrasplosive.platform.neoforge;

import com.mojang.blaze3d.shaders.FogShape;
import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.UltrasplosiveClient;
import dev.ultrasplosive.client.BlastEffectsClient;
import dev.ultrasplosive.client.BlastFogClient;
import dev.ultrasplosive.platform.ClientPlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

/** The client half on NeoForge: forwards NeoForge's client events to {@link UltrasplosiveClient}. */
@Mod(value = Ultrasplosive.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeClientEntrypoint {
    public NeoForgeClientEntrypoint(IEventBus modEventBus) {
        ClientPlatform.install(new ClientPlatform.Services() {
            @Override
            public void sendToServer(CustomPacketPayload payload) {
                PacketDistributor.sendToServer(payload);
            }

            @Override
            public BakedModel standaloneModel(ResourceLocation id) {
                return Minecraft.getInstance().getModelManager().getModel(ModelResourceLocation.standalone(id));
            }
        });
        UltrasplosiveClient.init();

        modEventBus.addListener(RegisterParticleProvidersEvent.class,
            event -> UltrasplosiveClient.registerParticleProviders((type, provider) -> event.registerSpriteSet(type, provider::apply)));
        modEventBus.addListener(EntityRenderersEvent.RegisterRenderers.class,
            event -> UltrasplosiveClient.registerEntityRenderers(event::registerEntityRenderer));
        modEventBus.addListener(ModelEvent.RegisterAdditional.class, event -> {
            for (ResourceLocation id : UltrasplosiveClient.standaloneModels()) {
                event.register(ModelResourceLocation.standalone(id));
            }
        });

        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> UltrasplosiveClient.onClientTick());
        NeoForge.EVENT_BUS.addListener(RenderGuiEvent.Post.class,
            event -> UltrasplosiveClient.onRenderGui(event.getGuiGraphics(), event.getPartialTick()));
        NeoForge.EVENT_BUS.addListener(PlaySoundEvent.class, event -> {
            if (event.getSound() != null) {
                event.setSound(UltrasplosiveClient.onPlaySound(event.getSound()));
            }
        });
        NeoForge.EVENT_BUS.addListener(ViewportEvent.ComputeCameraAngles.class, event -> {
            BlastEffectsClient.CameraShake shake = UltrasplosiveClient.cameraShake(event.getPartialTick());
            event.setYaw(event.getYaw() + shake.yaw());
            event.setPitch(event.getPitch() + shake.pitch());
            event.setRoll(event.getRoll() + shake.roll());
        });
        NeoForge.EVENT_BUS.addListener(ViewportEvent.RenderFog.class, event -> {
            BlastFogClient.FogRange range =
                UltrasplosiveClient.onRenderFog(event.getCamera(), event.getType(), event.getFarPlaneDistance());
            if (range != null) {
                event.setNearPlaneDistance(range.near());
                event.setFarPlaneDistance(range.far());
                event.setFogShape(FogShape.SPHERE);
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(ViewportEvent.ComputeFogColor.class, event -> {
            Vector3f color = new Vector3f(event.getRed(), event.getGreen(), event.getBlue());
            UltrasplosiveClient.onFogColor(event.getCamera(), color);
            event.setRed(color.x());
            event.setGreen(color.y());
            event.setBlue(color.z());
        });
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Opening.class, event -> UltrasplosiveClient.onScreenOpening(event.getNewScreen()));
    }
}
