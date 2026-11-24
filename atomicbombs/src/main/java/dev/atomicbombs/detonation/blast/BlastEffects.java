package dev.atomicbombs.detonation.blast;

import dev.atomicbombs.detonation.BlastScale;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.network.BlastEffectsPayload;
import dev.atomicbombs.platform.Platform;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;

/** What a blast does to the players near it: the flash, the shake, and being thrown. */
public final class BlastEffects {
    private static final double FLASH_RADIUS = 260.0;
    /** A throw at least this hard, in blocks per tick, knocks a flying player out of the air. */
    private static final double KNOCK_OUT_OF_FLIGHT_SPEED = 0.5;
    /** Cosine of the half-angle inside which the fireball counts as "in view": about 70 degrees. */
    private static final double LOOK_THRESHOLD = 0.35;
    /** The flash still lights everything when the fireball itself is out of view or behind terrain. */
    private static final float PERIPHERAL_FLASH = 0.45F;
    private static final float OCCLUDED_FLASH = 0.3F;

    private BlastEffects() {
    }

    /**
     * Throws a player: added to how they are moving, and sent to them at once. Flying is no shelter: a hard enough throw
     * knocks a creative player out of the air, and they are thrown like anyone else.
     */
    public static void fling(ServerPlayer player, Vec3 velocity) {
        if (player.getAbilities().flying && velocity.length() > KNOCK_OUT_OF_FLIGHT_SPEED) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        player.push(velocity.x, velocity.y, velocity.z);
        player.connection.send(new ClientboundSetEntityMotionPacket(player));
    }

    /** How far a blast's flash and shake reach players, whichever is further. */
    public static double reach(NukeSettings settings) {
        return Math.max(settings.scale(BlastScale.BLAST_WAVE_RADIUS), settings.scale(FLASH_RADIUS));
    }

    public static void trigger(ServerLevel level, Vec3 center, NukeSettings settings) {
        double shakeRadius = settings.scale(BlastScale.BLAST_WAVE_RADIUS);
        double flashRadius = settings.scale(FLASH_RADIUS);
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) {
                continue;
            }
            Vec3 from = player.getEyePosition();
            Vec3 towardBlast = center.subtract(from);
            double distance = towardBlast.length();
            // The flash reaches further than the ground shakes; past the shake radius the shake is simply zero.
            if (distance >= Math.max(shakeRadius, flashRadius)) {
                continue;
            }
            // The flash is a client-side wash. Full strength needs the fireball in view with a clear line to it
            // (checked low and high, since the fireball is tens of blocks tall); otherwise the light that floods
            // the sky and the ground still delivers a weaker one. Strength falls off with distance.
            float flash = 0;
            if (distance < flashRadius) {
                flash = (float) (1 - distance / flashRadius);
                boolean inView = distance < 1 || player.getLookAngle().dot(towardBlast.scale(1.0 / distance)) >= LOOK_THRESHOLD;
                if (!inView) {
                    flash *= PERIPHERAL_FLASH;
                } else if (!canSee(level, from, center.add(0, 8, 0)) && !canSee(level, from, center.add(0, 40, 0))) {
                    flash *= OCCLUDED_FLASH;
                }
            }
            float shake = (float) Math.max(0.0, 1 - distance / shakeRadius);
            Platform.sendToPlayer(player, new BlastEffectsPayload(shake, flash));
        }
    }

    /**
     * Whether nothing solid lies between the two points. Walks the blocks itself rather than calling level.clip,
     * which would load (or even generate) any unloaded chunk the line crosses, on the server thread; unloaded
     * stretches count as clear.
     */
    private static boolean canSee(ServerLevel level, Vec3 from, Vec3 to) {
        Boolean blocked = BlockGetter.traverseBlocks(from, to, null, (ignored, pos) -> {
            if (!level.isLoaded(pos)) {
                return null;
            }
            return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() ? null : Boolean.TRUE;
        }, ignored -> Boolean.FALSE);
        return !blocked;
    }
}
