package dev.atomicbombs.registry;

import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

public final class ModSounds {
    /** How far the siren carries; matches its attenuation_distance in sounds.json, and stopping it reaches as far. */
    public static final float SIREN_RANGE = 128.0F;
    /** Players this far out (at yield 1, scaled with it) still hear the blast, a beat late; see BlastAftereffects. */
    public static final float DISTANT_BLAST_RANGE = 640.0F;
    /** How far Sundial's siren carries; stopping it reaches as far. */
    public static final float SUNDIAL_SIREN_RANGE = 1024.0F;

    public static final Registered<SoundEvent, SoundEvent> NUKE_SIREN = Platform.register(
        Registries.SOUND_EVENT,
        "nuke_siren",
        () -> SoundEvent.createFixedRangeEvent(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "nuke_siren"), SIREN_RANGE)
    );

    public static final Registered<SoundEvent, SoundEvent> NUKE_BLAST = Platform.register(
        Registries.SOUND_EVENT,
        "nuke_blast",
        () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "nuke_blast"))
    );

    public static final Registered<SoundEvent, SoundEvent> NUKE_BLAST_DISTANT = Platform.register(
        Registries.SOUND_EVENT,
        "nuke_blast_distant",
        () -> SoundEvent.createFixedRangeEvent(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "nuke_blast_distant"), DISTANT_BLAST_RANGE)
    );

    /** Faint Geiger counter clicks played to players inside the fallout zone after a nuke. */
    public static final Registered<SoundEvent, SoundEvent> NUKE_GEIGER = Platform.register(
        Registries.SOUND_EVENT,
        "nuke_geiger",
        () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "nuke_geiger"))
    );

    /** Blast wind roaring past a player as the dust wall reaches them. */
    public static final Registered<SoundEvent, SoundEvent> NUKE_WIND = Platform.register(
        Registries.SOUND_EVENT,
        "nuke_wind",
        () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "nuke_wind"))
    );

    /** The long low rumble that reaches distant observers seconds after the flash. */
    public static final Registered<SoundEvent, SoundEvent> NUKE_RUMBLE = Platform.register(
        Registries.SOUND_EVENT,
        "nuke_rumble",
        () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "nuke_rumble"))
    );

    /** Ringing ears after a close blast; client only. */
    public static final Registered<SoundEvent, SoundEvent> NUKE_TINNITUS = Platform.register(
        Registries.SOUND_EVENT,
        "nuke_tinnitus",
        () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "nuke_tinnitus"))
    );

    /** Sundial's siren: the Fat Man's, pitched down, doubled and overdriven, carrying for a kilometre. */
    public static final Registered<SoundEvent, SoundEvent> SUNDIAL_SIREN = Platform.register(
        Registries.SOUND_EVENT,
        "sundial_siren",
        () -> SoundEvent.createFixedRangeEvent(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "sundial_siren"), SUNDIAL_SIREN_RANGE)
    );

    /** Gnomon and Sundial going off a second apart, rolling on for forty seconds; played at each player's ear. */
    public static final Registered<SoundEvent, SoundEvent> SUNDIAL_BLAST = Platform.register(
        Registries.SOUND_EVENT,
        "sundial_blast",
        () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "sundial_blast"))
    );

    /** The ground wave of Sundial's blast underfoot: the hit, then half a minute of rumbling; client only. */
    public static final Registered<SoundEvent, SoundEvent> SUNDIAL_QUAKE = Platform.register(
        Registries.SOUND_EVENT,
        "sundial_quake",
        () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "sundial_quake"))
    );

    /** The endless wind of Sundial's nuclear winter, a seamless loop; client only. */
    public static final Registered<SoundEvent, SoundEvent> WINTER_WIND = Platform.register(
        Registries.SOUND_EVENT,
        "winter_wind",
        () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "winter_wind"))
    );

    private ModSounds() {
    }

    /** Loading the class registers everything above; the entry point calls this to make sure it is loaded. */
    public static void register() {
    }
}
