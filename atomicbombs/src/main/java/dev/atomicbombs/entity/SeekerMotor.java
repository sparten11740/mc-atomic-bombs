package dev.atomicbombs.entity;

import net.minecraft.server.level.ServerLevel;

/** How a live seeker moves once armed: one implementation per {@link dev.atomicbombs.block.SeekerMode}. */
public interface SeekerMotor {
    /** One server tick of movement. The bomb has already picked (and tracked) its target for this tick. */
    void tick(SeekerBomb bomb, ServerLevel level);

    /** Whether a target within reach sets the bomb off right now; false while it is buried. */
    boolean canDetonate();

    /** Called when a detonation countdown stops the bomb, so the chase afterwards starts from rest and aims afresh. */
    default void reset() {
    }
}
