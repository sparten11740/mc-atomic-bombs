package dev.atomicbombs.block;

//? if <26.3
import com.mojang.serialization.MapCodec;
import dev.atomicbombs.network.PanelRequests;
import dev.atomicbombs.registry.ModBlockEntities;
import dev.atomicbombs.util.Interactions;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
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
public final class SundialBlock extends HorizontalDirectionalBlock implements EntityBlock, Bomb {
    // 26.3 does away with block codecs.
    //? if <26.3
    public static final MapCodec<SundialBlock> CODEC = simpleCodec(SundialBlock::new);
    /** The bomb's length in blocks, along its facing. */
    public static final int SEGMENTS = 8;
    /** The bomb's width in blocks. */
    public static final int COLUMNS = 8;
    /** The bomb's height in blocks. */
    public static final int LAYERS = 9;
    /** How far forward along the facing a block is from the anchor. */
    public static final IntegerProperty SEGMENT = IntegerProperty.create("segment", 0, SEGMENTS - 1);
    /** How far to the right of the anchor a block is. */
    public static final IntegerProperty COLUMN = IntegerProperty.create("column", 0, COLUMNS - 1);
    /** How far above the anchor a block is. */
    public static final IntegerProperty LAYER = IntegerProperty.create("layer", 0, LAYERS - 1);
    /** The sphere's centre above the ground, in blocks (76 px in tools/sundial.bbmodel). */
    private static final double SPHERE_CENTER_HEIGHT = 4.75;

    /** How much further than a player's reach the anchor may be: the panel opens from any block of the bomb. */
    public static final double PANEL_REACH = 13.0;
    /** Runs every client tick for each loaded anchor: the last seconds of the countdown; installed by the client. */
    private static Consumer<SundialBlockEntity> clientTicker = entity -> {};

