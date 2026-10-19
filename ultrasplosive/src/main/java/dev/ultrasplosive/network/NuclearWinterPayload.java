package dev.ultrasplosive.network;

import dev.ultrasplosive.Ultrasplosive;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * The nuclear winter in the player's level, sent every few seconds while there is one (see NuclearWinter).
 *
 * @param started game time the winter began.
 * @param ended   game time /weather clear lifted it; 0 while it lasts.
 */
public record NuclearWinterPayload(long started, long ended) implements CustomPacketPayload {
    public static final Type<NuclearWinterPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "nuclear_winter"));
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
