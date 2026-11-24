package dev.atomicbombs.block;

//? if <26.3
import com.mojang.serialization.MapCodec;
import dev.atomicbombs.detonation.NukeDetonation;
import dev.atomicbombs.entity.SeekerBomb;
import dev.atomicbombs.network.PanelRequests;
import dev.atomicbombs.util.Interactions;
import java.util.function.BiConsumer;
import java.util.function.Function;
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
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Fat Man Seeker as a block: a small torpedo on its cradle, idle; in burrower mode it carries a drill
 * on its nose. Clicking it opens a control panel (like the creative Fat Man's) for its targets (players, mobs or
 * both), its mode and whether it self-destructs after a minute; the red button arms it, which turns the block into a
 * {@link SeekerBomb}.
 */
public final class SeekerBlock extends HorizontalDirectionalBlock implements Bomb {
    // 26.3 does away with block codecs.
    //? if <26.3
    public static final MapCodec<SeekerBlock> CODEC = simpleCodec(SeekerBlock::new);
    /** What it hunts, as a SeekerTarget mask: 1 players, 2 mobs. */
    public static final IntegerProperty TARGET = IntegerProperty.create("targets", 0, 3);
    /** How it gets to its target once armed; the burrower is drawn with its drill. */
    public static final EnumProperty<SeekerMode> MODE = EnumProperty.create("mode", SeekerMode.class);
    /**
     * Whether it is drawn on its cradle. A placed seeker always is; the live seeker's renderer uses the
     * cradle-less state, since a bouncing or burrowing bomb leaves its cradle behind.
     */
    public static final BooleanProperty CRADLE = BooleanProperty.create("cradle");
    /** Whether it blows wherever it is a minute after arming, or hunts until it finds a target. */
    public static final BooleanProperty SELF_DESTRUCT = BooleanProperty.create("self_destruct");

    /** The torpedo and cradle lying along the z axis, half a block high. */
    private static final VoxelShape NORTH_SOUTH = Block.box(4, 0, 0, 12, 8, 16);
    /** The same lying along the x axis. */
    private static final VoxelShape EAST_WEST = Block.box(0, 0, 4, 16, 8, 12);

    /** How much further than a player's reach the seeker may be when its panel's request arrives: none, it is one block. */
    public static final double PANEL_REACH = 1.0;

    /** A seeker with the given block properties: a bouncer on its cradle with nothing to hunt, self-destructing. */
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
        if (!PanelRequests.mayUse(player, false)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            BombPanels.open(this, pos);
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

    /** A single block, so its own anchor. */
    @Override
    public BlockPos anchor(BlockPos pos, BlockState state) {
        return pos;
    }

    /** A seeker armed leaves its block to hunt, so the block itself is never counting down. */
    @Override
    public boolean isArmed(Level level, BlockPos anchor) {
        return false;
    }

    /** Never counting down, so no seconds left. */
    @Override
    public int secondsLeft(Level level, BlockPos anchor) {
        return 0;
    }

    /** Sends it hunting as its panel is set, if the panel has something for it to hunt. */
    @Override
    public boolean arm(ServerLevel level, BlockPos anchor) {
        BlockState state = level.getBlockState(anchor);
        if (!state.is(this)) {
            return false;
        }
        SeekerTarget target = new SeekerTarget(state.getValue(TARGET));
        applyPanelRequest(level, anchor, state, target, state.getValue(MODE), state.getValue(SELF_DESTRUCT), true);
        return !target.isNone();
    }

    /** Nothing to cancel: the block is never counting down. */
    @Override
    public void disarm(ServerLevel level, BlockPos anchor) {
    }

    /** Goes off where it sits, with the blast it would have carried to its target. */
    @Override
    public void detonateNow(ServerLevel level, BlockPos anchor) {
        if (level.getBlockState(anchor).is(this)) {
            level.removeBlock(anchor, false);
            NukeDetonation.detonate(level, Vec3.atCenterOf(anchor), SeekerBomb.BLAST);
        }
    }

    /**
     * Takes a script's target (players, mobs or both), mode (by its name) and self_destruct (on or off), as the panel
     * would set them; whatever is not given stays as set.
     */
    @Override
    public void configure(ServerLevel level, BlockPos anchor, Function<String, String> settings) {
        BlockState state = level.getBlockState(anchor);
        if (!state.is(this)) {
            return;
        }
        SeekerTarget target = new SeekerTarget(state.getValue(TARGET));
        String targetName = settings.apply("target");
        if (targetName != null) {
            target = SeekerTarget.byName(targetName);
            if (target == null) {
                throw new IllegalArgumentException("no target called " + targetName);
            }
        }
        String modeName = settings.apply("mode");
        SeekerMode mode = modeName != null ? SeekerMode.byName(modeName, null) : state.getValue(MODE);
        if (mode == null) {
            throw new IllegalArgumentException("no mode called " + modeName);
        }
        String selfDestruct = settings.apply("self_destruct");
        if (selfDestruct != null && !selfDestruct.equals("on") && !selfDestruct.equals("off")) {
            throw new IllegalArgumentException("self_destruct is on or off, not " + selfDestruct);
        }
        applyPanelRequest(level, anchor, state, target, mode,
            selfDestruct != null ? selfDestruct.equals("on") : state.getValue(SELF_DESTRUCT), false);
    }

    @Override
    public void describe(Level level, BlockPos anchor, BiConsumer<String, Object> fields) {
        BlockState state = level.getBlockState(anchor);
        if (state.is(this)) {
            fields.accept("target", new SeekerTarget(state.getValue(TARGET)).name());
            fields.accept("mode", state.getValue(MODE).getSerializedName());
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
