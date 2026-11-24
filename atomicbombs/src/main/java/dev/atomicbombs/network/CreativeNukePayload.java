package dev.atomicbombs.network;

import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.block.CreativeNukeBlock;
import dev.atomicbombs.block.NukeBlock;
import dev.atomicbombs.detonation.NukeSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Sent by the creative bomb's control panel screen: the settings as edited plus what to do with them (just save,
 * arm, or abort). The server re-clamps the values and ignores requests PanelRequests turns down and any for a block
 * that is not a creative bomb's anchor.
 */
public record CreativeNukePayload(BlockPos anchor, NukeSettings settings, PanelAction action) implements CustomPacketPayload {
    /** The packet's id on the wire. */
    public static final Type<CreativeNukePayload> TYPE = new Type<>(AtomicBombs.id("creative_nuke"));
    /** Writes and reads the packet's fields. */
    public static final StreamCodec<RegistryFriendlyByteBuf, CreativeNukePayload> STREAM_CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, CreativeNukePayload::anchor,
        NukeSettings.STREAM_CODEC, CreativeNukePayload::settings,
        PanelAction.STREAM_CODEC, CreativeNukePayload::action,
        CreativeNukePayload::new
    );

    @Override
    public Type<CreativeNukePayload> type() {
        return TYPE;
    }

    /** Applies the request on the server, unless one of the checks above turns it down. */
    static void handle(CreativeNukePayload payload, ServerPlayer player) {
        BlockPos anchor = payload.anchor();
        ServerLevel level = PanelRequests.levelFor(player, anchor, CreativeNukeBlock.PANEL_REACH, true);
        if (level == null) {
            return;
        }
        BlockState state = level.getBlockState(anchor);
        if (state.getBlock() instanceof CreativeNukeBlock block && NukeBlock.isAnchor(state)) {
            block.applyPanelRequest(level, anchor, payload.settings().clamped(), payload.action());
        }
    }
}
