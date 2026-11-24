package dev.atomicbombs.detonation;

import dev.atomicbombs.platform.Platform;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * The players near a lingering blast effect who have been told about it: each is sent it once, and again if they left
 * the level (and so lost it on their client) and came back.
 */
public final class NearbyPlayers {
    private final Set<ServerPlayer> told = Collections.newSetFromMap(new IdentityHashMap<>());

    /** Sends the payload to every player within reach of the centre who has not had it yet. */
    public void tellNewcomers(ServerLevel level, Vec3 center, double reach, Supplier<? extends CustomPacketPayload> payload) {
        told.removeIf(player -> player.isRemoved() || player.level() != level);
        for (ServerPlayer player : level.players()) {
            if (player.position().distanceToSqr(center) <= reach * reach && told.add(player)) {
                Platform.sendToPlayer(player, payload.get());
            }
        }
    }

    /** Sends the payload to everyone told before who is still in the level, wherever they are now, and forgets them all. */
    public void tellEveryoneAndForget(ServerLevel level, CustomPacketPayload payload) {
        for (ServerPlayer player : told) {
            if (!player.isRemoved() && player.level() == level) {
                Platform.sendToPlayer(player, payload);
            }
        }
        told.clear();
    }
}
