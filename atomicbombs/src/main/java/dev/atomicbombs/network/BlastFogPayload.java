package dev.atomicbombs.network;

import dev.atomicbombs.AtomicBombs;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A blast's dust settling round its crater while it is dug, or clearing once it is.
 *
 * @param center ground zero, which also tells one blast's dust from another's.
 * @param yield size multiplier of the blast; the client scales the dust fog's reach with it.
 * @param active whether the dust hangs from now on; false clears it.
 */
public record BlastFogPayload(BlockPos center, float yield, boolean active) implements CustomPacketPayload {
    /** The packet's id on the wire. */
    public static final Type<BlastFogPayload> TYPE = new Type<>(AtomicBombs.id("blast_fog"));
    /** Writes and reads the packet's fields. */
    public static final StreamCodec<RegistryFriendlyByteBuf, BlastFogPayload> STREAM_CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, BlastFogPayload::center,
        ByteBufCodecs.FLOAT, BlastFogPayload::yield,
        ByteBufCodecs.BOOL, BlastFogPayload::active,
        BlastFogPayload::new
    );

    @Override
    public Type<BlastFogPayload> type() {
        return TYPE;
    }
}
