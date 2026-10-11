package dev.ultrasplosive.block;

import com.mojang.serialization.MapCodec;
import dev.ultrasplosive.explosion.BlastAftereffects;
import dev.ultrasplosive.explosion.BlastEffects;
import dev.ultrasplosive.explosion.BlastFires;
import dev.ultrasplosive.explosion.CraterDestruction;
import dev.ultrasplosive.explosion.FalloutGeiger;
import dev.ultrasplosive.explosion.MushroomCloud;
import dev.ultrasplosive.sound.ModSounds;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class NukeBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<NukeBlock> CODEC = simpleCodec(NukeBlock::new);
    public static final IntegerProperty SEGMENT = IntegerProperty.create("segment", 0, 3);
    public static final BooleanProperty RIGHT = BooleanProperty.create("right");
    public static final BooleanProperty UPPER = BooleanProperty.create("upper");
    public static final IntegerProperty FUSE = IntegerProperty.create("fuse", 0, 10);

    private static final int FUSE_SECONDS = 10;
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
            .setValue(FUSE, 0));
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
        return defaultBlockState().setValue(FACING, facing);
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
                    level.setBlock(part, state.setValue(SEGMENT, segment)
                        .setValue(RIGHT, side == 1).setValue(UPPER, layer == 1), Block.UPDATE_ALL);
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
        if (!level.isClientSide && state.getValue(FUSE) == 0 && hasIgnitionSource(level, pos)) {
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

    @Override
    public void onCaughtFire(BlockState state, Level level, BlockPos pos, @Nullable Direction face, @Nullable LivingEntity igniter) {
        ignite(level, pos, state);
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
        setFuse(level, anchor, anchorState.getValue(FACING), FUSE_SECONDS);
        level.scheduleTick(anchor, this, 20);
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
        if (state.getValue(SEGMENT) != 0 || state.getValue(RIGHT) || state.getValue(UPPER) || state.getValue(FUSE) == 0) {
            return;
        }
        int remaining = state.getValue(FUSE) - 1;
        if (remaining == 0) {
            detonate(level, pos, state);
            return;
        }
        setFuse(level, pos, state.getValue(FACING), remaining);
        level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.9, pos.getZ() + 0.5,
            8, 0.7, 0.2, 0.7, 0.02);
        level.scheduleTick(pos, this, 20);
    }

    private void detonate(ServerLevel level, BlockPos anchor, BlockState state) {
        Direction facing = state.getValue(FACING);
        level.setBlock(anchor, Blocks.AIR.defaultBlockState(), REMOVE_FLAGS);
        double x = anchor.getX() + 0.5 + facing.getClockWise().getStepX() * 0.5 + facing.getStepX() * 1.5;
        double y = anchor.getY() + 1.0;
        double z = anchor.getZ() + 0.5 + facing.getClockWise().getStepZ() * 0.5 + facing.getStepZ() * 1.5;
        BlastEffects.trigger(level, new Vec3(x, y, z));
                level.explode(null, null, null, x, y, z, 12.0F, false, Level.ExplosionInteraction.NONE,
                    ParticleTypes.EXPLOSION, ParticleTypes.EXPLOSION_EMITTER, ModSounds.NUKE_BLAST);
        BlockPos center = BlockPos.containing(x, y, z);
        BlastAftereffects.start(level, new Vec3(x, y, z));
        CraterDestruction.start(level, center);
        BlastFires.start(level, center);
        MushroomCloud.start(level, new Vec3(x, y, z));
        FalloutGeiger.start(level, new Vec3(x, y, z));
    }

    private static BlockPos partPos(BlockPos anchor, Direction facing, int segment, boolean right, boolean upper) {
        return anchor.relative(facing, segment).relative(facing.getClockWise(), right ? 1 : 0)
            .above(upper ? 1 : 0);
    }

    private static BlockPos anchorPos(BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        return pos.below(state.getValue(UPPER) ? 1 : 0)
            .relative(facing.getOpposite(), state.getValue(SEGMENT))
            .relative(facing.getCounterClockWise(), state.getValue(RIGHT) ? 1 : 0);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && !player.isCreative()
            && (state.getValue(SEGMENT) != 0 || state.getValue(RIGHT) || state.getValue(UPPER))) {
            BlockPos anchor = anchorPos(pos, state);
            BlockState anchorState = level.getBlockState(anchor);
            if (anchorState.is(this)) {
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
                                    level.setBlock(part, Blocks.AIR.defaultBlockState(), REMOVE_FLAGS);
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

    private static void stopSiren(ServerLevel level, BlockPos anchor) {
        ClientboundStopSoundPacket packet = new ClientboundStopSoundPacket(ModSounds.NUKE_SIREN.get().getLocation(), SoundSource.BLOCKS);
        for (ServerPlayer player : level.players()) {
            if (player.position().distanceToSqr(anchor.getCenter()) <= 128.0 * 128.0) {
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
        builder.add(FACING, SEGMENT, RIGHT, UPPER, FUSE);
    }
}
