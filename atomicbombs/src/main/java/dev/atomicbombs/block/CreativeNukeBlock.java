package dev.atomicbombs.block;

//? if <26.3
import com.mojang.serialization.MapCodec;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.util.Interactions;
import io.netty.buffer.ByteBuf;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ByIdMap;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The creative Fat Man: same bomb, pink and black, with a control panel where the lever used to be. The panel
 * opens a screen that edits the detonation settings and launches or aborts the countdown. Everything else
 * (redstone, fire, flint and steel, TNT) still arms it like the regular bomb.
 */
public final class CreativeNukeBlock extends NukeBlock implements EntityBlock {
    // 26.3 does away with block codecs.
    //? if <26.3
    public static final MapCodec<CreativeNukeBlock> CREATIVE_CODEC = simpleCodec(CreativeNukeBlock::new);

    /** What the control panel asks the server to do with the settings it sends. */
    public enum PanelAction {
        SAVE, LAUNCH, ABORT;

        private static final IntFunction<PanelAction> BY_ID = ByIdMap.continuous(Enum::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO);
        /** Unknown ids from a mismatched client read as SAVE, which only stores the settings. */
        public static final StreamCodec<ByteBuf, PanelAction> STREAM_CODEC = ByteBufCodecs.idMapper(BY_ID, Enum::ordinal);
    }

    /** Opens the control panel screen; installed by the client at startup so this class never touches client code. */
    private static Consumer<BlockPos> panelOpener = anchor -> {};

    public CreativeNukeBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    public static void setPanelOpener(Consumer<BlockPos> opener) {
        panelOpener = opener;
    }

    //? if <26.3 {
    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CREATIVE_CODEC;
    }
    //?}


    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isAnchor(state) ? new CreativeNukeBlockEntity(pos, state) : null;
    }

    @Nullable
    private static CreativeNukeBlockEntity entity(Level level, BlockPos anchor) {
        return level.getBlockEntity(anchor) instanceof CreativeNukeBlockEntity entity ? entity : null;
    }

    /** What the panel is set to. */
    @Override
    public void describe(Level level, BlockPos anchor, BiConsumer<String, Object> fields) {
        fields.accept("yield", settings(level, anchor).yield());
    }

    @Override
    public NukeSettings settings(Level level, BlockPos anchor) {
        CreativeNukeBlockEntity entity = entity(level, anchor);
        return entity != null ? entity.getSettings() : NukeSettings.DEFAULT;
    }

    @Override
    public int remainingSeconds(Level level, BlockPos anchor, BlockState anchorState) {
        CreativeNukeBlockEntity entity = entity(level, anchor);
        return entity != null ? entity.getRemainingSeconds() : super.remainingSeconds(level, anchor, anchorState);
    }

    @Override
    protected void setRemainingSeconds(Level level, BlockPos anchor, Direction facing, int seconds) {
        super.setRemainingSeconds(level, anchor, facing, seconds);
        CreativeNukeBlockEntity entity = entity(level, anchor);
        if (entity != null) {
            entity.setRemainingSeconds(seconds);
        }
    }

    /** The panel sits where the regular bomb has its lever; clicking it opens the control screen. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!isArmingConsoleHit(state, pos, hitResult.getLocation())) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            panelOpener.accept(anchorPos(pos, state));
        }
        return Interactions.success(level);
    }

    /** Applies a request from the control panel screen; called on the server after validation. */
    public void applyPanelRequest(ServerLevel level, BlockPos anchor, NukeSettings settings, PanelAction action) {
        BlockState state = level.getBlockState(anchor);
        CreativeNukeBlockEntity entity = entity(level, anchor);
        if (entity == null || !state.is(this) || !isAnchor(state)) {
            return;
        }
        entity.setSettings(settings);
        switch (action) {
            case LAUNCH -> {
                if (state.getValue(FUSE) == 0) {
                    level.playSound(null, anchor, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.7F, 0.5F);
                    ignite(level, anchor, state);
                }
            }
            case ABORT -> {
                if (state.getValue(FUSE) > 0) {
                    level.playSound(null, anchor, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.6F, 1.2F);
                    disarm(level, anchor, state);
                }
            }
            case SAVE -> {
            }
        }
    }
}
