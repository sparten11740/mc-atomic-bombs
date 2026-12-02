package dev.atomicbombs.block;

import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
//? if >=26.4
/*import net.minecraft.core.HolderGetter;*/
//? if <26.4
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
    /** What the panel is set to, always within NukeSettings' limits. */
    private NukeSettings settings = NukeSettings.DEFAULT;
    /** Seconds left on the countdown; 0 while the bomb is not armed. */
    private int remainingSeconds;

    /** The panel for the anchor at pos, set to the regular Fat Man's settings. */
    public CreativeNukeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CREATIVE_NUKE.get(), pos, state);
    }

    /** What the panel is set to. */
    public NukeSettings getSettings() {
        return settings;
    }

    /** Stores the panel's settings, clamped to their limits, and sends them to clients. */
    public void setSettings(NukeSettings settings) {
        this.settings = settings.clamped();
        sync();
    }

    /** Seconds left on the countdown; 0 while the bomb is not armed. */
    public int getRemainingSeconds() {
        return remainingSeconds;
    }

    /** Sets the countdown, never below 0, and sends it to clients. */
    public void setRemainingSeconds(int seconds) {
        this.remainingSeconds = Math.max(0, seconds);
        sync();
    }

    /** Marks the change for saving and sends it to clients, whose panel screen shows it. */
    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // The settings are saved as a child on every version, so a world moved to a newer one keeps them; a bomb saved
    // before that has them as keys of its own, read the same way.
    //? if >=1.21.6 {
    /*@Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("settings", CompoundTag.CODEC, settings.save(new CompoundTag()));
        output.putInt("remaining", remainingSeconds);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        settings = input.read("settings", CompoundTag.CODEC).map(NukeSettings::load).orElseGet(() -> new NukeSettings(
            input.getDoubleOr("yield", NukeSettings.DEFAULT.yield()), input.getIntOr("fuse", NukeSettings.DEFAULT.fuseSeconds()),
            input.getBooleanOr("fires", true), input.getBooleanOr("crater", true),
            input.getIntOr("fallout", NukeSettings.DEFAULT.falloutMinutes()), input.getBooleanOr("storm", true)).clamped());
        remainingSeconds = input.getIntOr("remaining", 0);
    }
    *///?} else {
    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("settings", settings.save(new CompoundTag()));
        tag.putInt("remaining", remainingSeconds);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        settings = NukeSettings.load(tag.contains("settings") ? tag.getCompound("settings") : tag);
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
