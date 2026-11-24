package dev.atomicbombs.network;

import dev.atomicbombs.AtomicBombs;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A blast's screen shake and white flash for one player, each scaled on the server by how far away they are.
 *
 * @param intensity 0..1 screen-shake strength, by distance.
 * @param flash     0..1 strength of the white flash wash, by distance; weaker when the player was looking away
 *                  or the fireball was hidden behind terrain, and 0 beyond the flash radius.
 * @param heavy     Sundial's: the shake lasts half a minute and swings far wider, and the flash lingers.
 */
public record BlastEffectsPayload(float intensity, float flash, boolean heavy) implements CustomPacketPayload {
    /** The packet's id on the wire. */
    public static final Type<BlastEffectsPayload> TYPE = new Type<>(AtomicBombs.id("blast_effects"));
    /** Writes and reads the packet's fields. */
    public static final StreamCodec<RegistryFriendlyByteBuf, BlastEffectsPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.FLOAT, BlastEffectsPayload::intensity,
        ByteBufCodecs.FLOAT, BlastEffectsPayload::flash,
        ByteBufCodecs.BOOL, BlastEffectsPayload::heavy,
        BlastEffectsPayload::new
    );

    /** An ordinary bomb's shake and flash, without Sundial's long and wide ones. */
    public BlastEffectsPayload(float intensity, float flash) {
        this(intensity, flash, false);
    }

    @Override
    public Type<BlastEffectsPayload> type() {
        return TYPE;
    }
}