    /** A Sundial with the given block properties, its default state the anchor facing north. */
    public SundialBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
            .setValue(FACING, Direction.NORTH)
            .setValue(SEGMENT, 0)
            .setValue(COLUMN, 0)
            .setValue(LAYER, 0));
    }

    /** Installs the client's per-tick handler for anchors; the block cannot name client classes itself. */
    public static void setClientTicker(Consumer<SundialBlockEntity> ticker) {
        clientTicker = ticker;
    }

    //? if <26.3 {
    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }
    //?}

    /** Every block is invisible: SundialRenderer draws the whole bomb at the anchor. */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public BlockPos anchor(BlockPos pos, BlockState state) {
        return anchorPos(pos, state);
    }

    @Override
    public boolean isArmed(Level level, BlockPos anchor) {
        return level.getBlockEntity(anchor) instanceof SundialBlockEntity entity && entity.isArmed();
    }

    @Override
    public int secondsLeft(Level level, BlockPos anchor) {
        return level.getBlockEntity(anchor) instanceof SundialBlockEntity entity ? entity.remainingSeconds(level.getGameTime()) : 0;
    }

    /** Once Gnomon has gone off the bomb still has to stand its last second and take Sundial with it. */
    @Override
    public boolean holdsChunk(Level level, BlockPos anchor) {
        return level.getBlockEntity(anchor) instanceof SundialBlockEntity entity && (entity.isArmed() || entity.hasFired());
    }

    @Override
    public boolean arm(ServerLevel level, BlockPos anchor) {
        if (!(level.getBlockEntity(anchor) instanceof SundialBlockEntity entity)) {
            return false;
        }
        entity.arm(level);
        return entity.isArmed();
    }

    @Override
    public void disarm(ServerLevel level, BlockPos anchor) {
        if (level.getBlockEntity(anchor) instanceof SundialBlockEntity entity) {
            entity.disarm(level);
        }
    }

    /** Another blast does not set Sundial off: only its own trigger can, armed from its panel or by redstone. */
    @Override
    public void detonateNow(ServerLevel level, BlockPos anchor) {
    }

    /** Takes a script's countdown, in seconds, as the panel's slider would; ignored while one is running. */
    @Override
    public void configure(ServerLevel level, BlockPos anchor, Function<String, String> settings) {
        String countdown = settings.apply("countdown");
        if (countdown != null && level.getBlockEntity(anchor) instanceof SundialBlockEntity entity) {
            entity.setCountdownSeconds(Integer.parseInt(countdown));
        }
    }

    /** Whether a state of a Sundial block is the anchor, the back left block at the foot. */
    public static boolean isAnchor(BlockState state) {
        return state.getValue(SEGMENT) == 0 && state.getValue(COLUMN) == 0 && state.getValue(LAYER) == 0;
    }

    /** The block of the bomb at a segment, column and layer, for an anchor and facing. */
    public static BlockPos partAt(BlockPos anchor, Direction facing, int segment, int column, int layer) {
        return anchor.relative(facing, segment).relative(facing.getClockWise(), column).above(layer);
    }

    /** One of the bomb's 576 blocks, by segment, column and layer. */
    private record Part(int segment, int column, int layer) {
        /** Every block of the bomb, the anchor first. */
        static final List<Part> ALL = all();

        /** Lists the parts, segment by segment from the back. */
        private static List<Part> all() {
            List<Part> parts = new ArrayList<>(SEGMENTS * COLUMNS * LAYERS);
            for (int segment = 0; segment < SEGMENTS; segment++) {
                for (int column = 0; column < COLUMNS; column++) {
                    for (int layer = 0; layer < LAYERS; layer++) {
                        parts.add(new Part(segment, column, layer));
                    }
                }
            }
            return List.copyOf(parts);
        }

        /** Whether this is the anchor, which holds the countdown. */
        boolean isAnchor() {
            return segment == 0 && column == 0 && layer == 0;
        }

        /** Where this part sits for a bomb with that anchor and facing. */
        BlockPos at(BlockPos anchor, Direction facing) {
            return partAt(anchor, facing, segment, column, layer);
        }

        /** The state with this part's properties set. */
        BlockState applyTo(BlockState state) {
            return state.setValue(SEGMENT, segment).setValue(COLUMN, column).setValue(LAYER, layer);
        }

        /** Whether a block is this part of a Sundial facing the given way, not a stray block of a neighbouring one. */
        boolean matches(BlockState state, Direction facing) {
            return state.getBlock() instanceof SundialBlock && state.getValue(FACING) == facing
                && state.getValue(SEGMENT) == segment && state.getValue(COLUMN) == column && state.getValue(LAYER) == layer;
        }
    }

    /** Where the anchor of the bomb a Sundial block belongs to is, worked out from that block's part. */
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
        if (!Multiblock.fits(context, Part.ALL.stream().map(part -> part.at(anchor, facing)).toList())) {
            return null;
        }
        return defaultBlockState().setValue(FACING, facing);
    }

    /** Builds the rest of the bomb round the placed anchor, and tells the anchor whether redstone already powers it. */
    @Override
    public void setPlacedBy(Level level, BlockPos anchor, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        Direction facing = state.getValue(FACING);
        // Put together in one go: each part placed would otherwise have every part already there search all 576
        // for a signal. One search once it stands is enough.
        Multiblock.rebuild(() -> {
            for (Part part : Part.ALL) {
                if (!part.isAnchor()) {
                    level.setBlock(part.at(anchor, facing), part.applyTo(state), Block.UPDATE_ALL);
                }
            }
        });
        if (level instanceof ServerLevel serverLevel && level.getBlockEntity(anchor) instanceof SundialBlockEntity entity) {
            entity.onSignal(serverLevel, anyPartHasSignal(level, anchor, facing));
        }
    }

    /** Any block of the bomb opens its control panel, for creative players. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!PanelRequests.mayUse(player, true)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            BombPanels.open(this, anchorPos(pos, state));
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
        // While the bomb is being put together or taken apart every part tells the rest, and each would search all
        // 576 of them for a signal: hundreds of thousands of searches in one tick.
        if (!(level instanceof ServerLevel serverLevel) || Multiblock.busy()) {
            return;
        }
        BlockPos anchor = anchorPos(pos, state);
        if (level.getBlockEntity(anchor) instanceof SundialBlockEntity entity) {
            // A signal can only have arrived at the part that was told; only a signal held may have gone from anywhere.
            boolean signal = level.hasNeighborSignal(pos) || entity.isPowered() && anyPartHasSignal(level, anchor, state.getValue(FACING));
            entity.onSignal(serverLevel, signal);
        }
    }

    /** Whether a redstone signal reaches any of the bomb's blocks; a search of all 576. */
    private static boolean anyPartHasSignal(Level level, BlockPos anchor, Direction facing) {
        for (Part part : Part.ALL) {
            if (level.hasNeighborSignal(part.at(anchor, facing))) {
                return true;
            }
        }
        return false;
    }

    /** Only the anchor holds the countdown. */
    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isAnchor(state) ? new SundialBlockEntity(pos, state) : null;
    }

    /** Ticks the anchor's countdown on the server, and the client's ticker on the client. */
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
        Multiblock.rebuild(() -> {
            BlockPos anchor = anchorPos(pos, state);
            Direction facing = state.getValue(FACING);
            if (level instanceof ServerLevel serverLevel) {
                SundialBlockEntity.SIREN.stop(serverLevel, BlockPos.containing(center(anchor, facing)));
            }
            for (Part part : Part.ALL) {
                BlockPos partPos = part.at(anchor, facing);
                if (!partPos.equals(pos) && part.matches(level.getBlockState(partPos), facing)) {
                    level.setBlock(partPos, Blocks.AIR.defaultBlockState(), Multiblock.REMOVE_FLAGS);
                }
            }
        });
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SEGMENT, COLUMN, LAYER);
    }
}
