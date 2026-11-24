package dev.atomicbombs.block;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * What a Fat Man Seeker hunts: players, mobs (everything that is not a player) or both, as a two-bit mask. The
 * empty selection (NONE) cannot be armed.
 */
public record SeekerTarget(int mask) {
    /** The mask's bit for players. */
    public static final int PLAYERS = 1;
    /** The mask's bit for mobs. */
    public static final int MOBS = 2;
    /** Nothing selected. */
    public static final SeekerTarget NONE = new SeekerTarget(0);
    /** The selections by name, indexed by mask: what scripts call them. */
    private static final List<String> NAMES = List.of("none", "players", "mobs", "both");

    /** Drops any bits beyond players and mobs, as a mismatched client or a script might send. */
    public SeekerTarget {
        mask &= PLAYERS | MOBS;
    }

    /** The selection's name: none, players, mobs or both. */
    public String name() {
        return NAMES.get(mask);
    }

    /** The selection by its name; null for a name that is none of them. */
    @Nullable
    public static SeekerTarget byName(String name) {
        int mask = NAMES.indexOf(name);
        return mask < 0 ? null : new SeekerTarget(mask);
    }

    /** Whether nothing is selected. */
    public boolean isNone() {
        return mask == 0;
    }

    /** Whether the selection includes PLAYERS or MOBS. */
    public boolean has(int bit) {
        return (mask & bit) != 0;
    }

    /** The selection with PLAYERS or MOBS switched, as the panel's toggles do. */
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
