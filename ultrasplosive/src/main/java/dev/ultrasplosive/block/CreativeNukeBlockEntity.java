package dev.ultrasplosive.block;

import dev.ultrasplosive.detonation.NukeSettings;
import dev.ultrasplosive.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
//? if >=1.21.6 {
/*import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
*///?}

/**
 * Lives in the anchor block of a creative Fat Man. Holds the control panel's settings and the real countdown,
 * which can run longer than the ten seconds the FUSE property can show. Synced to clients so the panel screen
 * can display the current state.
 */
public class CreativeNukeBlockEntity extends BlockEntity {
    private NukeSettings settings = NukeSettings.DEFAULT;
    private int remainingSeconds;

    public CreativeNukeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CREATIVE_NUKE.get(), pos, state);
    }

    public NukeSettings getSettings() {
        return settings;
    }

    public void setSettings(NukeSettings settings) {
        this.settings = settings.clamped();
        sync();
    }

    public int getRemainingSeconds() {
        return remainingSeconds;
    }

    public void setRemainingSeconds(int seconds) {
        this.remainingSeconds = Math.max(0, seconds);
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    //? if >=1.21.6 {
    /*// Values are read and written through the level's value storage; the settings keep their NBT form as a child.
    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("settings", CompoundTag.CODEC, settings.save(new CompoundTag()));
        output.putInt("remaining", remainingSeconds);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        settings = input.read("settings", CompoundTag.CODEC).map(NukeSettings::load).orElse(NukeSettings.DEFAULT);
        remainingSeconds = input.getIntOr("remaining", 0);
    }
    *///?} else {
    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        settings.save(tag);
        tag.putInt("remaining", remainingSeconds);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        settings = NukeSettings.load(tag);
        remainingSeconds = tag.getInt("remaining");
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
