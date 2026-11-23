package dev.atomicbombs.block;

//? if <26.3
import com.mojang.serialization.MapCodec;
import dev.atomicbombs.registry.ModBlockEntities;
import dev.atomicbombs.util.Interactions;
import dev.atomicbombs.util.WorldBounds;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
//? if >=1.21.2
/*import net.minecraft.world.level.redstone.Orientation;*/

/**
 * Sundial, Teller's proposed ten-gigaton bomb: a great steel sphere in a frame, an 8x8x9 multiblock that only its
 * renderer (SundialRenderer, at the anchor) draws, every block of it invisible and solid. The anchor (segment 0,
 * column 0, layer 0: the back left block at the foot) holds the countdown in a {@link SundialBlockEntity}; any
 * block of it opens the control panel. Breaking one block takes the whole bomb with it.
 *
 * <p>Segments count forward along the facing, columns to the right of it, layers up.
 */
public final class SundialBlock extends HorizontalDirectionalBlock implements EntityBlock {
    // 26.3 does away with block codecs.
    //? if <26.3
    public static final MapCodec<SundialBlock> CODEC = simpleCodec(SundialBlock::new);
    public static final int SEGMENTS = 8;
    public static final int COLUMNS = 8;
    public static final int LAYERS = 9;
    public static final IntegerProperty SEGMENT = IntegerProperty.create("segment", 0, SEGMENTS - 1);
    public static final IntegerProperty COLUMN = IntegerProperty.create("column", 0, COLUMNS - 1);
    public static final IntegerProperty LAYER = IntegerProperty.create("layer", 0, LAYERS - 1);
    /** The sphere's centre above the ground, in blocks (76 px in tools/sundial.bbmodel). */
    private static final double SPHERE_CENTER_HEIGHT = 4.75;
    private static final int REMOVE_FLAGS = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;
    private static final ThreadLocal<Boolean> REMOVING = ThreadLocal.withInitial(() -> false);

    /** Opens the control panel; installed by the client at startup so this class never touches client code. */
    private static Consumer<BlockPos> panelOpener = anchor -> {};
    /** Runs every client tick for each loaded anchor: the last seconds of the countdown; installed by the client. */
    private static Consumer<SundialBlockEntity> clientTicker = entity -> {};

