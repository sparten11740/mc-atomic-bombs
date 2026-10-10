package dev.ultrasplosive.block;

import com.mojang.serialization.MapCodec;
import dev.ultrasplosive.explosion.CraterDestruction;
import dev.ultrasplosive.explosion.MushroomCloud;
import dev.ultrasplosive.sound.ModSounds;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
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
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class NukeBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<NukeBlock> CODEC = simpleCodec(NukeBlock::new);
    public static final EnumProperty<BedPart> PART = BlockStateProperties.BED_PART;
    public static final IntegerProperty FUSE = IntegerProperty.create("fuse", 0, 10);

    private static final int FUSE_SECONDS = 10;
    private static final VoxelShape NORTH_SOUTH_SHAPE = Shapes.or(
        Block.box(3, 2, 0, 13, 14, 16),
        Block.box(1, 5, 0, 15, 11, 16)
    );
    private static final VoxelShape EAST_WEST_SHAPE = Shapes.or(
        Block.box(0, 2, 3, 16, 14, 13),
        Block.box(0, 5, 1, 16, 11, 15)
    );

    public NukeBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
            .setValue(FACING, Direction.NORTH)
            .setValue(PART, BedPart.FOOT)
            .setValue(FUSE, 0));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection();
        BlockPos frontPos = context.getClickedPos().relative(facing);
        Level level = context.getLevel();
        return level.getBlockState(frontPos).canBeReplaced(context)
            && level.getWorldBorder().isWithinBounds(frontPos)
            ? defaultBlockState().setValue(FACING, facing)
            : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        BlockPos frontPos = pos.relative(state.getValue(FACING));
        level.setBlock(frontPos, state.setValue(PART, BedPart.HEAD), Block.UPDATE_ALL);
        if (!level.isClientSide && (hasIgnitionSource(level, pos) || hasIgnitionSource(level, frontPos))) {
            ignite(level, pos, state);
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
        ItemStack stack,
        BlockState state,
        Level level,
        BlockPos pos,
        Player player,
        InteractionHand hand,
        BlockHitResult hitResult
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
        BlockPos backPos = getBackPos(pos, state);
        BlockState backState = level.getBlockState(backPos);
        if (!backState.is(this) || backState.getValue(FUSE) > 0) {
            return;
        }
        setFuseOnBoth(level, backPos, backState, FUSE_SECONDS);
        level.scheduleTick(backPos, this, 20);
        level.playSound(null, backPos, ModSounds.NUKE_SIREN.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
        level.gameEvent(null, GameEvent.PRIME_FUSE, backPos);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(PART) != BedPart.FOOT || state.getValue(FUSE) == 0) {
            return;
        }

        int remaining = state.getValue(FUSE) - 1;
        if (remaining == 0) {
            detonate(level, pos, state);
            return;
        }

        setFuseOnBoth(level, pos, state, remaining);
        level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 5, 0.35, 0.15, 0.35, 0.02);
        level.scheduleTick(pos, this, 20);
    }

    private void detonate(ServerLevel level, BlockPos backPos, BlockState backState) {
        Direction facing = backState.getValue(FACING);
        BlockPos frontPos = backPos.relative(facing);
        level.setBlock(frontPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
        level.setBlock(backPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);

        double x = backPos.getX() + 0.5 + facing.getStepX() * 0.5;
        double y = backPos.getY() + 0.7;
        double z = backPos.getZ() + 0.5 + facing.getStepZ() * 0.5;
        // Vanilla handles immediate damage, knockback, sound and flash; terrain is carved in bounded batches.
        level.explode(null, x, y, z, 12.0F, Level.ExplosionInteraction.NONE);
        CraterDestruction.start(level, backPos);
        MushroomCloud.start(level, new Vec3(x, y, z));
    }

    private void setFuseOnBoth(Level level, BlockPos backPos, BlockState backState, int fuse) {
        Direction facing = backState.getValue(FACING);
        BlockPos frontPos = backPos.relative(facing);
        BlockState frontState = level.getBlockState(frontPos);
        level.setBlock(backPos, backState.setValue(FUSE, fuse), Block.UPDATE_CLIENTS);
        if (frontState.is(this)) {
            level.setBlock(frontPos, frontState.setValue(FUSE, fuse), Block.UPDATE_CLIENTS);
        }
    }

    private BlockPos getBackPos(BlockPos pos, BlockState state) {
        return state.getValue(PART) == BedPart.FOOT ? pos : pos.relative(state.getValue(FACING).getOpposite());
    }

    @Override
    protected BlockState updateShape(
        BlockState state,
        Direction direction,
        BlockState neighborState,
        LevelAccessor level,
        BlockPos pos,
        BlockPos neighborPos
    ) {
        Direction partnerDirection = state.getValue(PART) == BedPart.FOOT
            ? state.getValue(FACING)
            : state.getValue(FACING).getOpposite();
        if (direction == partnerDirection) {
            return neighborState.is(this) && neighborState.getValue(PART) != state.getValue(PART)
                ? state
                : Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        /*  */if (!level.isClientSide) {
            boolean front = state.getValue(PART) == BedPart.HEAD;
            BlockPos partnerPos = pos.relative(front ? state.getValue(FACING).getOpposite() : state.getValue(FACING));
            BlockState partnerState = level.getBlockState(partnerPos);
            if (partnerState.is(this) && partnerState.getValue(PART) != state.getValue(PART)) {
                // The foot owns the loot. Breaking the head must drop it before the foot disappears.
                if (front && !player.isCreative()) {
                    Block.dropResources(partnerState, level, partnerPos, null, player, player.getMainHandItem());
                }
                level.setBlock(partnerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                if (player.isCreative()) {
                    level.levelEvent(player, 2001, partnerPos, Block.getId(partnerState));
                }
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z
            ? NORTH_SOUTH_SHAPE
            : EAST_WEST_SHAPE;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART, FUSE);
    }
}
