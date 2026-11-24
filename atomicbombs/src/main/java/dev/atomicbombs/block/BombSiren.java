package dev.atomicbombs.block;

import dev.atomicbombs.network.SirenPayload;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;

/**
 * A bomb's siren, for every kind of bomb. The bomb sounds it again every clip while it counts down, so players who
 * come into range hear it too, and stopping it silences this bomb alone, not every bomb of its kind nearby.
 *
 * @param sound the siren's sound.
 * @param volume how loud it plays.
 * @param range how far away players are sent it, as far as it carries.
 */
public record BombSiren(Registered<SoundEvent, SoundEvent> sound, float volume, double range) {
    /** Starts the siren at a bomb, or starts it over, for everyone in range. */
    public void sound(ServerLevel level, BlockPos at) {
        send(level, at, new SirenPayload(at, sound.holder(), volume, true));
    }

    /** Stops this bomb's siren for everyone in range. */
    public void stop(ServerLevel level, BlockPos at) {
        send(level, at, new SirenPayload(at, sound.holder(), volume, false));
    }

    /** Sends the siren's state to every player within its range. */
    private void send(ServerLevel level, BlockPos at, SirenPayload payload) {
        Vec3 middle = Vec3.atCenterOf(at);
        for (ServerPlayer player : level.players()) {
            if (player.position().distanceToSqr(middle) <= range * range) {
                Platform.sendToPlayer(player, payload);
            }
        }
    }
}
