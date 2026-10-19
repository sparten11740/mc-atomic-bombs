package dev.ultrasplosive.platform.fabric;

import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.network.ModNetwork;
import dev.ultrasplosive.platform.Payloads;
import dev.ultrasplosive.platform.Platform;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * The mod on Fabric: installs the platform and forwards Fabric API's events to {@link Ultrasplosive}. Explosions
 * have no Fabric event; ExplosionMixin forwards those.
 */
public final class FabricEntrypoint implements ModInitializer {
    /** A packet the client handles, registered with the client's networking by FabricClientEntrypoint. */
    record ClientReceiver<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type, Consumer<T> handler) {
    }

    static final List<ClientReceiver<?>> CLIENT_RECEIVERS = new ArrayList<>();

    @Override
    public void onInitialize() {
        Platform.install(new FabricPlatform());
        Ultrasplosive.init();
        ModNetwork.register(new Payloads() {
            @Override
            public <T extends CustomPacketPayload> void toClient(
                CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Consumer<T> handler) {
                PayloadTypeRegistry.playS2C().register(type, codec);
                CLIENT_RECEIVERS.add(new ClientReceiver<>(type, handler));
            }

            @Override
            public <T extends CustomPacketPayload> void toServer(
                CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
                BiConsumer<T, ServerPlayer> handler) {
                PayloadTypeRegistry.playC2S().register(type, codec);
                ServerPlayNetworking.registerGlobalReceiver(type, (payload, context) -> handler.accept(payload, context.player()));
            }
        });

        ServerWorldEvents.LOAD.register((server, level) -> Ultrasplosive.onLevelLoad(level));
        ServerTickEvents.END_WORLD_TICK.register(Ultrasplosive::onLevelTick);
        ServerWorldEvents.UNLOAD.register((server, level) -> Ultrasplosive.onLevelUnload(level));
        //? if >=26.1 {
        /*ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> Ultrasplosive.onChunkLoad(level, chunk));
        *///?} else {
        ServerChunkEvents.CHUNK_LOAD.register(Ultrasplosive::onChunkLoad);
        //?}
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer player) {
                Ultrasplosive.onPlayerDeath(player);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Ultrasplosive.onPlayerLoggedOut(handler.getPlayer()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> Ultrasplosive.onServerStopped());
        // Supplementaries finds its cannon behaviours through the entry point SupplementariesHook is listed under.
    }
}
