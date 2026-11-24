package dev.atomicbombs.network;

import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.block.SeekerBlock;
import dev.atomicbombs.block.SeekerMode;
import dev.atomicbombs.block.SeekerTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Sent by the seeker's control panel: its targets and mode as set, and whether to arm it now. The server ignores
 * requests PanelRequests turns down and any for a block that is not a seeker.
 */
public record SeekerPanelPayload(BlockPos pos, SeekerTarget target, SeekerMode mode, boolean selfDestruct, PanelAction action)
    implements CustomPacketPayload {
    /** The packet's id on the wire. */
    public static final Type<SeekerPanelPayload> TYPE =
        new Type<>(AtomicBombs.id("seeker_panel"));
    /** Writes and reads the packet's fields. */
    public static final StreamCodec<RegistryFriendlyByteBuf, SeekerPanelPayload> STREAM_CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, SeekerPanelPayload::pos,
        ByteBufCodecs.VAR_INT.map(SeekerTarget::new, SeekerTarget::mask), SeekerPanelPayload::target,
        ByteBufCodecs.VAR_INT.map(SeekerMode::byOrdinal, SeekerMode::ordinal), SeekerPanelPayload::mode,
        ByteBufCodecs.BOOL, SeekerPanelPayload::selfDestruct,
        PanelAction.STREAM_CODEC, SeekerPanelPayload::action,
        SeekerPanelPayload::new
    );

    @Override
    public Type<SeekerPanelPayload> type() {
        return TYPE;
    }

    /** Applies the request on the server, unless one of the checks above turns it down. */
    static void handle(SeekerPanelPayload payload, ServerPlayer player) {
        BlockPos pos = payload.pos();
        ServerLevel level = PanelRequests.levelFor(player, pos, SeekerBlock.PANEL_REACH, false);
        if (level == null) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof SeekerBlock block) {
            block.applyPanelRequest(level, pos, state, payload.target(), payload.mode(), payload.selfDestruct(),
                payload.action() == PanelAction.ARM);
        }
    }
}
