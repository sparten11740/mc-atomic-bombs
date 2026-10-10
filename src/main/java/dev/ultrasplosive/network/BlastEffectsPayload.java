package dev.ultrasplosive.network;

import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.client.BlastEffectsClient;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record BlastEffectsPayload(float intensity, boolean flash) implements CustomPacketPayload {
    public static final Type<BlastEffectsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "blast_effects"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BlastEffectsPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.FLOAT, BlastEffectsPayload::intensity,
        ByteBufCodecs.BOOL, BlastEffectsPayload::flash,
        BlastEffectsPayload::new
    );

    @Override
    public Type<BlastEffectsPayload> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            event.registrar("1").playToClient(TYPE, CODEC, (payload, context) -> BlastEffectsClient.receive(payload));
        } else {
            event.registrar("1").playToClient(TYPE, CODEC, (payload, context) -> {});
        }
    }
}
