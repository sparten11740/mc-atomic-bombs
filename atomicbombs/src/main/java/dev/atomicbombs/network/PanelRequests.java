package dev.atomicbombs.network;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Who may use a bomb's control panel, and the checks every panel's request passes on the server before it is applied. */
public final class PanelRequests {
    private PanelRequests() {
    }

    /** Whether a player may use a panel: nobody spectating, and only creative players for a creative-only bomb. */
    public static boolean mayUse(Player player, boolean creativeOnly) {
        return !player.isSpectator() && (!creativeOnly || player.isCreative());
    }

    /**
     * The level to apply a panel's request in, or null when it must be ignored: the player may not use the panel or
     * touch blocks there (spawn protection), or is out of reach. A multiblock's panel opens from any of its blocks, so
     * its anchor may lie this much further away than the player can reach.
     */
    @Nullable
    public static ServerLevel levelFor(ServerPlayer player, BlockPos pos, double extraReach, boolean creativeOnly) {
        if (!(player.level() instanceof ServerLevel level) || !mayUse(player, creativeOnly) || !level.isLoaded(pos)
            || !level.mayInteract(player, pos) || !player.canInteractWithBlock(pos, extraReach)) {
            return null;
        }
        return level;
    }
}
