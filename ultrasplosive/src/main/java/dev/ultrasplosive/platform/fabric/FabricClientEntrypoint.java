package dev.ultrasplosive.platform.fabric;

import dev.ultrasplosive.UltrasplosiveClient;
import dev.ultrasplosive.platform.ClientPlatform;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
//? if >=1.21.5 {
/*import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.SimpleUnbakedExtraModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
*///?} else {
import net.minecraft.client.resources.model.BakedModel;
//?}
//? if >=1.21.6 {
/*import dev.ultrasplosive.Ultrasplosive;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
*///?} else {
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
//?}

/**
 * The client half on Fabric: forwards Fabric API's client events to {@link UltrasplosiveClient}. What Fabric API
 * has no event for (camera angles, fog, sounds, weather, the lightmap) is forwarded by the client mixins.
 */
public final class FabricClientEntrypoint implements ClientModInitializer {
    //? if >=1.21.5
    /*private static final Map<ResourceLocation, ExtraModelKey<BlockStateModel>> STANDALONE_MODELS = new HashMap<>();*/

    @Override
    public void onInitializeClient() {
        ClientPlatform.install(new ClientPlatform.Services() {
            @Override
            public void sendToServer(CustomPacketPayload payload) {
                ClientPlayNetworking.send(payload);
            }

            @Override
            //? if >=1.21.5 {
            /*public BlockStateModel standaloneModel(ResourceLocation id) {
                ExtraModelKey<BlockStateModel> key = STANDALONE_MODELS.get(id);
                return key != null ? Minecraft.getInstance().getModelManager().getModel(key) : null;
            }
            *///?} else {
            public BakedModel standaloneModel(ResourceLocation id) {
                return Minecraft.getInstance().getModelManager().getModel(id);
            }
            //?}
        });
        UltrasplosiveClient.init();
        for (FabricEntrypoint.ClientReceiver<?> receiver : FabricEntrypoint.CLIENT_RECEIVERS) {
            registerReceiver(receiver);
        }

        UltrasplosiveClient.registerParticleProviders(
            (type, provider) -> ParticleFactoryRegistry.getInstance().register(type, provider::apply));
        UltrasplosiveClient.registerEntityRenderers(EntityRendererRegistry::register);
        UltrasplosiveClient.registerBlockEntityRenderers();
        //? if >=1.21.5 {
        /*ModelLoadingPlugin.register(context -> {
            for (ResourceLocation id : UltrasplosiveClient.standaloneModels()) {
                ExtraModelKey<BlockStateModel> key = ExtraModelKey.create(id::toString);
                STANDALONE_MODELS.put(id, key);
                context.addModel(key, SimpleUnbakedExtraModel.blockStateModel(id));
            }
        });
        *///?} else {
        ModelLoadingPlugin.register(context -> context.addModels(UltrasplosiveClient.standaloneModels()));
        //?}

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> UltrasplosiveClient.onClientTick());
        //? if >=1.21.6 {
        /*ResourceLocation layer = ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "blast_effects");
        HudElementRegistry.addLast(layer, UltrasplosiveClient::onRenderGui);
        *///?} else {
        HudRenderCallback.EVENT.register(UltrasplosiveClient::onRenderGui);
        //?}
        ScreenEvents.BEFORE_INIT.register((minecraft, screen, width, height) -> UltrasplosiveClient.onScreenOpening(screen));
    }

    private static <T extends CustomPacketPayload> void registerReceiver(FabricEntrypoint.ClientReceiver<T> receiver) {
        ClientPlayNetworking.registerGlobalReceiver(receiver.type(), (payload, context) -> receiver.handler().accept(payload));
    }
}
