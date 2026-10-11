package dev.ultrasplosive.client;

import com.mojang.blaze3d.shaders.FogShape;
import dev.ultrasplosive.network.BlastFogPayload;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;

public final class BlastFogClient {
    private static final long MAX_DURATION_TICKS = 1200;
    private static final Map<BlockPos, Fog> ACTIVE = new HashMap<>();
    private static ClientLevel activeLevel;

    private BlastFogClient() {
    }

    public static void receive(BlastFogPayload payload) {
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
            ACTIVE.put(center, new Fog(level.getGameTime(), Math.max(0.1F, payload.yield())));
        } else {
            Fog fog = ACTIVE.get(center);
            if (fog != null) {
                fog.fadeBy = level.getGameTime() + 20;
            }
        }
    }

    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getType() != FogType.NONE) {
            return;
        }
        Sample sample = sample(event.getCamera().getPosition());
        float strength = sample.strength();
        if (strength <= 0) {
            return;
        }
        float upward = upwardVisibility(event.getCamera().getLookVector().y());
        // Thick dust near ground zero, but the blast itself has to stay at least partly visible: the far plane
        // is never pulled closer than a little beyond the blast, so the fireball and cloud read through the haze.
        float dense = 48 - strength * 36 + upward * strength * 120;
        float keepBlastVisible = (float) (sample.distance() * 1.25 + 20);
        float far = Math.min(event.getFarPlaneDistance(), Math.max(dense, keepBlastVisible));
        event.setNearPlaneDistance(Math.min(far * 0.3F, (float) sample.distance() * 0.3F));
        event.setFarPlaneDistance(far);
        event.setFogShape(FogShape.SPHERE);
        event.setCanceled(true);
    }

    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        float strength = sample(event.getCamera().getPosition()).strength()
            * (1 - 0.8F * upwardVisibility(event.getCamera().getLookVector().y()));
        if (strength <= 0) {
            return;
        }
        event.setRed(event.getRed() * (1 - strength) + 0.31F * strength);
        event.setGreen(event.getGreen() * (1 - strength) + 0.29F * strength);
        event.setBlue(event.getBlue() * (1 - strength) + 0.26F * strength);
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
        long now = level.getGameTime();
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
            double distance = camera.distanceTo(center.getCenter());
            float range = (float) Mth.clamp((140 * fog.yield - distance) / (40 * fog.yield), 0.0F, 1.0F);
            float fadeIn = Math.min(1, (now - fog.started + 1) / 3.0F);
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
        private final long started;
        private final float yield;
        private long fadeBy = Long.MAX_VALUE;

        private Fog(long started, float yield) {
            this.started = started;
            this.yield = yield;
        }
    }
}
