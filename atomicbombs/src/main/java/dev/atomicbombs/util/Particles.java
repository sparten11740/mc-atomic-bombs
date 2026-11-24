package dev.atomicbombs.util;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Particles sent with the long-distance flag, so they show from as far as the player can see them, the same way on
 * every version (1.21.4 added a flag for showing them past the player's particle setting, which stays off).
 */
public final class Particles {
    private Particles() {
    }

    /** As {@link ServerLevel#sendParticles}: count 0 sends one particle with exactly this velocity. */
    public static void sendFar(
        ServerLevel level, ServerPlayer player, ParticleOptions type, double x, double y, double z,
        int count, double xd, double yd, double zd, double speed
    ) {
        //? if >=1.21.4 {
        /*level.sendParticles(player, type, true, false, x, y, z, count, xd, yd, zd, speed);
        *///?} else {
        level.sendParticles(player, type, true, x, y, z, count, xd, yd, zd, speed);
        //?}
    }

    /**
     * The packet {@link #sendFar} would send, built once so a caller sending many particles to many players can bundle
     * them per player. Note the argument order differs from sendFar's: speed and count come last.
     */
    public static ClientboundLevelParticlesPacket farPacket(
        ParticleOptions type, double x, double y, double z, float xd, float yd, float zd, float speed, int count
    ) {
        //? if >=1.21.4 {
        /*return new ClientboundLevelParticlesPacket(type, true, false, x, y, z, xd, yd, zd, speed, count);
        *///?} else {
        return new ClientboundLevelParticlesPacket(type, true, x, y, z, xd, yd, zd, speed, count);
        //?}
    }
}
