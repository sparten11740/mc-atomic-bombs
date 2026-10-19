package dev.ultrasplosive.platform.neoforge;

import dev.ultrasplosive.Ultrasplosive;
//? if supplementaries
import dev.ultrasplosive.compat.supplementaries.SupplementariesCompat;
import dev.ultrasplosive.network.ModNetwork;
import dev.ultrasplosive.platform.Payloads;
import dev.ultrasplosive.platform.Platform;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The mod on NeoForge: installs the platform and forwards NeoForge's events to {@link Ultrasplosive}. */
@Mod(Ultrasplosive.MOD_ID)
public final class NeoForgeEntrypoint {
    public NeoForgeEntrypoint(IEventBus modEventBus) {
        Platform.install(new NeoForgePlatform(modEventBus));
        Ultrasplosive.init();
        modEventBus.addListener(NeoForgeEntrypoint::registerPayloads);

        NeoForge.EVENT_BUS.addListener(ChunkEvent.Load.class, event -> {
            if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
                Ultrasplosive.onChunkLoad(level, chunk);
            }
        });
        NeoForge.EVENT_BUS.addListener(LevelEvent.Load.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                Ultrasplosive.onLevelLoad(level);
            }
        });
        NeoForge.EVENT_BUS.addListener(LevelTickEvent.Post.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                Ultrasplosive.onLevelTick(level);
            }
        });
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                Ultrasplosive.onLevelUnload(level);
            }
        });
        NeoForge.EVENT_BUS.addListener(ExplosionEvent.Detonate.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                Ultrasplosive.onExplosionDetonate(level, event.getExplosion());
            }
        });
        NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                Ultrasplosive.onPlayerDeath(player);
            }
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                Ultrasplosive.onPlayerLoggedOut(player);
            }
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> Ultrasplosive.onServerStopped());

        //? if supplementaries {
        // Optional integrations: their classes are only touched when the other mod is actually there.
        if (Platform.isModLoaded(SupplementariesCompat.MOD_ID)) {
            SupplementariesHook.register();
        }
        //?}
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(ModNetwork.PROTOCOL);
        ModNetwork.register(new Payloads() {
            @Override
            public <T extends CustomPacketPayload> void toClient(
                CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Consumer<T> handler) {
                registrar.playToClient(type, codec, (payload, context) -> handler.accept(payload));
            }

            @Override
            public <T extends CustomPacketPayload> void toServer(
                CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
                BiConsumer<T, ServerPlayer> handler) {
                registrar.playToServer(type, codec, (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        handler.accept(payload, player);
                    }
                });
            }
        });
    }
}
