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

/**
 * @param intensity 0..1 screen-shake strength, by distance.
 * @param flash     0..1 strength of the white flash wash, by distance; weaker when the player was looking away
 *                  or the fireball was hidden behind terrain, and 0 beyond the flash radius.
 */
public record BlastEffectsPayload(float intensity, float flash) implements CustomPacketPayload {
    public static final Type<BlastEffectsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "blast_effects"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BlastEffectsPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.FLOAT, BlastEffectsPayload::intensity,
        ByteBufCodecs.FLOAT, BlastEffectsPayload::flash,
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
