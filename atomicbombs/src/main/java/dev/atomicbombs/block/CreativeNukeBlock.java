package dev.atomicbombs.block;

//? if <26.3
import com.mojang.serialization.MapCodec;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.network.PanelAction;
import dev.atomicbombs.network.PanelRequests;
import dev.atomicbombs.util.Interactions;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
 * The creative Fat Man: same bomb, pink and black, with a control panel in place of the lever. The panel
 * opens a screen that edits the detonation settings and launches or aborts the countdown. Everything else works as
 * on the regular bomb: redstone, fire and flint and steel arm it, and TNT or another blast sets it off at once.
 */
public final class CreativeNukeBlock extends NukeBlock implements EntityBlock {
    // 26.3 does away with block codecs.
    //? if <26.3
    public static final MapCodec<CreativeNukeBlock> CREATIVE_CODEC = simpleCodec(CreativeNukeBlock::new);

    /** How much further than a player's reach the anchor may be: the panel is on the tail, a block or two from it. */
    public static final double PANEL_REACH = 3.0;

    /** A creative bomb with the given block properties. */
    public CreativeNukeBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    //? if <26.3 {
    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CREATIVE_CODEC;
    }
    //?}

    /** Only the anchor holds the panel's settings and the countdown. */
    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isAnchor(state) ? new CreativeNukeBlockEntity(pos, state) : null;
    }

    /** The anchor's block entity, or null if it is not there (the bomb is being taken apart). */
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

    /** The real count from the block entity, which can run past the ten seconds the display shows. */
    @Override
    public int remainingSeconds(Level level, BlockPos anchor, BlockState anchorState) {
        CreativeNukeBlockEntity entity = entity(level, anchor);
        return entity != null ? entity.getRemainingSeconds() : super.remainingSeconds(level, anchor, anchorState);
    }

    /** Keeps the real count in the block entity and mirrors what the display can show in FUSE. */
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
        if (!isArmingConsoleHit(state, pos, hitResult.getLocation()) || !PanelRequests.mayUse(player, true)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            BombPanels.open(this, anchorPos(pos, state));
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
            case ARM -> {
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
