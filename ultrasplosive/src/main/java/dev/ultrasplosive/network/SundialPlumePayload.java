package dev.ultrasplosive.network;

import dev.ultrasplosive.Ultrasplosive;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Sundial has just gone off here: on 26.x every client in the level draws its fireball and plume into the sky. */
public record SundialPlumePayload(double x, double y, double z) implements CustomPacketPayload {
    public static final Type<SundialPlumePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "sundial_plume"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SundialPlumePayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.DOUBLE, SundialPlumePayload::x,
        ByteBufCodecs.DOUBLE, SundialPlumePayload::y,
        ByteBufCodecs.DOUBLE, SundialPlumePayload::z,
        SundialPlumePayload::new
    );

    @Override
    public Type<SundialPlumePayload> type() {
        return TYPE;
    }
}
