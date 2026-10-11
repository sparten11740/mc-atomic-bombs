package dev.ultrasplosive.client;

import dev.ultrasplosive.network.BlastGloomPayload;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * The gloom under a mushroom cloud. Tracks active blasts and answers "how dark is it where the camera is", which
 * the lightmap hook, the fog colour hook and the screen vignette all consult. Full strength out to 160 blocks
 * (times yield), gone by 320; ramps in over five seconds and fades over the last twenty.
 */
public final class BlastGloomClient {
    private static final double FULL_RADIUS = 160.0;
    private static final double EDGE_RADIUS = 320.0;
    private static final int RAMP_IN_TICKS = 100;
    private static final int FADE_OUT_TICKS = 400;
    private static final float MAX_GLOOM = 0.7F;
    private static final List<Gloom> ACTIVE = new ArrayList<>();
    private static ClientLevel activeLevel;
    private static float current;

    private BlastGloomClient() {
    }

    public static void receive(BlastGloomPayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        if (activeLevel != level) {
            ACTIVE.clear();
            activeLevel = level;
        }
        ACTIVE.add(new Gloom(new Vec3(payload.x(), payload.y(), payload.z()), payload.yield(), level.getGameTime(), payload.durationTicks()));
    }

    /** Gloom at the camera, 0..MAX_GLOOM; also refreshes the cached value the lightmap hook reads. */
    public static float strength(Vec3 camera) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level != activeLevel) {
            ACTIVE.clear();
            current = 0;
            return 0;
        }
        long now = level.getGameTime();
        float strongest = 0;
        for (Iterator<Gloom> iterator = ACTIVE.iterator(); iterator.hasNext();) {
            Gloom gloom = iterator.next();
            long elapsed = now - gloom.started;
            if (elapsed > gloom.duration + FADE_OUT_TICKS) {
                iterator.remove();
                continue;
            }
            float time = Math.min(elapsed / (float) RAMP_IN_TICKS, 1.0F);
            if (elapsed > gloom.duration) {
                time *= 1.0F - (elapsed - gloom.duration) / (float) FADE_OUT_TICKS;
            }
            double distance = camera.distanceTo(gloom.center);
            float range = (float) Mth.clamp((EDGE_RADIUS * gloom.yield - distance) / ((EDGE_RADIUS - FULL_RADIUS) * gloom.yield), 0.0, 1.0);
            strongest = Math.max(strongest, MAX_GLOOM * time * range);
        }
        current = strongest;
        return strongest;
    }

    /** The last value computed by {@link #strength}; cheap enough for the lightmap, which asks per pixel. */
    public static float current() {
        return current;
    }

    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        float gloom = strength(event.getCamera().getPosition());
        if (gloom <= 0) {
            return;
        }
        // Pull the horizon toward a dark, slightly brown overcast.
        float keep = 1.0F - 0.75F * gloom;
        event.setRed(event.getRed() * keep + 0.16F * gloom);
        event.setGreen(event.getGreen() * keep + 0.13F * gloom);
        event.setBlue(event.getBlue() * keep + 0.11F * gloom);
    }

    private record Gloom(Vec3 center, float yield, long started, int duration) {
    }
}
