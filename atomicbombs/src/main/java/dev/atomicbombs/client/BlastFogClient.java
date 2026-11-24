package dev.atomicbombs.client;

import dev.atomicbombs.network.BlastFogPayload;
import dev.atomicbombs.util.ClientClock;
import dev.atomicbombs.util.ColorRamp;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The dust that hangs round a blast's crater while it is dug, and that a passing shock front rolls over the player:
 * the fog closes in and turns dusty brown, thickest near ground zero and thinner looking up, but never so thick that
 * the blast itself is hidden.
 */
public final class BlastFogClient {
    /** The longest any dust hangs, a minute, should the word that it has cleared never come. */
    private static final long MAX_DURATION_TICKS = 1200;
    /** The dust stops spreading past this yield: any further out, it only hides the blast from where it can be seen whole. */
    private static final float MAX_REACH_YIELD = 3.0F;
    /**
     * A blast's own dust holds off this long and then thickens over this long, so the fireball and the ground being torn
     * up are seen before it closes in; close by, the fire round the player (FireballClient) fills the wait.
     */
    private static final int BLAST_DUST_HOLD_TICKS = 60;
    /** How long a blast's own dust takes to thicken, once it stops holding off. */
    private static final int BLAST_DUST_FADE_IN_TICKS = 40;
    /** Dust that rolls in with a shock front arrives at once. */
    private static final int ENGULF_FADE_IN_TICKS = 3;
    /** The dust hanging now, by the blast it is from (or where the shock front engulfed the player). */
    private static final Map<BlockPos, Fog> ACTIVE = new HashMap<>();

    private BlastFogClient() {
    }

    /** Clears the dust as the player leaves the level. */
    public static void forget() {
        ACTIVE.clear();
    }

    /** A blast's own dust, from the server: it holds off for a moment, then thickens. */
    public static void receive(BlastFogPayload payload) {
        settle(payload.center(), payload.yield(), payload.active(), BLAST_DUST_HOLD_TICKS, BLAST_DUST_FADE_IN_TICKS);
    }

    /** Dust rolling in round the camera at once with a shock front, or clearing again. */
    public static void engulf(BlockPos at, boolean active) {
        settle(at, 1.0F, active, 0, ENGULF_FADE_IN_TICKS);
    }

    /** Starts dust round center after a hold, or has the dust there clear within a second. */
    private static void settle(BlockPos center, float yield, boolean active, int holdTicks, int fadeInTicks) {
        ClientLevel level = ClientLevels.current();
        if (level == null) {
            return;
        }
        if (active) {
            ACTIVE.put(center, new Fog(ClientClock.ticks(level) + holdTicks, Math.max(0.1F, yield), fadeInTicks));
        } else {
            Fog fog = ACTIVE.get(center);
            if (fog != null) {
                fog.fadeBy = ClientClock.ticks(level) + 20;
            }
        }
    }

    /** The dust fog for this frame, given the fog type and the far plane the game would use; null without dust. */
    public static FogRange onRenderFog(Camera camera, FogType type, float farPlaneDistance) {
        if (type != FogType.NONE) {
            return null;
        }
        Sample sample = sample(camera.getPosition());
        float strength = sample.strength();
        if (strength <= 0) {
            return null;
        }
        float upward = upwardVisibility(camera.getLookVector().y());
        // Thick dust near ground zero, but the blast itself has to stay at least partly visible: the far plane
        // is never pulled closer than a little beyond the blast, so the fireball and cloud read through the haze.
        float dense = 48 - strength * 36 + upward * strength * 120;
        float keepBlastVisible = (float) (sample.distance() * 1.25 + 20);
        float far = Math.min(farPlaneDistance, Math.max(dense, keepBlastVisible));
        return new FogRange(Math.min(far * 0.3F, (float) sample.distance() * 0.3F), far);
    }

    /** Pulls the fog colour (red, green and blue in x, y and z) toward the dust. */
    public static void onFogColor(Camera camera, Vector3f color) {
        float strength = sample(camera.getPosition()).strength() * (1 - 0.8F * upwardVisibility(camera.getLookVector().y()));
        if (strength <= 0) {
            return;
        }
        ColorRamp.pull(color, strength, 0.31F, 0.29F, 0.26F);
    }

    /** 0..1: how far up the camera looks, from level to halfway up; the dust thins toward the open sky. */
    private static float upwardVisibility(float lookY) {
        return Mth.clamp(lookY * 2, 0.0F, 1.0F);
    }

    /** Dust fog at the camera: its strength and the distance to the blast producing it. */
    private record Sample(float strength, double distance) {
        /** No dust. */
        private static final Sample NONE = new Sample(0, 0);
    }

    /** The strongest dust at the camera, dropping any that has cleared or hung too long. */
    private static Sample sample(Vec3 camera) {
        ClientLevel level = ClientLevels.current();
        if (level == null) {
            return Sample.NONE;
        }
        long now = ClientClock.ticks(level);
        float strongest = 0;
        double strongestDistance = 0;
        for (Iterator<Map.Entry<BlockPos, Fog>> iterator = ACTIVE.entrySet().iterator(); iterator.hasNext();) {
            Map.Entry<BlockPos, Fog> entry = iterator.next();
            Fog fog = entry.getValue();
            if (now - fog.started > MAX_DURATION_TICKS || now >= fog.fadeBy) {
                iterator.remove();
                continue;
            }
            BlockPos center = entry.getKey();
            double distance = camera.distanceTo(Vec3.atCenterOf(center));
            float reach = Math.min(fog.yield, MAX_REACH_YIELD);
            float range = (float) Mth.clamp((140 * reach - distance) / (40 * reach), 0.0F, 1.0F);
            // Negative while the dust is still holding off.
            float fadeIn = Math.min(1, (now - fog.started + 1) / (float) fog.fadeInTicks);
            float fadeOut = fog.fadeBy == Long.MAX_VALUE ? 1 : Math.min(1, (fog.fadeBy - now) / 20.0F);
            float strength = range * fadeIn * fadeOut;
            if (strength > strongest) {
                strongest = strength;
                strongestDistance = distance;
            }
        }
        return strongest > 0 ? new Sample(strongest, strongestDistance) : Sample.NONE;
    }

    /** One patch of dust: when it thickens, how far it reaches, and when it has cleared. */
    private static final class Fog {
        /** When the dust starts to thicken, after any hold. */
        private final long started;
        /** How big the blast was, which the dust's reach scales with, up to MAX_REACH_YIELD. */
        private final float yield;
        /** How long the dust takes to thicken. */
        private final int fadeInTicks;
        /** Client time the dust has cleared by; MAX_VALUE until it is told to clear. */
        private long fadeBy = Long.MAX_VALUE;

        /** Dust that starts to thicken at a client time. */
        private Fog(long started, float yield, int fadeInTicks) {
            this.started = started;
            this.yield = yield;
            this.fadeInTicks = fadeInTicks;
        }
    }
}
