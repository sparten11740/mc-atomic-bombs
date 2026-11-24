package dev.atomicbombs.block;

import dev.atomicbombs.entity.BounceMotor;
import dev.atomicbombs.entity.BurrowMotor;
import dev.atomicbombs.entity.SeekerMotor;
import java.util.function.Supplier;
import net.minecraft.util.StringRepresentable;

/** How a Fat Man Seeker gets to its target. */
public enum SeekerMode implements StringRepresentable {
    /** Hops toward the target, re-aiming only when it hits the ground, and ricochets off walls. */
    BOUNCER("bouncer", BounceMotor::new),
    /** Drills into the ground, tunnels under the target and bursts out beneath it. */
    BURROWER("burrower", BurrowMotor::new);

    private final String name;
    private final Supplier<SeekerMotor> motor;

    SeekerMode(String name, Supplier<SeekerMotor> motor) {
        this.name = name;
        this.motor = motor;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    /** A fresh motor that moves an armed seeker in this mode. */
    public SeekerMotor newMotor() {
        return motor.get();
    }

    /** The mode by its serialized name, or the fallback for a name that is none of them. */
    public static SeekerMode byName(String name, SeekerMode fallback) {
        for (SeekerMode mode : values()) {
            if (mode.name.equals(name)) {
                return mode;
            }
        }
        return fallback;
    }

    /** The mode by its ordinal, as the panel's packet sends it; one out of range reads as BOUNCER. */
    public static SeekerMode byOrdinal(int ordinal) {
        SeekerMode[] values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : BOUNCER;
    }
}
