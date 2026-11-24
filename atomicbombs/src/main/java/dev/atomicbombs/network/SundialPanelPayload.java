package dev.atomicbombs.network;

import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.block.SundialBlock;
import dev.atomicbombs.block.SundialBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Sent by Sundial's control panel: the countdown it is set to, and whether to only keep that, to arm it, or to abort the
 * countdown. The server ignores requests PanelRequests turns down (Sundial's panel is for creative players) and any for
 * a block that is not a Sundial's anchor.
 */
public record SundialPanelPayload(BlockPos anchor, int countdownSeconds, PanelAction action) implements CustomPacketPayload {
    /** The packet's id on the wire. */
    public static final Type<SundialPanelPayload> TYPE =
        new Type<>(AtomicBombs.id("sundial_panel"));
    /** Writes and reads the packet's fields. */
    public static final StreamCodec<RegistryFriendlyByteBuf, SundialPanelPayload> STREAM_CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, SundialPanelPayload::anchor,
        ByteBufCodecs.VAR_INT, SundialPanelPayload::countdownSeconds,
        PanelAction.STREAM_CODEC, SundialPanelPayload::action,
        SundialPanelPayload::new
    );

    @Override
    public Type<SundialPanelPayload> type() {
        return TYPE;
    }

    /** Applies the request on the server, unless one of the checks above turns it down. */
    static void handle(SundialPanelPayload payload, ServerPlayer player) {
        BlockPos anchor = payload.anchor();
        ServerLevel level = PanelRequests.levelFor(player, anchor, SundialBlock.PANEL_REACH, true);
        if (level == null) {
            return;
        }
        BlockState state = level.getBlockState(anchor);
        if (!(state.getBlock() instanceof SundialBlock) || !SundialBlock.isAnchor(state)
            || !(level.getBlockEntity(anchor) instanceof SundialBlockEntity entity)) {
            return;
        }
        // A countdown already running keeps the length it started with.
        entity.setCountdownSeconds(payload.countdownSeconds());
        switch (payload.action()) {
            case SAVE -> { }
            case ARM -> entity.arm(level);
            case ABORT -> entity.disarm(level);
        }
    }
}
