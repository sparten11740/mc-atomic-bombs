package dev.atomicbombs.block;

import dev.atomicbombs.detonation.BlastChunks;
import dev.atomicbombs.detonation.SundialDetonation;
import dev.atomicbombs.detonation.SundialPanic;
import dev.atomicbombs.registry.ModBlockEntities;
import dev.atomicbombs.registry.ModSounds;
import net.minecraft.core.BlockPos;
//? if >=26.4
/*import net.minecraft.core.HolderGetter;*/
//? if <26.4
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
//? if >=1.21.6 {
/*import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
*///?}

/**
 * Sundial's countdown, in its anchor block: how long it runs, set from the panel, and once armed the game time it goes
 * off at, which the client reads to spin the rings faster and faster and show the seconds left; the siren sounds over
 * the whole countdown.
 */
public final class SundialBlockEntity extends BlockEntity {
    /** The shortest countdown the panel can set, in seconds. */
    public static final int MIN_COUNTDOWN_SECONDS = 10;
    /**
     * The longest countdown, and the one a new Sundial is set to: a minute is long enough to watch it wind up, and to
     * think better of it.
     */
    public static final int MAX_COUNTDOWN_SECONDS = 60;
    /** The Fat Man's ten-second siren at Sundial's lower pitch; it starts again each time it ends. */
    private static final int SIREN_PERIOD_TICKS = 235;
    /** Heard at full strength well beyond a Fat Man's siren: the volume stretches how slowly it fades with distance. */
    private static final float SIREN_VOLUME = 4.0F;
    /** The siren, sounding from the middle of the sphere over the whole countdown. */
    static final BombSiren SIREN = new BombSiren(ModSounds.SUNDIAL_SIREN, SIREN_VOLUME, SundialDetonation.SIREN_RANGE);

    /** Game time Sundial goes off at; 0 while it is safe. */
    private long detonatesAt;
    /**
     * Game time Gnomon went off at, while the bomb still stands, lit up by it, for the second before Sundial follows
     * and takes it; 0 otherwise.
     */
    private long firedAt;
    /** How long the countdown runs once armed, however it is armed; only changed while safe. */
    private int countdownSeconds = MAX_COUNTDOWN_SECONDS;
    /** Whether any block of the bomb had a redstone signal when last told; only a signal arriving arms it. */
    private boolean powered;

