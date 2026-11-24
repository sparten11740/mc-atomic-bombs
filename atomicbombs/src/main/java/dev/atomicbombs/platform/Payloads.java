package dev.atomicbombs.platform;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Registers the mod's packets with the loader's networking. Handlers run on the game thread. */
public interface Payloads {
    /** Registers a packet the server sends to clients, with what the client does on receiving it. */
    <T extends CustomPacketPayload> void toClient(
        CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Consumer<T> handler);

    /** Registers a packet clients send to the server, with what the server does on receiving it from a player. */
    <T extends CustomPacketPayload> void toServer(
        CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, BiConsumer<T, ServerPlayer> handler);
}
