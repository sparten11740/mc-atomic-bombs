package dev.ultrasplosive.registry;

import dev.ultrasplosive.compat.supplementaries.FlyingNuke;
import dev.ultrasplosive.entity.SeekerBomb;
import dev.ultrasplosive.platform.Platform;
import dev.ultrasplosive.platform.Registered;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    /**
     * A Fat Man fired from a cannon; tracked from far off, since it is the most interesting thing in the sky. The
     * client flies it itself, like any thrown item, so the server only corrects it every ten ticks as vanilla
     * does for snowballs: correcting every tick fought the client's own motion and made the bomb jitter.
     */
    public static final Registered<EntityType<?>, EntityType<FlyingNuke>> FLYING_NUKE = Platform.register(
        Registries.ENTITY_TYPE,
        "flying_nuke",
        () -> EntityType.Builder.<FlyingNuke>of(FlyingNuke::new, MobCategory.MISC)
            .sized(0.8F, 0.8F)
            .clientTrackingRange(16)
            .updateInterval(10)
            .build("flying_nuke")
    );

    /**
     * A live Fat Man Seeker. It moves on the server and the client only interpolates, so it is updated every
     * tick to keep its hops smooth.
     */
    public static final Registered<EntityType<?>, EntityType<SeekerBomb>> SEEKER = Platform.register(
        Registries.ENTITY_TYPE,
        "nuke_seeker",
        () -> EntityType.Builder.<SeekerBomb>of(SeekerBomb::new, MobCategory.MISC)
            .sized(0.5F, 0.5F)
            .clientTrackingRange(10)
            .updateInterval(1)
            .build("nuke_seeker")
    );

    private ModEntities() {
    }

    /** Loading the class registers everything above; the entry point calls this to make sure it is loaded. */
    public static void register() {
    }
}
