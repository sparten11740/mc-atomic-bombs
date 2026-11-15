package dev.atomicbombs.block;

//? if <26.3
import com.mojang.serialization.MapCodec;
import dev.atomicbombs.entity.SeekerBomb;
import dev.atomicbombs.util.Interactions;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Fat Man Seeker as a block: the bomb at a quarter size on its cradle, idle; in burrower mode it carries a drill
 * on its nose. Clicking it opens a control panel (like the creative Fat Man's) for its targets (players, mobs or
 * both), its mode and whether it self-destructs after a minute; the red button arms it, which turns the block into a
 * {@link SeekerBomb}.
 */
public final class SeekerBlock extends HorizontalDirectionalBlock {
    // 26.3 does away with block codecs.
    //? if <26.3
    public static final MapCodec<SeekerBlock> CODEC = simpleCodec(SeekerBlock::new);
    /** What it hunts, as a SeekerTarget mask: 1 players, 2 mobs. */
    public static final IntegerProperty TARGET = IntegerProperty.create("targets", 0, 3);
    public static final EnumProperty<SeekerMode> MODE = EnumProperty.create("mode", SeekerMode.class);
    /**
     * Whether it is drawn on its cradle. A placed seeker always is; the live seeker's renderer uses the
     * cradle-less state, since a bouncing or burrowing bomb leaves its cradle behind.
     */
    public static final BooleanProperty CRADLE = BooleanProperty.create("cradle");
    /** Whether it blows wherever it is a minute after arming, or hunts until it finds a target. */
    public static final BooleanProperty SELF_DESTRUCT = BooleanProperty.create("self_destruct");

    private static final VoxelShape NORTH_SOUTH = Block.box(4, 0, 0, 12, 8, 16);
    private static final VoxelShape EAST_WEST = Block.box(0, 0, 4, 16, 8, 12);

    /** Opens the control panel screen; installed by the client at startup so this class never touches client code. */
    private static Consumer<BlockPos> panelOpener = pos -> {};

    public static void setPanelOpener(Consumer<BlockPos> opener) {
        panelOpener = opener;
    }

    public SeekerBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(TARGET, 0)
            .setValue(MODE, SeekerMode.BOUNCER).setValue(CRADLE, true).setValue(SELF_DESTRUCT, true));
    }

    //? if <26.3 {
    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }
    //?}

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    /** The panel opens on any click, on the client; the choices come back through SeekerPanelPayload. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (level.isClientSide()) {
            panelOpener.accept(pos);
        }
        return Interactions.success(level);
    }

    /** Applies a request from the control panel; called on the server after validation. */
    public void applyPanelRequest(
        ServerLevel level, BlockPos pos, BlockState state, SeekerTarget target, SeekerMode mode, boolean selfDestruct, boolean arm
    ) {
        BlockState updated = state.setValue(TARGET, target.mask()).setValue(MODE, mode).setValue(SELF_DESTRUCT, selfDestruct);
        if (updated != state) {
            level.setBlock(pos, updated, Block.UPDATE_ALL);
        }
        if (arm && !target.isNone()) {
            SeekerBomb.activate(level, pos, updated.getValue(FACING), target, mode, selfDestruct);
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? NORTH_SOUTH : EAST_WEST;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, TARGET, MODE, CRADLE, SELF_DESTRUCT);
    }
}
