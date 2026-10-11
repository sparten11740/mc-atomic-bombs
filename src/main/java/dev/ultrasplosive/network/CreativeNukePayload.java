package dev.ultrasplosive.network;

import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.block.CreativeNukeBlock;
import dev.ultrasplosive.block.NukeBlock;
import dev.ultrasplosive.explosion.NukeSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Sent by the creative bomb's control panel screen: the settings as edited plus what to do with them (just save,
 * launch, or abort). The server re-clamps the values and ignores requests for blocks that are not a creative bomb
 * anchor within reach of the player.
 */
public record CreativeNukePayload(BlockPos anchor, NukeSettings settings, int action) implements CustomPacketPayload {
    public static final Type<CreativeNukePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "creative_nuke"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CreativeNukePayload> CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, CreativeNukePayload::anchor,
        NukeSettings.STREAM_CODEC, CreativeNukePayload::settings,
        ByteBufCodecs.VAR_INT, CreativeNukePayload::action,
        CreativeNukePayload::new
    );
    private static final double MAX_REACH = 24.0;

    @Override
    public Type<CreativeNukePayload> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, CODEC, CreativeNukePayload::handle);
    }

    private static void handle(CreativeNukePayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos anchor = payload.anchor();
        if (!level.isLoaded(anchor) || player.distanceToSqr(anchor.getCenter()) > MAX_REACH * MAX_REACH) {
            return;
        }
        BlockState state = level.getBlockState(anchor);
        if (state.getBlock() instanceof CreativeNukeBlock block && NukeBlock.isAnchor(state)) {
            block.applyPanelRequest(level, anchor, payload.settings().clamped(), payload.action());
        }
    }
}