    /** The countdown for the anchor at pos, safe and set to the longest. */
    public SundialBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SUNDIAL.get(), pos, state);
    }

    /** Whether the countdown is running. */
    public boolean isArmed() {
        return detonatesAt > 0;
    }

    /** Whether any block of the bomb had a redstone signal when last told. */
    public boolean isPowered() {
        return powered;
    }

    /** Whether Gnomon has gone off and the bomb is standing out its last second. */
    public boolean hasFired() {
        return firedAt > 0;
    }

    /** Whole seconds left on the countdown at a game time, rounded up as the displays show them; 0 while safe. */
    public int remainingSeconds(long gameTime) {
        return (int) ((remainingTicks(gameTime) + 19) / 20);
    }

    /** Ticks left on the countdown at a game time; 0 while safe. */
    public long remainingTicks(long gameTime) {
        return isArmed() ? Math.max(0, detonatesAt - gameTime) : 0;
    }

    /** How long the countdown runs once armed, in seconds, as the panel shows it. */
    public int countdownSeconds() {
        return countdownSeconds;
    }

    /** How long the countdown runs, or ran from its start if armed. */
    public int countdownTicks() {
        return countdownSeconds * 20;
    }

    /** Sets how long the countdown will run; ignored while one is running. */
    public void setCountdownSeconds(int seconds) {
        if (isArmed() || hasFired()) {
            return;
        }
        int clamped = Math.clamp(seconds, MIN_COUNTDOWN_SECONDS, MAX_COUNTDOWN_SECONDS);
        if (clamped != countdownSeconds) {
            countdownSeconds = clamped;
            sync();
        }
    }

    /** Starts the countdown, unless it is running or the bomb has gone off. */
    public void arm(ServerLevel level) {
        if (isArmed() || hasFired()) {
            return;
        }
        detonatesAt = level.getGameTime() + countdownTicks();
        BlastChunks.holdFuse(level, worldPosition, SundialDetonation.BLAST);
        SIREN.sound(level, sirenAt());
        level.gameEvent(null, GameEvent.PRIME_FUSE, worldPosition);
        sync();
    }

    /** The bomb's redstone state after a neighbour changed: a signal arriving arms it; one held does nothing more. */
    public void onSignal(ServerLevel level, boolean signal) {
        if (signal && !powered) {
            arm(level);
        }
        if (signal != powered) {
            powered = signal;
            setChanged();
        }
    }

    /** Stops the countdown, if it is running. */
    public void disarm(ServerLevel level) {
        if (!isArmed()) {
            return;
        }
        detonatesAt = 0;
        sync();
        SIREN.stop(level, sirenAt());
    }

    /** Counts down, renews the chunk ticket, replays the siren and sends the animals running; then the blast. */
    void serverTick(ServerLevel level) {
        if (hasFired()) {
            if (level.getGameTime() >= firedAt + SundialDetonation.SECONDARY_DELAY_TICKS) {
                // Sundial follows Gnomon, and the bomb goes up with everything else; the blast is the rest of it.
                level.setBlock(worldPosition, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
            return;
        }
        if (!isArmed()) {
            return;
        }
        long remaining = detonatesAt - level.getGameTime();
        if (remaining <= 0) {
            detonate(level);
            return;
        }
        if (remaining % BlastChunks.RENEW_TICKS == 0) {
            BlastChunks.keepFootprintLoaded(level, worldPosition, SundialDetonation.BLAST);
        }
        // Arming sounded it first; from then on it starts over each time it ends.
        long elapsed = countdownTicks() - remaining;
        if (elapsed > 0 && elapsed % SIREN_PERIOD_TICKS == 0) {
            SIREN.sound(level, sirenAt());
        }
        if (remaining % SundialPanic.FLEE_PERIOD_TICKS == 0) {
            // Everything that can hear the siren runs from it.
            SundialPanic.flee(level, center());
        }
    }

    /** Where the siren sounds from: the middle of the sphere. */
    private BlockPos sirenAt() {
        return BlockPos.containing(center());
    }

    /** The countdown has run out: Gnomon goes off, and the bomb stands until Sundial follows. */
    private void detonate(ServerLevel level) {
        detonatesAt = 0;
        SIREN.stop(level, sirenAt());
        // Gnomon goes off inside it; the bomb stands, lit up, until Sundial follows (see serverTick).
        firedAt = level.getGameTime();
        sync();
        SundialDetonation.detonate(level, center());
    }

    /** The middle of the sphere, where the blast starts. */
    private Vec3 center() {
        return SundialBlock.center(worldPosition, getBlockState().getValue(SundialBlock.FACING));
    }

    /** Marks the change for saving and sends it to clients, which read the countdown to animate the bomb. */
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
        output.putInt("countdown", countdownSeconds);
        output.putLong("firedAt", firedAt);
        output.putBoolean("powered", powered);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        detonatesAt = input.getLongOr("detonatesAt", 0L);
        countdownSeconds = Math.clamp(input.getIntOr("countdown", MAX_COUNTDOWN_SECONDS), MIN_COUNTDOWN_SECONDS, MAX_COUNTDOWN_SECONDS);
        firedAt = input.getLongOr("firedAt", 0L);
        powered = input.getBooleanOr("powered", false);
    }
    *///?} else {
    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("detonatesAt", detonatesAt);
        tag.putInt("countdown", countdownSeconds);
        tag.putLong("firedAt", firedAt);
        tag.putBoolean("powered", powered);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        detonatesAt = tag.getLong("detonatesAt");
        countdownSeconds = tag.contains("countdown")
            ? Math.clamp(tag.getInt("countdown"), MIN_COUNTDOWN_SECONDS, MAX_COUNTDOWN_SECONDS) : MAX_COUNTDOWN_SECONDS;
        firedAt = tag.getLong("firedAt");
        powered = tag.getBoolean("powered");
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
