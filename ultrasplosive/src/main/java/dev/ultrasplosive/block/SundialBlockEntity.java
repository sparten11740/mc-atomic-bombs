package dev.ultrasplosive.block;

import dev.ultrasplosive.detonation.SundialDetonation;
import dev.ultrasplosive.registry.ModBlockEntities;
import dev.ultrasplosive.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
//? if >=1.21.6 {
/*import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
*///?}

/**
 * Sundial's countdown, in its anchor block. Armed, it holds the game time it goes off at, which the client reads to
 * spin the rings faster and faster; the siren sounds over the whole countdown.
 */
public final class SundialBlockEntity extends BlockEntity {
    /** A minute: long enough to watch it wind up, and to think better of it. */
    public static final int COUNTDOWN_TICKS = 20 * 60;
    /** The siren clip's length; it starts again each time it ends. */
    private static final int SIREN_PERIOD_TICKS = 20 * 20;
    /** Heard well beyond a Fat Man's siren: the volume stretches its range past the 512 blocks sounds.json gives it. */
    private static final float SIREN_VOLUME = 4.0F;

    /** Game time Sundial goes off at; 0 while it is safe. */
    private long detonatesAt;

    public SundialBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SUNDIAL.get(), pos, state);
    }

    public boolean isArmed() {
        return detonatesAt > 0;
    }

    /** Ticks left on the countdown at a game time; 0 while safe. */
    public long remainingTicks(long gameTime) {
        return isArmed() ? Math.max(0, detonatesAt - gameTime) : 0;
    }

    public void arm(ServerLevel level) {
        if (isArmed()) {
            return;
        }
        detonatesAt = level.getGameTime() + COUNTDOWN_TICKS;
        keepLoaded(level, true);
        sync();
    }

    public void disarm(ServerLevel level) {
        if (!isArmed()) {
            return;
        }
        detonatesAt = 0;
        keepLoaded(level, false);
        sync();
        SundialDetonation.stopSiren(level, Vec3.atCenterOf(worldPosition));
    }

    /** Armed, Sundial keeps its own chunk loaded: walking away does not stop the countdown. */
    private void keepLoaded(ServerLevel level, boolean loaded) {
        keepLoaded(level, worldPosition, loaded);
    }

    static void keepLoaded(ServerLevel level, BlockPos anchor, boolean loaded) {
        level.setChunkForced(SectionPos.blockToSectionCoord(anchor.getX()), SectionPos.blockToSectionCoord(anchor.getZ()), loaded);
    }

    void serverTick(ServerLevel level) {
        if (!isArmed()) {
            return;
        }
        long remaining = detonatesAt - level.getGameTime();
        if (remaining <= 0) {
            detonate(level);
            return;
        }
        if ((COUNTDOWN_TICKS - remaining) % SIREN_PERIOD_TICKS == 0) {
            Vec3 center = center();
            level.playSound(null, center.x, center.y, center.z, ModSounds.SUNDIAL_SIREN.holder(), SoundSource.BLOCKS, SIREN_VOLUME, 1.0F);
        }
    }

    private void detonate(ServerLevel level) {
        Vec3 center = center();
        detonatesAt = 0;
        keepLoaded(level, false);
        // The bomb goes up with everything else; the blast is the rest of it.
        level.setBlock(worldPosition, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        SundialDetonation.detonate(level, center);
    }

    private Vec3 center() {
        return SundialBlock.center(worldPosition, getBlockState().getValue(SundialBlock.FACING));
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    //? if >=1.21.6 {
    /*@Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putLong("detonatesAt", detonatesAt);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        detonatesAt = input.getLongOr("detonatesAt", 0L);
    }
    *///?} else {
    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("detonatesAt", detonatesAt);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        detonatesAt = tag.getLong("detonatesAt");
    }
    //?}

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
