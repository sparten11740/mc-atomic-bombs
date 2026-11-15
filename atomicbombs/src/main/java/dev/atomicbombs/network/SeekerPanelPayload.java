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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Sent by the seeker's control panel: its targets and mode as set, and whether to arm it now. The server ignores
 * requests for blocks that are not a seeker within reach of the player.
 */
public record SeekerPanelPayload(BlockPos pos, SeekerTarget target, SeekerMode mode, boolean selfDestruct, boolean arm)
    implements CustomPacketPayload {
    public static final Type<SeekerPanelPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "seeker_panel"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SeekerPanelPayload> STREAM_CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, SeekerPanelPayload::pos,
        ByteBufCodecs.VAR_INT.map(SeekerTarget::new, SeekerTarget::mask), SeekerPanelPayload::target,
        ByteBufCodecs.VAR_INT.map(SeekerMode::byOrdinal, SeekerMode::ordinal), SeekerPanelPayload::mode,
        ByteBufCodecs.BOOL, SeekerPanelPayload::selfDestruct,
        ByteBufCodecs.BOOL, SeekerPanelPayload::arm,
        SeekerPanelPayload::new
    );
    private static final double MAX_REACH = 24.0;

    @Override
    public Type<SeekerPanelPayload> type() {
        return TYPE;
    }

    static void handle(SeekerPanelPayload payload, ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = payload.pos();
        if (!level.isLoaded(pos) || player.distanceToSqr(Vec3.atCenterOf(pos)) > MAX_REACH * MAX_REACH) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof SeekerBlock block) {
            block.applyPanelRequest(level, pos, state, payload.target(), payload.mode(), payload.selfDestruct(), payload.arm());
        }
    }
}