    public SundialBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
            .setValue(FACING, Direction.NORTH)
            .setValue(SEGMENT, 0)
            .setValue(COLUMN, 0)
            .setValue(LAYER, 0));
    }

    public static void setPanelOpener(Consumer<BlockPos> opener) {
        panelOpener = opener;
    }

    public static void setClientTicker(Consumer<SundialBlockEntity> ticker) {
        clientTicker = ticker;
    }

    //? if <26.3 {
    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }
    //?}

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    public static boolean isAnchor(BlockState state) {
        return state.getValue(SEGMENT) == 0 && state.getValue(COLUMN) == 0 && state.getValue(LAYER) == 0;
    }

    /** The block of the bomb at a segment, column and layer, for an anchor and facing. */
    public static BlockPos partAt(BlockPos anchor, Direction facing, int segment, int column, int layer) {
        return anchor.relative(facing, segment).relative(facing.getClockWise(), column).above(layer);
    }

    public static BlockPos anchorPos(BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        return pos.below(state.getValue(LAYER))
            .relative(facing.getOpposite(), state.getValue(SEGMENT))
            .relative(facing.getCounterClockWise(), state.getValue(COLUMN));
    }

    /** The middle of the sphere, where it goes off: on the axis, 4.75 blocks up. */
    public static Vec3 center(BlockPos anchor, Direction facing) {
        Direction right = facing.getClockWise();
        return new Vec3(
            anchor.getX() + 0.5 + right.getStepX() * (COLUMNS - 1) / 2.0 + facing.getStepX() * (SEGMENTS - 1) / 2.0,
            anchor.getY() + SPHERE_CENTER_HEIGHT,
            anchor.getZ() + 0.5 + right.getStepZ() * (COLUMNS - 1) / 2.0 + facing.getStepZ() * (SEGMENTS - 1) / 2.0);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos anchor = context.getClickedPos();
        Direction facing = context.getHorizontalDirection();
        Level level = context.getLevel();
        for (int segment = 0; segment < SEGMENTS; segment++) {
            for (int column = 0; column < COLUMNS; column++) {
                for (int layer = 0; layer < LAYERS; layer++) {
                    BlockPos pos = partAt(anchor, facing, segment, column, layer);
                    if (!WorldBounds.contains(level, pos) || !level.getBlockState(pos).canBeReplaced(context)) {
                        return null;
                    }
                }
            }
        }
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos anchor, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        Direction facing = state.getValue(FACING);
        for (int segment = 0; segment < SEGMENTS; segment++) {
            for (int column = 0; column < COLUMNS; column++) {
                for (int layer = 0; layer < LAYERS; layer++) {
                    if (segment == 0 && column == 0 && layer == 0) {
                        continue;
                    }
                    BlockState part = state.setValue(SEGMENT, segment).setValue(COLUMN, column).setValue(LAYER, layer);
                    level.setBlock(partAt(anchor, facing, segment, column, layer), part, Block.UPDATE_ALL);
                }
            }
        }
    }

    /** Any block of the bomb opens its control panel. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (level.isClientSide()) {
            panelOpener.accept(anchorPos(pos, state));
        }
        return Interactions.success(level);
    }

    /**
     * A redstone signal to any block of the bomb arms it, the way a wire or a lever sets off a Fat Man. The anchor
     * remembers whether the bomb is powered, so only a signal arriving arms it: disarmed from the panel with the
     * signal still on, it stays disarmed until the signal is dropped and given again.
     */
    @Override
    //? if >=1.21.2 {
    /*protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
    *///?} else {
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean isMoving) {
    //?}
        // While the bomb is being taken apart every part removed tells the rest, and each would search all 576 of
        // them for a signal: hundreds of thousands of searches in one tick.
        if (!(level instanceof ServerLevel serverLevel) || REMOVING.get()) {
            return;
        }
        BlockPos anchor = anchorPos(pos, state);
        if (level.getBlockEntity(anchor) instanceof SundialBlockEntity entity) {
            entity.onSignal(serverLevel, anyPartHasSignal(level, anchor, state.getValue(FACING)));
        }
    }

    private static boolean anyPartHasSignal(Level level, BlockPos anchor, Direction facing) {
        for (int segment = 0; segment < SEGMENTS; segment++) {
            for (int column = 0; column < COLUMNS; column++) {
                for (int layer = 0; layer < LAYERS; layer++) {
                    if (level.hasNeighborSignal(partAt(anchor, facing, segment, column, layer))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isAnchor(state) ? new SundialBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != ModBlockEntities.SUNDIAL.get()) {
            return null;
        }
        if (level.isClientSide()) {
            return (BlockEntityTicker<T>) (BlockEntityTicker<SundialBlockEntity>) (tickLevel, pos, tickState, entity) ->
                clientTicker.accept(entity);
        }
        return (BlockEntityTicker<T>) (BlockEntityTicker<SundialBlockEntity>) (tickLevel, pos, tickState, entity) ->
            entity.serverTick((ServerLevel) tickLevel);
    }

    //? if >=1.21.5 {
    /*@Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        removeOtherParts(state, level, pos);
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }
    *///?} else {
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            removeOtherParts(state, level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
    //?}

    /** One block is going away, so the rest of the bomb goes with it; removing those does not start over. */
    private void removeOtherParts(BlockState state, Level level, BlockPos pos) {
        if (REMOVING.get()) {
            return;
        }
        REMOVING.set(true);
        try {
            BlockPos anchor = anchorPos(pos, state);
            Direction facing = state.getValue(FACING);
            for (int segment = 0; segment < SEGMENTS; segment++) {
                for (int column = 0; column < COLUMNS; column++) {
                    for (int layer = 0; layer < LAYERS; layer++) {
                        BlockPos partPos = partAt(anchor, facing, segment, column, layer);
                        BlockState part = level.getBlockState(partPos);
                        if (!partPos.equals(pos) && part.is(this) && part.getValue(FACING) == facing) {
                            level.setBlock(partPos, Blocks.AIR.defaultBlockState(), REMOVE_FLAGS);
                        }
                    }
                }
            }
        } finally {
            REMOVING.remove();
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SEGMENT, COLUMN, LAYER);
    }
}
