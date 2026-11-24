package dev.atomicbombs.util;

import net.minecraft.util.Mth;

/** Smooth ramps for effects that ease in and out rather than switch. */
public final class Easing {
    private Easing() {
    }

    /** 0 below low, 1 above high, and an S-curve between, flat at both ends. */
    public static float smoothstep(float low, float high, float value) {
        float share = Mth.clamp((value - low) / (high - low), 0.0F, 1.0F);
        return share * share * (3.0F - 2.0F * share);
    }
}
