package dev.atomicbombs.network;

import dev.atomicbombs.AtomicBombs;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * The nuclear winter in the player's level, sent every few seconds while there is one (see NuclearWinter).
 *
 * @param started game time the winter began.
 * @param ended   game time /weather clear lifted it; 0 while it lasts.
 */
public record NuclearWinterPayload(long started, long ended) implements CustomPacketPayload {
    /** The packet's id on the wire. */
    public static final Type<NuclearWinterPayload> TYPE = new Type<>(AtomicBombs.id("nuclear_winter"));
    /** Writes and reads the packet's fields. */
    public static final StreamCodec<RegistryFriendlyByteBuf, NuclearWinterPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_LONG, NuclearWinterPayload::started,
        ByteBufCodecs.VAR_LONG, NuclearWinterPayload::ended,
        NuclearWinterPayload::new
    );

    @Override
    public Type<NuclearWinterPayload> type() {
        return TYPE;
    }
}
