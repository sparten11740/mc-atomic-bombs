package dev.ultrasplosive.block;

import net.minecraft.util.StringRepresentable;

/** How a Fat Man Seeker gets to its target. */
public enum SeekerMode implements StringRepresentable {
    /** Hops toward the target, re-aiming only when it hits the ground, and ricochets off walls. */
    BOUNCER("bouncer"),
    /** Drills into the ground, tunnels under the target and bursts out beneath it. */
    BURROWER("burrower");

    private final String name;

    SeekerMode(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public static SeekerMode byOrdinal(int ordinal) {
        SeekerMode[] values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : BOUNCER;
    }
}
