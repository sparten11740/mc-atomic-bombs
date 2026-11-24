package dev.atomicbombs.registry;

import dev.atomicbombs.entity.FlyingNuke;
import dev.atomicbombs.entity.SeekerBomb;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

/** The mod's entity types: bombs in flight or on the move. */
public final class ModEntities {
    /**
     * A Fat Man fired from a cannon; tracked from far off, since it is the most interesting thing in the sky. The
     * client flies it itself, like any thrown item, so the server only corrects it every ten ticks as vanilla
     * does for snowballs: correcting every tick would fight the client's own motion and make the bomb jitter.
     */
    public static final Registered<EntityType<?>, EntityType<FlyingNuke>> FLYING_NUKE = Platform.registerKeyed(
        Registries.ENTITY_TYPE,
        "flying_nuke",
        key -> build(key, EntityType.Builder.<FlyingNuke>of(FlyingNuke::new, MobCategory.MISC)
            .sized(0.8F, 0.8F)
            .clientTrackingRange(16)
            .updateInterval(10))
    );

    /**
     * A live Fat Man Seeker. It moves on the server and the client only interpolates, so it is updated every
     * tick to keep its hops smooth.
     */
    public static final Registered<EntityType<?>, EntityType<SeekerBomb>> SEEKER = Platform.registerKeyed(
        Registries.ENTITY_TYPE,
        "nuke_seeker",
        key -> build(key, EntityType.Builder.<SeekerBomb>of(SeekerBomb::new, MobCategory.MISC)
            .sized(0.5F, 0.5F)
            .clientTrackingRange(10)
            .updateInterval(1))
    );

    private ModEntities() {
    }

    /** Since 1.21.2 an entity type is built with its registry key; before, with its name. */
    private static <T extends Entity> EntityType<T> build(ResourceKey<EntityType<?>> key, EntityType.Builder<T> builder) {
        //? if >=1.21.2 {
        /*return builder.build(key);
        *///?} else {
        return builder.build(key.location().getPath());
        //?}
    }

    /** Loading the class registers everything above; the entry point calls this to make sure it is loaded. */
    public static void register() {
    }
}
