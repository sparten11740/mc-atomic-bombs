package dev.atomicbombs.client;

import dev.atomicbombs.network.BlastEffectsPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * Puts a sound to Sundial's quake. Every heavy shake the server sends (Gnomon's jolt, then Sundial's quake as it
 * reaches the player) starts a {@link SundialQuakeSound} at the same tick the camera starts to shake, so the hit
 * lands as the ground does. One quake sounds at a time: a stronger one arriving cuts in with its own hit, a weaker
 * one leaves the one already running alone.
 */
public final class SundialQuakeClient {
    private static SundialQuakeSound current;

    private SundialQuakeClient() {
    }

    /** Every blast effects payload, after BlastEffectsClient has taken it. */
    public static void receive(BlastEffectsPayload payload) {
        if (!payload.heavy() || payload.intensity() <= 0) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }
        if (current != null && !current.isStopped()) {
            if (current.intensity() > payload.intensity()) {
                return;
            }
            current.cut();
        }
        current = new SundialQuakeSound(level, Math.min(1.0F, payload.intensity()));
        minecraft.getSoundManager().play(current);
    }
}
