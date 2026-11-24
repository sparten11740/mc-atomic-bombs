package dev.atomicbombs.registry;

import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;

/** The mod's sounds; their files and settings are in sounds.json. */
public final class ModSounds {
    /** How far the siren carries; matches its attenuation_distance in sounds.json, and stopping it reaches as far. */
    public static final float SIREN_RANGE = 128.0F;
    /** Players this far out (at yield 1, scaled with it) still hear the blast, a beat late; see BlastAftereffects. */
    public static final float DISTANT_BLAST_RANGE = 640.0F;
    /** How far Sundial's siren carries; stopping it reaches as far. */
    public static final float SUNDIAL_SIREN_RANGE = 1024.0F;

    /** The Fat Man's air-raid siren, sounding over its countdown. */
    public static final Registered<SoundEvent, SoundEvent> NUKE_SIREN = fixedRange("nuke_siren", SIREN_RANGE);

    /** The blast itself, as heard near enough to feel it. */
    public static final Registered<SoundEvent, SoundEvent> NUKE_BLAST = variableRange("nuke_blast");

    /** The blast as heard from far off, arriving a beat late. */
    public static final Registered<SoundEvent, SoundEvent> NUKE_BLAST_DISTANT = fixedRange("nuke_blast_distant", DISTANT_BLAST_RANGE);

    /** Faint Geiger counter clicks played to players inside the fallout zone after a nuke. */
    public static final Registered<SoundEvent, SoundEvent> NUKE_GEIGER = variableRange("nuke_geiger");

    /** Blast wind roaring past a player as the dust wall reaches them. */
    public static final Registered<SoundEvent, SoundEvent> NUKE_WIND = variableRange("nuke_wind");

    /** The long low rumble that reaches distant observers seconds after the flash. */
    public static final Registered<SoundEvent, SoundEvent> NUKE_RUMBLE = variableRange("nuke_rumble");

    /** Ringing ears after a close blast; client only. */
    public static final Registered<SoundEvent, SoundEvent> NUKE_TINNITUS = variableRange("nuke_tinnitus");

    /** Sundial's siren: the Fat Man's, pitched down, doubled and overdriven, carrying for a kilometre. */
    public static final Registered<SoundEvent, SoundEvent> SUNDIAL_SIREN = fixedRange("sundial_siren", SUNDIAL_SIREN_RANGE);

    /** Gnomon and Sundial going off a second apart, rolling on for forty seconds; played at each player's ear. */
    public static final Registered<SoundEvent, SoundEvent> SUNDIAL_BLAST = variableRange("sundial_blast");

    /** The ground wave of Sundial's blast underfoot: the hit, then half a minute of rumbling; client only. */
    public static final Registered<SoundEvent, SoundEvent> SUNDIAL_QUAKE = variableRange("sundial_quake");

    /** The endless wind of Sundial's nuclear winter, a seamless loop; client only. */
    public static final Registered<SoundEvent, SoundEvent> WINTER_WIND = variableRange("winter_wind");

    private ModSounds() {
    }

    /** A sound heard out to a fixed distance, however loud it is played. */
    private static Registered<SoundEvent, SoundEvent> fixedRange(String name, float range) {
        return Platform.register(Registries.SOUND_EVENT, name, () -> SoundEvent.createFixedRangeEvent(AtomicBombs.id(name), range));
    }

    /** A sound heard further the louder it is played. */
    private static Registered<SoundEvent, SoundEvent> variableRange(String name) {
        return Platform.register(Registries.SOUND_EVENT, name, () -> SoundEvent.createVariableRangeEvent(AtomicBombs.id(name)));
    }

    /** Loading the class registers everything above; the entry point calls this to make sure it is loaded. */
    public static void register() {
    }
}
