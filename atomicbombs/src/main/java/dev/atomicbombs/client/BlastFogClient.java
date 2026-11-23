package dev.atomicbombs.client;

import dev.atomicbombs.network.BlastFogPayload;
import dev.atomicbombs.util.ClientClock;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
//? if >=1.21.6
/*import net.minecraft.client.renderer.fog.FogData;*/

public final class BlastFogClient {
    private static final long MAX_DURATION_TICKS = 1200;
    /** The dust stops spreading past this yield: any further out, it only hides the blast from where it can be seen whole. */
    private static final float MAX_REACH_YIELD = 3.0F;
    /**
     * A blast's own dust holds off this long and then thickens over this long, so the fireball and the ground being torn
     * up are seen before it closes in; close by, the fire round the player (FireballClient) fills the wait.
     */
    private static final int BLAST_DUST_HOLD_TICKS = 60;
    private static final int BLAST_DUST_FADE_IN_TICKS = 40;
    /** Dust that rolls in with a shock front arrives at once. */
    private static final int ENGULF_FADE_IN_TICKS = 3;
    private static final Map<BlockPos, Fog> ACTIVE = new HashMap<>();
    private static ClientLevel activeLevel;

    private BlastFogClient() {
    }

    /** A blast's own dust, from the server: it holds off for a moment, then thickens. */
    public static void receive(BlastFogPayload payload) {
        receive(payload, BLAST_DUST_HOLD_TICKS, BLAST_DUST_FADE_IN_TICKS);
    }

    /** Dust rolling in round the camera at once with a shock front, or clearing again. */
    public static void engulf(BlastFogPayload payload) {
        receive(payload, 0, ENGULF_FADE_IN_TICKS);
    }

    private static void receive(BlastFogPayload payload, int holdTicks, int fadeInTicks) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        if (activeLevel != level) {
            ACTIVE.clear();
            activeLevel = level;
        }
        BlockPos center = new BlockPos(payload.x(), payload.y(), payload.z());
        if (payload.active()) {
            ACTIVE.put(center, new Fog(ClientClock.ticks(level) + holdTicks, Math.max(0.1F, payload.yield()), fadeInTicks));
        } else {
            Fog fog = ACTIVE.get(center);
            if (fog != null) {
                fog.fadeBy = ClientClock.ticks(level) + 20;
            }
        }
    }

    /** Where the dust fog starts and ends around the camera; it is always spherical. */
    public record FogRange(float near, float far) {
        //? if >=1.21.6 {
        /*// Into the game's fog for the frame, with the sky and the clouds fading into the dust as well.
        public void applyTo(FogData fog) {
            fog.environmentalStart = near;
            fog.environmentalEnd = far;
            fog.skyEnd = Math.min(fog.skyEnd, far);
            fog.cloudEnd = Math.min(fog.cloudEnd, far);
        }
        *///?}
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
        if (camera.getFluidInCamera() != FogType.NONE) {
            return;
        }
        float strength = sample(camera.getPosition()).strength() * (1 - 0.8F * upwardVisibility(camera.getLookVector().y()));
        if (strength <= 0) {
            return;
        }
        color.set(
            color.x() * (1 - strength) + 0.31F * strength,
            color.y() * (1 - strength) + 0.29F * strength,
            color.z() * (1 - strength) + 0.26F * strength
        );
    }

    private static float upwardVisibility(float lookY) {
        return Mth.clamp(lookY * 2, 0.0F, 1.0F);
    }

    /** Dust fog at the camera: its strength and the distance to the blast producing it. */
    private record Sample(float strength, double distance) {
        private static final Sample NONE = new Sample(0, 0);
    }

    private static Sample sample(Vec3 camera) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level != activeLevel) {
            ACTIVE.clear();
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

    private static final class Fog {
        /** When the dust starts to thicken, after any hold. */
        private final long started;
        private final float yield;
        private final int fadeInTicks;
        private long fadeBy = Long.MAX_VALUE;

        private Fog(long started, float yield, int fadeInTicks) {
            this.started = started;
            this.yield = yield;
            this.fadeInTicks = fadeInTicks;
        }
    }
}
