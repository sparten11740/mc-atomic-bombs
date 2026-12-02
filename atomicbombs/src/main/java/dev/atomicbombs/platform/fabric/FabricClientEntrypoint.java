package dev.atomicbombs.platform.fabric;

import dev.atomicbombs.AtomicBombsClient;
import dev.atomicbombs.platform.ClientPlatform;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
//? if >=1.21.5 {
/*import net.minecraft.client.renderer.block.model.BlockStateModel;
*///?} else {
import net.minecraft.client.resources.model.BakedModel;
//?}
//? if >=1.21.5 && <26.4 {
/*import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.SimpleUnbakedExtraModel;
*///?}
//? if >=26.4 {
/*import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
*///?} else {
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
//?}
//? if >=1.21.6 {
/*import dev.atomicbombs.AtomicBombs;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
*///?} else {
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
//?}

/**
 * The client half on Fabric: forwards Fabric API's client events to {@link AtomicBombsClient}. What Fabric API
 * has no event for (camera angles, fog, sounds, weather, the lightmap) is forwarded by the client mixins.
 */
public final class FabricClientEntrypoint implements ClientModInitializer {
    //? if >=1.21.5 && <26.4
    /*private static final Map<ResourceLocation, ExtraModelKey<BlockStateModel>> STANDALONE_MODELS = new HashMap<>();*/

    @Override
    public void onInitializeClient() {
        ClientPlatform.install(new ClientPlatform.Services() {
            @Override
            public void sendToServer(CustomPacketPayload payload) {
                ClientPlayNetworking.send(payload);
            }

            @Override
            //? if >=26.4 {
            /*public BlockStateModel standaloneModel(ResourceLocation id) {
                // Fabric API has no model loading for 26.4 yet, so no standalone model is baked.
                return null;
            }
            *///?} else if >=1.21.5 {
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
        AtomicBombsClient.init();
        for (FabricEntrypoint.ClientReceiver<?> receiver : FabricEntrypoint.CLIENT_RECEIVERS) {
            registerReceiver(receiver);
        }

        AtomicBombsClient.registerParticleProviders(
            (type, provider) -> ParticleFactoryRegistry.getInstance().register(type, provider::apply));
        //? if >=26.4 {
        /*AtomicBombsClient.registerEntityRenderers(FabricClientEntrypoint::registerEntityRenderer);
        *///?} else {
        AtomicBombsClient.registerEntityRenderers(EntityRendererRegistry::register);
        //?}
        AtomicBombsClient.registerBlockEntityRenderers();
        //? if >=1.21.5 && <26.4 {
        /*ModelLoadingPlugin.register(context -> {
            for (ResourceLocation id : AtomicBombsClient.standaloneModels()) {
                ExtraModelKey<BlockStateModel> key = ExtraModelKey.create(id::toString);
                STANDALONE_MODELS.put(id, key);
                context.addModel(key, SimpleUnbakedExtraModel.blockStateModel(id));
            }
        });
        *///?} else if <1.21.5 {
        ModelLoadingPlugin.register(context -> context.addModels(AtomicBombsClient.standaloneModels()));
        //?}

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> AtomicBombsClient.onClientTick());
        //? if >=26.4 {
        /*ResourceLocation layer = AtomicBombs.id("blast_effects");
        HudElementRegistry.addLast(layer, graphics -> AtomicBombsClient.onRenderGui(graphics, graphics.deltaTracker()));
        *///?} else if >=1.21.6 {
        /*ResourceLocation layer = AtomicBombs.id("blast_effects");
        HudElementRegistry.addLast(layer, AtomicBombsClient::onRenderGui);
        *///?} else {
        HudRenderCallback.EVENT.register(AtomicBombsClient::onRenderGui);
        //?}
        ScreenEvents.BEFORE_INIT.register((minecraft, screen, width, height) -> AtomicBombsClient.onScreenOpening(screen));
    }

    //? if >=26.4 {
    /*/^* Puts an entity's renderer in the game's registry of them, under the entity type's id. *^/
    private static <E extends Entity> void registerEntityRenderer(EntityType<? extends E> type,
        EntityRendererProvider<E> provider) {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, BuiltInRegistries.ENTITY_TYPE.getKey(type),
            provider);
    }

    *///?}
    private static <T extends CustomPacketPayload> void registerReceiver(FabricEntrypoint.ClientReceiver<T> receiver) {
        ClientPlayNetworking.registerGlobalReceiver(receiver.type(), (payload, context) -> receiver.handler().accept(payload));
    }
}
