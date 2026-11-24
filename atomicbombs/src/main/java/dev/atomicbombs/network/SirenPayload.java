package dev.atomicbombs.network;

import dev.atomicbombs.AtomicBombs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.sounds.SoundEvent;

/**
 * A bomb's siren starting (or starting over) or stopping. The bomb's position tells sirens apart, so stopping one
 * leaves every other bomb's sounding.
 *
 * @param at      where the bomb is, and which siren this is.
 * @param playing whether it sounds from now on; false stops it.
 */
public record SirenPayload(BlockPos at, Holder<SoundEvent> sound, float volume, boolean playing) implements CustomPacketPayload {
    /** The packet's id on the wire. */
    public static final Type<SirenPayload> TYPE = new Type<>(AtomicBombs.id("siren"));
    /** Writes and reads the packet's fields. */
    public static final StreamCodec<RegistryFriendlyByteBuf, SirenPayload> STREAM_CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, SirenPayload::at,
        SoundEvent.STREAM_CODEC, SirenPayload::sound,
        ByteBufCodecs.FLOAT, SirenPayload::volume,
        ByteBufCodecs.BOOL, SirenPayload::playing,
        SirenPayload::new
    );

    @Override
    public Type<SirenPayload> type() {
        return TYPE;
    }
}
