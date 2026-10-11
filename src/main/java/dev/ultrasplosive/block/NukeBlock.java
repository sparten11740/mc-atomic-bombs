package dev.ultrasplosive.block;

import com.mojang.serialization.MapCodec;
import dev.ultrasplosive.explosion.NukeDetonation;
import dev.ultrasplosive.explosion.NukeSettings;
import dev.ultrasplosive.sound.ModSounds;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class NukeBlock extends HorizontalDirectionalBlock implements SimpleWaterloggedBlock {
    public static final MapCodec<NukeBlock> CODEC = simpleCodec(NukeBlock::new);
    public static final IntegerProperty SEGMENT = IntegerProperty.create("segment", 0, 3);
    public static final BooleanProperty RIGHT = BooleanProperty.create("right");
    public static final BooleanProperty UPPER = BooleanProperty.create("upper");
    public static final IntegerProperty FUSE = IntegerProperty.create("fuse", 0, 10);
    /**
     * Set on the anchor when the lever cancelled a countdown while its trigger (a redstone signal, fire) was still
     * present. Passive ignition stays suppressed until that trigger goes away, so the bomb does not re-arm itself
     * on the next block update; the lever, flint and steel and explosions always arm it.
     */
    public static final BooleanProperty SAFE = BooleanProperty.create("safe");
    /** Each part is waterlogged on its own, so a bomb on a shoreline is wet only where it sits in water. */
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    /** The display has panels for 1..10, so the FUSE property never shows more than that. */
    static final int FUSE_DISPLAY_MAX = 10;
    /** Projectiles at least this fast (blocks per tick) count as shells; arrows top out around 3. */
    private static final double SHELL_SPEED = 3.5;
    private static final int REMOVE_FLAGS = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;
    private static final ThreadLocal<Boolean> REMOVING = ThreadLocal.withInitial(() -> false);
    // The casing is 27.5 px across and sits on a cradle that reaches the ground, so each half-tile is solid from
    // the floor up, inset 2 px on the outer side, and the upper tiles stop just above the casing's top.
    private static final VoxelShape WEST_LOWER = Block.box(2, 0, 0, 16, 16, 16);
    private static final VoxelShape EAST_LOWER = Block.box(0, 0, 0, 14, 16, 16);
    private static final VoxelShape NORTH_LOWER = Block.box(0, 0, 2, 16, 16, 16);
    private static final VoxelShape SOUTH_LOWER = Block.box(0, 0, 0, 16, 16, 14);
    private static final VoxelShape WEST_UPPER = Block.box(2, 0, 0, 16, 15, 16);
    private static final VoxelShape EAST_UPPER = Block.box(0, 0, 0, 14, 15, 16);
    private static final VoxelShape NORTH_UPPER = Block.box(0, 0, 2, 16, 15, 16);
    private static final VoxelShape SOUTH_UPPER = Block.box(0, 0, 0, 16, 15, 14);

    public NukeBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
            .setValue(FACING, Direction.NORTH)
            .setValue(SEGMENT, 0)
            .setValue(RIGHT, false)
            .setValue(UPPER, false)
            .setValue(FUSE, 0)
            .setValue(SAFE, false)
            .setValue(WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos anchor = context.getClickedPos();
        Direction facing = context.getHorizontalDirection();
        Level level = context.getLevel();
        for (int segment = 0; segment < 4; segment++) {
            for (int side = 0; side < 2; side++) {
                for (int layer = 0; layer < 2; layer++) {
                    BlockPos part = partPos(anchor, facing, segment, side == 1, layer == 1);
                    if (!level.getWorldBorder().isWithinBounds(part)
                        || part.getY() < level.getMinBuildHeight()
                        || part.getY() >= level.getMaxBuildHeight()
                        || !level.getBlockState(part).canBeReplaced(context)) {
                        return null;
                    }
                }
            }
        }
        return defaultBlockState().setValue(FACING, facing)
            .setValue(WATERLOGGED, level.getFluidState(anchor).isSourceOfType(Fluids.WATER));
    }

    @Override
    public void setPlacedBy(Level level, BlockPos anchor, BlockState state, LivingEntity placer, ItemStack stack) {
        Direction facing = state.getValue(FACING);
        for (int segment = 0; segment < 4; segment++) {
            for (int side = 0; side < 2; side++) {
                for (int layer = 0; layer < 2; layer++) {
                    if (segment == 0 && side == 0 && layer == 0) {
                        continue;
                    }
                    BlockPos part = partPos(anchor, facing, segment, side == 1, layer == 1);
                    // Only still water: a part in a flowing stream would turn into a source block when removed.
                    boolean inWater = level.getFluidState(part).isSourceOfType(Fluids.WATER);
                    level.setBlock(part, state.setValue(SEGMENT, segment)
                        .setValue(RIGHT, side == 1).setValue(UPPER, layer == 1).setValue(WATERLOGGED, inWater), Block.UPDATE_ALL);
                }
            }
        }
        if (!level.isClientSide) {
            for (int segment = 0; segment < 4; segment++) {
                for (int side = 0; side < 2; side++) {
                    for (int layer = 0; layer < 2; layer++) {
                        if (hasIgnitionSource(level, partPos(anchor, facing, segment, side == 1, layer == 1))) {
                            ignite(level, anchor, state);
                            return;
                        }
                    }
                }
            }
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean isMoving) {
        if (level.isClientSide) {
            return;
        }
        BlockPos anchor = anchorPos(pos, state);
        BlockState anchorState = level.getBlockState(anchor);
        if (!anchorState.is(this)) {
            return;
        }
        if (anchorState.getValue(SAFE)) {
            // A manual disarm holds until whatever was still triggering the bomb has gone away.
            if (!anyPartHasIgnitionSource(level, anchor, anchorState.getValue(FACING))) {
                level.setBlock(anchor, anchorState.setValue(SAFE, false), Block.UPDATE_CLIENTS);
            }
            return;
        }
        if (state.getValue(FUSE) == 0 && hasIgnitionSource(level, pos)) {
            ignite(level, pos, state);
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(
        ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult
    ) {
        if (!stack.is(Items.FLINT_AND_STEEL) && !stack.is(Items.FIRE_CHARGE)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
        }
        if (state.getValue(FUSE) == 0) {
            ignite(level, pos, state);
            Item item = stack.getItem();
            if (stack.is(Items.FLINT_AND_STEEL)) {
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            } else {
                stack.consume(1, player);
            }
            player.awardStat(Stats.ITEM_USED.get(item));
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * The arming lever on the console on top of the tail box. Throwing it (right-click with an empty hand or any
     * non-igniter item) starts the countdown; throwing it again cancels a running countdown no matter what started
     * it. Nothing else on the bomb reacts to a bare click, so brushing past it cannot arm it by accident.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!isArmingConsoleHit(state, pos, hitResult.getLocation())) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            if (state.getValue(FUSE) == 0) {
                level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.7F, 0.5F);
                ignite(level, pos, state);
            } else {
                level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.7F, 0.7F);
                level.playSound(null, pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.6F, 1.2F);
                disarm(level, pos, state);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Cancels a running countdown. Keeps passive triggers suppressed while whatever started it is still there. */
    void disarm(Level level, BlockPos pos, BlockState state) {
        BlockPos anchor = anchorPos(pos, state);
        BlockState anchorState = level.getBlockState(anchor);
        if (!anchorState.is(this) || anchorState.getValue(FUSE) == 0) {
            return;
        }
        Direction facing = anchorState.getValue(FACING);
        setRemainingSeconds(level, anchor, facing, 0);
        anchorState = level.getBlockState(anchor);
        level.setBlock(anchor, anchorState.setValue(SAFE, anyPartHasIgnitionSource(level, anchor, facing)), Block.UPDATE_CLIENTS);
        if (level instanceof ServerLevel serverLevel) {
            stopSiren(serverLevel, anchor);
        }
    }

    private boolean anyPartHasIgnitionSource(Level level, BlockPos anchor, Direction facing) {
        for (int segment = 0; segment < 4; segment++) {
            for (int side = 0; side < 2; side++) {
                for (int layer = 0; layer < 2; layer++) {
                    if (hasIgnitionSource(level, partPos(anchor, facing, segment, side == 1, layer == 1))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Whether a hit lands on the arming console: the breaker box on the right side of the tail box, which the model
     * places at x 27..29, y 12..23, z -6.5..1.5 in model space (nose toward -z, the anchor block at the origin).
     * The hit is converted into that frame for any facing, with a little slack so the lever handle counts too.
     */
    static boolean isArmingConsoleHit(BlockState state, BlockPos pos, Vec3 hit) {
        if (!state.getValue(RIGHT) || state.getValue(SEGMENT) > 1) {
            return false;
        }
        Direction facing = state.getValue(FACING);
        Direction right = facing.getClockWise();
        Vec3 offset = hit.subtract(pos.getCenter());
        double modelX = 8 + 16 * (offset.x * right.getStepX() + offset.z * right.getStepZ()) + 16;
        double modelY = 8 + 16 * offset.y + (state.getValue(UPPER) ? 16 : 0);
        double modelZ = 8 - 16 * (offset.x * facing.getStepX() + offset.z * facing.getStepZ()) - 16 * state.getValue(SEGMENT);
        return modelX >= 26.5 && modelY >= 11.5 && modelY <= 23.5 && modelZ >= -7 && modelZ <= 2;
    }

    @Override
    public void onCaughtFire(BlockState state, Level level, BlockPos pos, @Nullable Direction face, @Nullable LivingEntity igniter) {
        ignite(level, pos, state);
    }

    /**
     * Like TNT, a burning projectile arms the bomb. Anything heavy and fast, a cannon shell rather than an arrow,
     * sets it off outright.
     */
    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        BlockPos pos = hit.getBlockPos();
        double speed = projectile.getDeltaMovement().length();
        // Wider than a trident (exactly 0.5) or faster than any arrow: that is ordnance.
        boolean heavy = projectile.getBbWidth() > 0.5F || speed >= SHELL_SPEED;
        if (heavy) {
            detonateNow(serverLevel, pos, state);
        } else if (projectile.isOnFire()) {
            ignite(level, pos, state);
        }
    }

    private boolean hasIgnitionSource(Level level, BlockPos pos) {
        if (level.hasNeighborSignal(pos)) {
            return true;
        }
        for (Direction direction : Direction.values()) {
            BlockPos neighbor = pos.relative(direction);
            if (level.getBlockState(neighbor).getBlock() instanceof BaseFireBlock
                || level.getFluidState(neighbor).is(FluidTags.LAVA)) {
                return true;
            }
        }
        return false;
    }

    void ignite(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide) {
            return;
        }
        BlockPos anchor = anchorPos(pos, state);
        BlockState anchorState = level.getBlockState(anchor);
        if (!anchorState.is(this) || anchorState.getValue(FUSE) > 0 || !isComplete(level, anchor, anchorState.getValue(FACING))) {
            return;
        }
        if (anchorState.getValue(SAFE)) {
            level.setBlock(anchor, anchorState.setValue(SAFE, false), Block.UPDATE_CLIENTS);
        }
        setRemainingSeconds(level, anchor, anchorState.getValue(FACING), settings(level, anchor).fuseSeconds());
        // A countdown cancelled and restarted within the same second still has its old tick pending; a second
        // chain would make the fuse count twice as fast.
        if (!level.getBlockTicks().hasScheduledTick(anchor, this)) {
            level.scheduleTick(anchor, this, 20);
        }
        level.playSound(null, anchor, ModSounds.NUKE_SIREN.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
        level.gameEvent(null, GameEvent.PRIME_FUSE, anchor);
    }

    private boolean isComplete(Level level, BlockPos anchor, Direction facing) {
        for (int segment = 0; segment < 4; segment++) {
            for (int side = 0; side < 2; side++) {
                for (int layer = 0; layer < 2; layer++) {
                    BlockState part = level.getBlockState(partPos(anchor, facing, segment, side == 1, layer == 1));
                    if (!part.is(this) || part.getValue(FACING) != facing
                        || part.getValue(SEGMENT) != segment || part.getValue(RIGHT) != (side == 1)
                        || part.getValue(UPPER) != (layer == 1)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private void setFuse(Level level, BlockPos anchor, Direction facing, int fuse) {
        for (int segment = 0; segment < 4; segment++) {
            for (int side = 0; side < 2; side++) {
                for (int layer = 0; layer < 2; layer++) {
                    BlockPos part = partPos(anchor, facing, segment, side == 1, layer == 1);
                    BlockState partState = level.getBlockState(part);
                    if (partState.is(this)) {
                        level.setBlock(part, partState.setValue(FUSE, fuse), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!isAnchor(state) || state.getValue(FUSE) == 0) {
            return;
        }
        int remaining = remainingSeconds(level, pos, state) - 1;
        if (remaining <= 0) {
            detonate(level, pos, state);
            return;
        }
        setRemainingSeconds(level, pos, state.getValue(FACING), remaining);
        if (state.getValue(WATERLOGGED)) {
            // Under water the armed bomb vents bubbles instead of smoke.
            Direction facing = state.getValue(FACING);
            double x = pos.getX() + 0.5 + facing.getClockWise().getStepX() * 0.5 + facing.getStepX() * 1.5;
            double z = pos.getZ() + 0.5 + facing.getClockWise().getStepZ() * 0.5 + facing.getStepZ() * 1.5;
            level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, x, pos.getY() + 1.9, z, 24, 1.2, 0.6, 1.2, 0.05);
        } else {
            level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.9, pos.getZ() + 0.5,
                8, 0.7, 0.2, 0.7, 0.02);
        }
        level.scheduleTick(pos, this, 20);
    }

    /**
     * Sympathetic detonation: a bomb caught in another blast goes off at once, countdown or not. Incomplete
     * assemblies are left alone (there is nothing to detonate).
     */
    public void detonateNow(ServerLevel level, BlockPos pos, BlockState state) {
        BlockPos anchor = anchorPos(pos, state);
        BlockState anchorState = level.getBlockState(anchor);
        if (!anchorState.is(this) || !isComplete(level, anchor, anchorState.getValue(FACING))) {
            return;
        }
        if (anchorState.getValue(FUSE) > 0) {
            stopSiren(level, anchor);
        }
        detonate(level, anchor, anchorState);
    }

    private void detonate(ServerLevel level, BlockPos anchor, BlockState state) {
        Direction facing = state.getValue(FACING);
        // Read the settings before the anchor (and any block entity holding them) is removed.
        NukeSettings settings = settings(level, anchor);
        level.setBlock(anchor, leftBehind(state), REMOVE_FLAGS);
        double x = anchor.getX() + 0.5 + facing.getClockWise().getStepX() * 0.5 + facing.getStepX() * 1.5;
        double y = anchor.getY() + 1.0;
        double z = anchor.getZ() + 0.5 + facing.getClockWise().getStepZ() * 0.5 + facing.getStepZ() * 1.5;
        NukeDetonation.detonate(level, new Vec3(x, y, z), settings);
    }

    /** How this bomb detonates. The regular Fat Man is fixed; the creative one reads its control panel. */
    protected NukeSettings settings(Level level, BlockPos anchor) {
        return NukeSettings.DEFAULT;
    }

    /**
     * Seconds left on the countdown. The regular bomb keeps it in the FUSE property, which also drives the
     * display; bombs with longer fuses keep the real count elsewhere and only mirror the last ten seconds.
     */
    protected int remainingSeconds(Level level, BlockPos anchor, BlockState anchorState) {
        return anchorState.getValue(FUSE);
    }

    protected void setRemainingSeconds(Level level, BlockPos anchor, Direction facing, int seconds) {
        setFuse(level, anchor, facing, Math.min(seconds, FUSE_DISPLAY_MAX));
    }

    private static BlockPos partPos(BlockPos anchor, Direction facing, int segment, boolean right, boolean upper) {
        return anchor.relative(facing, segment).relative(facing.getClockWise(), right ? 1 : 0)
            .above(upper ? 1 : 0);
    }

    public static boolean isAnchor(BlockState state) {
        return state.getValue(SEGMENT) == 0 && !state.getValue(RIGHT) && !state.getValue(UPPER);
    }

    static BlockPos anchorPos(BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        return pos.below(state.getValue(UPPER) ? 1 : 0)
            .relative(facing.getOpposite(), state.getValue(SEGMENT))
            .relative(facing.getCounterClockWise(), state.getValue(RIGHT) ? 1 : 0);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && !player.isCreative() && !isAnchor(state)) {
            BlockPos anchor = anchorPos(pos, state);
            BlockState anchorState = level.getBlockState(anchor);
            // Only this bomb's own anchor pays out: a stray part must not drop the item for a neighbouring bomb
            // whose anchor happens to sit where this part's anchor would be.
            if (anchorState.is(this) && isAnchor(anchorState) && anchorState.getValue(FACING) == state.getValue(FACING)) {
                Block.dropResources(anchorState, level, anchor, null, player, player.getMainHandItem());
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !REMOVING.get()) {
            REMOVING.set(true);
            try {
                BlockPos anchor = anchorPos(pos, state);
                if (state.getValue(FUSE) > 0 && level instanceof ServerLevel serverLevel) {
                    stopSiren(serverLevel, anchor);
                }
                Direction facing = state.getValue(FACING);
                for (int segment = 0; segment < 4; segment++) {
                    for (int side = 0; side < 2; side++) {
                        for (int layer = 0; layer < 2; layer++) {
                            BlockPos part = partPos(anchor, facing, segment, side == 1, layer == 1);
                            if (!part.equals(pos)) {
                                BlockState partState = level.getBlockState(part);
                                if (partState.is(this) && partState.getValue(FACING) == facing
                                    && partState.getValue(SEGMENT) == segment && partState.getValue(RIGHT) == (side == 1)
                                    && partState.getValue(UPPER) == (layer == 1)) {
                                    level.setBlock(part, leftBehind(partState), REMOVE_FLAGS);
                                }
                            }
                        }
                    }
                }
            } finally {
                REMOVING.remove();
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** What a removed part leaves: the water it was sitting in, or air. */
    private static BlockState leftBehind(BlockState part) {
        return part.getValue(WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState updateShape(
        BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos
    ) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    private static void stopSiren(ServerLevel level, BlockPos anchor) {
        ClientboundStopSoundPacket packet = new ClientboundStopSoundPacket(ModSounds.NUKE_SIREN.get().getLocation(), SoundSource.BLOCKS);
        for (ServerPlayer player : level.players()) {
            if (player.position().distanceToSqr(anchor.getCenter()) <= ModSounds.SIREN_RANGE * ModSounds.SIREN_RANGE) {
                player.connection.send(packet);
            }
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        boolean right = state.getValue(RIGHT);
        boolean upper = state.getValue(UPPER);
        if (facing.getAxis() == Direction.Axis.Z) {
            boolean east = (facing == Direction.NORTH) == right;
            return upper ? (east ? EAST_UPPER : WEST_UPPER) : (east ? EAST_LOWER : WEST_LOWER);
        }
        boolean south = (facing == Direction.EAST) == right;
        return upper ? (south ? SOUTH_UPPER : NORTH_UPPER) : (south ? SOUTH_LOWER : NORTH_LOWER);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SEGMENT, RIGHT, UPPER, FUSE, SAFE, WATERLOGGED);
    }
}
