package dev.atomicbombs.detonation;

import dev.atomicbombs.util.Nbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

/**
 * Everything about a detonation that can be tuned: the regular Fat Man always uses {@link #DEFAULT}, the creative
 * one lets the player edit these on its control panel.
 *
 * @param yield          Size multiplier for the whole event: crater, cloud, blast wave, knockback, flash and fire
 *                       radius all scale with it, from the sizes in BlastScale at 1.0.
 * @param fuseSeconds    Countdown length once armed.
 * @param fires          Whether the blast ignites the surroundings.
 * @param crater         Whether the blast digs a crater (and fuses sand to glass).
 * @param falloutMinutes How long the Geiger counter keeps ticking afterwards; 0 disables it.
 * @param storm          Whether the blast brews a thunderstorm once the cloud has risen.
 */
public record NukeSettings(double yield, int fuseSeconds, boolean fires, boolean crater, int falloutMinutes, boolean storm) {
    public static final double MIN_YIELD = 0.25;
    public static final double MAX_YIELD = 3.0;
    /**
     * Sundial's yield (see SundialDetonation), for a crater 2,000 blocks across: saved blasts may be this big, though no
     * panel can ask for it.
     */
    public static final double SUNDIAL_YIELD = 1000.0 / BlastScale.CRATER_RADIUS;
    public static final int MIN_FUSE = 1;
    public static final int MAX_FUSE = 60;
    public static final int MAX_FALLOUT = 10;
    /** The regular Fat Man: a crater bowl of 78 blocks' radius. */
    public static final NukeSettings DEFAULT = new NukeSettings(1.3, 10, true, true, 4, true);

    public static final StreamCodec<RegistryFriendlyByteBuf, NukeSettings> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.DOUBLE, NukeSettings::yield,
        ByteBufCodecs.VAR_INT, NukeSettings::fuseSeconds,
        ByteBufCodecs.BOOL, NukeSettings::fires,
        ByteBufCodecs.BOOL, NukeSettings::crater,
        ByteBufCodecs.VAR_INT, NukeSettings::falloutMinutes,
        ByteBufCodecs.BOOL, NukeSettings::storm,
        NukeSettings::new
    );

    /** Returns a copy with every value forced into its legal range; applied to anything that arrives over the wire. */
    public NukeSettings clamped() {
        return clamped(MAX_YIELD);
    }

    private NukeSettings clamped(double maxYield) {
        return new NukeSettings(
            Mth.clamp(Double.isFinite(yield) ? yield : DEFAULT.yield(), MIN_YIELD, maxYield),
            Mth.clamp(fuseSeconds, MIN_FUSE, MAX_FUSE),
            fires,
            crater,
            Mth.clamp(falloutMinutes, 0, MAX_FALLOUT),
            storm
        );
    }

    /** Whether the blast is beyond any panel's size, as Sundial's is: its cloud stands for minutes and towers over the whole dimension. */
    public boolean sundialClass() {
        return yield > MAX_YIELD;
    }

    public NukeSettings withYield(double value) {
        return new NukeSettings(value, fuseSeconds, fires, crater, falloutMinutes, storm).clamped();
    }

    public NukeSettings withFuseSeconds(int value) {
        return new NukeSettings(yield, value, fires, crater, falloutMinutes, storm).clamped();
    }

    public NukeSettings withFires(boolean value) {
        return new NukeSettings(yield, fuseSeconds, value, crater, falloutMinutes, storm);
    }

    public NukeSettings withCrater(boolean value) {
        return new NukeSettings(yield, fuseSeconds, fires, value, falloutMinutes, storm);
    }

    public NukeSettings withFalloutMinutes(int value) {
        return new NukeSettings(yield, fuseSeconds, fires, crater, value, storm).clamped();
    }

    public NukeSettings withStorm(boolean value) {
        return new NukeSettings(yield, fuseSeconds, fires, crater, falloutMinutes, value);
    }

    /** Scales a distance that grows with the bomb's size. */
    public double scale(double blocks) {
        return blocks * yield;
    }

    public int scale(int blocks) {
        return Math.max(1, (int) Math.round(blocks * yield));
    }

    public CompoundTag save(CompoundTag tag) {
        tag.putDouble("yield", yield);
        tag.putInt("fuse", fuseSeconds);
        tag.putBoolean("fires", fires);
        tag.putBoolean("crater", crater);
        tag.putInt("fallout", falloutMinutes);
        tag.putBoolean("storm", storm);
        return tag;
    }

    public static NukeSettings load(CompoundTag tag) {
        if (!tag.contains("yield")) {
            return DEFAULT;
        }
        return new NukeSettings(
            Nbt.getDouble(tag, "yield"), Nbt.getInt(tag, "fuse"), Nbt.getBoolean(tag, "fires"), Nbt.getBoolean(tag, "crater"), Nbt.getInt(tag, "fallout"),
            // Bombs saved before the storm could be switched off always brewed one.
            !tag.contains("storm") || Nbt.getBoolean(tag, "storm")
        ).clamped(SUNDIAL_YIELD);
    }
}
