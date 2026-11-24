package dev.atomicbombs.network;

import dev.atomicbombs.AtomicBombs;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Tells a client that a blast has darkened the sky around a point for a while: the lightmap, fog and a vignette
 * dim for players inside the gloom radius, which scales with the yield.
 *
 * @param durationTicks how long the gloom lasts before fading out.
 */
public record BlastGloomPayload(double x, double y, double z, float yield, int durationTicks) implements CustomPacketPayload {
    /** The packet's id on the wire. */
    public static final Type<BlastGloomPayload> TYPE = new Type<>(AtomicBombs.id("blast_gloom"));
    /** Writes and reads the packet's fields. */
    public static final StreamCodec<RegistryFriendlyByteBuf, BlastGloomPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.DOUBLE, BlastGloomPayload::x,
        ByteBufCodecs.DOUBLE, BlastGloomPayload::y,
        ByteBufCodecs.DOUBLE, BlastGloomPayload::z,
        ByteBufCodecs.FLOAT, BlastGloomPayload::yield,
        ByteBufCodecs.VAR_INT, BlastGloomPayload::durationTicks,
        BlastGloomPayload::new
    );

    @Override
    public Type<BlastGloomPayload> type() {
        return TYPE;
    }
}
