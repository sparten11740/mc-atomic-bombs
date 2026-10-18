package dev.ultrasplosive.platform.fabric;

import dev.ultrasplosive.UltrasplosiveClient;
import dev.ultrasplosive.platform.ClientPlatform;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * The client half on Fabric: forwards Fabric API's client events to {@link UltrasplosiveClient}. What Fabric API
 * has no event for (camera angles, fog, sounds, weather, the lightmap) is forwarded by the client mixins.
 */
public final class FabricClientEntrypoint implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlatform.install(new ClientPlatform.Services() {
            @Override
            public void sendToServer(CustomPacketPayload payload) {
                ClientPlayNetworking.send(payload);
            }

            @Override
            public BakedModel standaloneModel(ResourceLocation id) {
                return Minecraft.getInstance().getModelManager().getModel(id);
            }
        });
        UltrasplosiveClient.init();
        for (FabricEntrypoint.ClientReceiver<?> receiver : FabricEntrypoint.CLIENT_RECEIVERS) {
            registerReceiver(receiver);
        }

        UltrasplosiveClient.registerParticleProviders(
            (type, provider) -> ParticleFactoryRegistry.getInstance().register(type, provider::apply));
        UltrasplosiveClient.registerEntityRenderers(EntityRendererRegistry::register);
        ModelLoadingPlugin.register(context -> context.addModels(UltrasplosiveClient.standaloneModels()));

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> UltrasplosiveClient.onClientTick());
        HudRenderCallback.EVENT.register(UltrasplosiveClient::onRenderGui);
        ScreenEvents.BEFORE_INIT.register((minecraft, screen, width, height) -> UltrasplosiveClient.onScreenOpening(screen));
    }

    private static <T extends CustomPacketPayload> void registerReceiver(FabricEntrypoint.ClientReceiver<T> receiver) {
        ClientPlayNetworking.registerGlobalReceiver(receiver.type(), (payload, context) -> receiver.handler().accept(payload));
    }
}
