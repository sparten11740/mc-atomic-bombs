package dev.ultrasplosive.network;

import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.client.BlastFogClient;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** @param yield size multiplier of the blast; the client scales the dust fog's reach with it. */
public record BlastFogPayload(int x, int y, int z, float yield, boolean active) implements CustomPacketPayload {
    public static final Type<BlastFogPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "blast_fog"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BlastFogPayload> CODEC = StreamCodec.composite(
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

    public static void register(RegisterPayloadHandlersEvent event) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            event.registrar("1").playToClient(TYPE, CODEC, (payload, context) -> BlastFogClient.receive(payload));
        } else {
            event.registrar("1").playToClient(TYPE, CODEC, (payload, context) -> {});
        }
    }
}
