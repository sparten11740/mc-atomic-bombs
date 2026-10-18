package dev.ultrasplosive.platform.neoforge;

import dev.ultrasplosive.compat.supplementaries.SupplementariesCompat;
import net.mehvahdjukaar.supplementaries.api.platform.RegisterFireBehaviorsEvent;
import net.neoforged.neoforge.common.NeoForge;

/** On NeoForge, Supplementaries asks for cannon behaviours with an event. Only loaded when it is installed. */
final class SupplementariesHook {
    private SupplementariesHook() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(RegisterFireBehaviorsEvent.class, event -> SupplementariesCompat.registerFireBehaviors(event));
    }
}
