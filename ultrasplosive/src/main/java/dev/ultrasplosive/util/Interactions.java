package dev.ultrasplosive.util;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;

/** Interaction results that mean the same on every version. */
public final class Interactions {
    private Interactions() {
    }

    /**
     * The interaction was handled: the client swings the arm and nothing else gets a go at it. Before 1.21.2 the
     * client and the server had to answer with different results for that; since then one result covers both.
     */
    public static InteractionResult success(Level level) {
        //? if >=1.21.2 {
        /*return InteractionResult.SUCCESS;
        *///?} else {
        return InteractionResult.sidedSuccess(level.isClientSide());
        //?}
    }
}
