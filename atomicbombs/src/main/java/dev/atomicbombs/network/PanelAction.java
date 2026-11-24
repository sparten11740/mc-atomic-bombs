package dev.atomicbombs.network;

import io.netty.buffer.ByteBuf;
import java.util.function.IntFunction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/** What a bomb's control panel asks the server to do, once what the panel is set to has been stored. */
public enum PanelAction {
    /** Only store the settings. */
    SAVE,
    /** Store them and start the countdown. */
    ARM,
    /** Store them and cancel the countdown. */
    ABORT;

    /** Each action by its ordinal, which is how it goes over the wire. */
    private static final IntFunction<PanelAction> BY_ID = ByIdMap.continuous(Enum::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO);
    /** Unknown ids from a mismatched client read as SAVE, which only stores the settings. */
    public static final StreamCodec<ByteBuf, PanelAction> STREAM_CODEC = ByteBufCodecs.idMapper(BY_ID, Enum::ordinal);
}
