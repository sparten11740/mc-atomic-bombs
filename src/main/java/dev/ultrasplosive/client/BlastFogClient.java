package dev.ultrasplosive.client;

import com.mojang.blaze3d.shaders.FogShape;
import dev.ultrasplosive.network.BlastFogPayload;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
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
            ACTIVE.put(center, new Fog(level.getGameTime()));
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
        float strength = strength(event.getCamera().getPosition());
        if (strength <= 0) {
            return;
        }
        float upward = upwardVisibility(event.getCamera().getLookVector().y());
        event.setNearPlaneDistance(0);
        event.setFarPlaneDistance(Math.min(event.getFarPlaneDistance(), 48 - strength * 36 + upward * strength * 120));
        event.setFogShape(FogShape.SPHERE);
        event.setCanceled(true);
    }

    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        float strength = strength(event.getCamera().getPosition())
            * (1 - 0.8F * upwardVisibility(event.getCamera().getLookVector().y()));
        if (strength <= 0) {
            return;
        }
        event.setRed(event.getRed() * (1 - strength) + 0.31F * strength);
        event.setGreen(event.getGreen() * (1 - strength) + 0.29F * strength);
        event.setBlue(event.getBlue() * (1 - strength) + 0.26F * strength);
    }

    private static float upwardVisibility(float lookY) {
        return Math.max(0, Math.min(1, lookY * 2));
    }

    private static float strength(Vec3 camera) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level != activeLevel) {
            ACTIVE.clear();
            return 0;
        }
        long now = level.getGameTime();
        float strongest = 0;
        for (Iterator<Map.Entry<BlockPos, Fog>> iterator = ACTIVE.entrySet().iterator(); iterator.hasNext();) {
            Map.Entry<BlockPos, Fog> entry = iterator.next();
            Fog fog = entry.getValue();
            if (now - fog.started > MAX_DURATION_TICKS || now >= fog.fadeBy) {
                iterator.remove();
                continue;
            }
            BlockPos center = entry.getKey();
            double distance = camera.distanceTo(center.getCenter());
            float range = (float) Math.max(0, Math.min(1, (110 - distance) / 35));
            float fadeIn = Math.min(1, (now - fog.started + 1) / 3.0F);
            float fadeOut = fog.fadeBy == Long.MAX_VALUE ? 1 : Math.min(1, (fog.fadeBy - now) / 20.0F);
            strongest = Math.max(strongest, range * fadeIn * fadeOut);
        }
        return strongest;
    }

    private static final class Fog {
        private final long started;
        private long fadeBy = Long.MAX_VALUE;

        private Fog(long started) {
            this.started = started;
        }
    }
}
