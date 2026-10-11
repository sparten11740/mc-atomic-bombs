package dev.ultrasplosive.sound;

import dev.ultrasplosive.Ultrasplosive;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, Ultrasplosive.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> NUKE_SIREN = SOUNDS.register(
        "nuke_siren",
        () -> SoundEvent.createFixedRangeEvent(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "nuke_siren"), 100.0F)
    );

    public static final DeferredHolder<SoundEvent, SoundEvent> NUKE_BLAST = SOUNDS.register(
        "nuke_blast",
        () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "nuke_blast"))
    );

    public static final DeferredHolder<SoundEvent, SoundEvent> NUKE_BLAST_DISTANT = SOUNDS.register(
        "nuke_blast_distant",
        () -> SoundEvent.createFixedRangeEvent(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "nuke_blast_distant"), 192.0F)
    );

    /** Faint Geiger counter clicks played to players inside the fallout zone after a nuke. */
    public static final DeferredHolder<SoundEvent, SoundEvent> NUKE_GEIGER = SOUNDS.register(
        "nuke_geiger",
        () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "nuke_geiger"))
    );

    private ModSounds() {
    }

    public static void register(IEventBus modEventBus) {
        SOUNDS.register(modEventBus);
    }
}
