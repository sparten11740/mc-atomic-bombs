package dev.atomicbombs.network;

import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.block.SundialBlock;
import dev.atomicbombs.block.SundialBlockEntity;
import io.netty.buffer.ByteBuf;
import java.util.function.IntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ByIdMap;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Sent by Sundial's control panel: the countdown it is set to, and whether to only keep that, to arm it, or to abort the
 * countdown. Only players in creative mode may, and the server ignores requests for anything that is not a Sundial's
 * anchor within reach of the player.
 */
public record SundialPanelPayload(BlockPos anchor, int countdownSeconds, Action action) implements CustomPacketPayload {
    public enum Action {
        SAVE, ARM, ABORT;

        private static final IntFunction<Action> BY_ID = ByIdMap.continuous(Enum::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO);
        /** Unknown ids from a mismatched client read as SAVE, which only stores the countdown. */
        public static final StreamCodec<ByteBuf, Action> STREAM_CODEC = ByteBufCodecs.idMapper(BY_ID, Enum::ordinal);
    }

    public static final Type<SundialPanelPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "sundial_panel"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SundialPanelPayload> STREAM_CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, SundialPanelPayload::anchor,
        ByteBufCodecs.VAR_INT, SundialPanelPayload::countdownSeconds,
        Action.STREAM_CODEC, SundialPanelPayload::action,
        SundialPanelPayload::new
    );
    /** The bomb is 8 blocks across and 9 tall, and its panel opens from any block of it, so the anchor can be far off. */
    private static final double MAX_REACH = 24.0;

    @Override
    public Type<SundialPanelPayload> type() {
        return TYPE;
    }

    static void handle(SundialPanelPayload payload, ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level) || !player.isCreative()) {
            return;
        }
        BlockPos anchor = payload.anchor();
        if (!level.isLoaded(anchor) || player.distanceToSqr(Vec3.atCenterOf(anchor)) > MAX_REACH * MAX_REACH) {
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
