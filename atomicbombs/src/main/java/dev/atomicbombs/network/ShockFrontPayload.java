package dev.atomicbombs.network;

import dev.atomicbombs.AtomicBombs;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Sundial's shock front has set out from here, running through the whole dimension at the speed of its roar: every
 * client in the level raises a wall of dust where the front crosses the land in view (see ShockFrontClient).
 */
public record ShockFrontPayload(double x, double y, double z) implements CustomPacketPayload {
    /** The packet's id on the wire. */
    public static final Type<ShockFrontPayload> TYPE = new Type<>(AtomicBombs.id("shock_front"));
    /** Writes and reads the packet's fields. */
    public static final StreamCodec<RegistryFriendlyByteBuf, ShockFrontPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.DOUBLE, ShockFrontPayload::x,
        ByteBufCodecs.DOUBLE, ShockFrontPayload::y,
        ByteBufCodecs.DOUBLE, ShockFrontPayload::z,
        ShockFrontPayload::new
    );

    @Override
    public Type<ShockFrontPayload> type() {
        return TYPE;
    }
}
