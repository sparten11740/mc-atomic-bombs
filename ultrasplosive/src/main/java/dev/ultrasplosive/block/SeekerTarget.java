package dev.ultrasplosive.block;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * What a Fat Man Seeker hunts: players, mobs (everything that is not a player) or both, as a two-bit mask. The
 * empty selection (NONE) cannot be armed.
 */
public record SeekerTarget(int mask) {
    public static final int PLAYERS = 1;
    public static final int MOBS = 2;
    public static final SeekerTarget NONE = new SeekerTarget(0);

    public SeekerTarget {
        mask &= PLAYERS | MOBS;
    }

    public boolean isNone() {
        return mask == 0;
    }

    public boolean has(int bit) {
        return (mask & bit) != 0;
    }

    public SeekerTarget toggled(int bit) {
        return new SeekerTarget(mask ^ bit);
    }

    /** Whether an entity is something this selection hunts: any living player (creative included) or any mob. */
    public boolean matches(Entity entity) {
        if (!entity.isAlive()) {
            return false;
        }
        return (has(PLAYERS) && entity instanceof Player player && !player.isSpectator())
            || (has(MOBS) && entity instanceof Mob);
    }
}
