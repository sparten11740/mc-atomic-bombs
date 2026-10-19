package dev.ultrasplosive.network;

import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.block.SundialBlock;
import dev.ultrasplosive.block.SundialBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Sent by Sundial's control panel: arm it, or abort the countdown. Only players in creative mode may, and the server
 * ignores requests for anything that is not a Sundial's anchor within reach of the player.
 */
public record SundialPanelPayload(BlockPos anchor, boolean arm) implements CustomPacketPayload {
    public static final Type<SundialPanelPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "sundial_panel"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SundialPanelPayload> STREAM_CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, SundialPanelPayload::anchor,
        ByteBufCodecs.BOOL, SundialPanelPayload::arm,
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
        if (payload.arm()) {
            entity.arm(level);
        } else {
            entity.disarm(level);
        }
    }
}
