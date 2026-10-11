package dev.ultrasplosive.network;

import dev.ultrasplosive.Ultrasplosive;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** @param yield size multiplier of the blast; the client scales the dust fog's reach with it. */
public record BlastFogPayload(int x, int y, int z, float yield, boolean active) implements CustomPacketPayload {
    public static final Type<BlastFogPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "blast_fog"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BlastFogPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, BlastFogPayload::x,
        ByteBufCodecs.VAR_INT, BlastFogPayload::y,
        ByteBufCodecs.VAR_INT, BlastFogPayload::z,
        ByteBufCodecs.FLOAT, BlastFogPayload::yield,
        ByteBufCodecs.BOOL, BlastFogPayload::active,
        BlastFogPayload::new
    );

    @Override
    public Type<BlastFogPayload> type() {
        return TYPE;
    }

}
