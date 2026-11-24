package dev.atomicbombs.client;

import dev.atomicbombs.network.BlastGloomPayload;
import dev.atomicbombs.util.ClientClock;
import dev.atomicbombs.util.ColorRamp;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The gloom under a mushroom cloud. Tracks active blasts and answers "how dark is it where the camera is", which
 * the lightmap hook, the fog colour hook and the screen vignette all consult. Full strength out to 160 blocks
 * (times yield), gone by 320; ramps in over five seconds and, once its duration is up, fades over twenty more.
 */
public final class BlastGloomClient {
    /** How far from the blast the gloom is at full strength, in blocks at yield 1. */
    private static final double FULL_RADIUS = 160.0;
    /** How far from the blast the gloom has faded to nothing, in blocks at yield 1. */
    private static final double EDGE_RADIUS = 320.0;
    /** How long the gloom takes to settle in. */
    private static final int RAMP_IN_TICKS = 100;
    /** How long it takes to lift once its duration is up. */
    private static final int FADE_OUT_TICKS = 400;
    /** The darkest it gets, short of black so the player can still find their way. */
    private static final float MAX_GLOOM = 0.7F;
    /** The glooms still darkening or lifting. */
    private static final List<Gloom> ACTIVE = new ArrayList<>();
    /** The gloom at the camera when last worked out. */
    private static float current;

    private BlastGloomClient() {
    }

    /** Lifts the gloom as the player leaves the level. */
    public static void forget() {
        ACTIVE.clear();
        current = 0;
    }

    /** A blast has darkened the sky: starts its gloom from now. */
    public static void receive(BlastGloomPayload payload) {
        ClientLevel level = ClientLevels.current();
        if (level == null) {
            return;
        }
        ACTIVE.add(new Gloom(new Vec3(payload.x(), payload.y(), payload.z()), payload.yield(), ClientClock.ticks(level), payload.durationTicks()));
    }

    /** Gloom at the camera, 0..MAX_GLOOM; also refreshes the cached value the lightmap hook reads. */
    public static float strength(Vec3 camera) {
        ClientLevel level = ClientLevels.current();
        if (level == null) {
            current = 0;
            return 0;
        }
        long now = ClientClock.ticks(level);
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

    /**
     * Fallout drifting down around the player while the gloom lasts: grey ash in dry air. While the storm the blast
     * seeded is raining, the black rain curtain ({@link BlackRainRenderer}) replaces it.
     */
    public static void onClientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = ClientLevels.current();
        if (level == null || minecraft.player == null || minecraft.isPaused()) {
            return;
        }
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        float gloom = strength(camera);
        if (gloom <= 0.05F || minecraft.player.isUnderWater()) {
            return;
        }
        if (rainingHere()) {
            return;
        }
        ClientParticles.fallingAsh(level, camera, Math.round(gloom * 12), 40, 4, 16, false);
    }

    /**
     * Whether the storm is raining on the player right now. Fallout rains out of the cloud, not the biome, so a
     * desert under the gloom gets black rain too, as long as the player is under open sky.
     */
    private static boolean rainingHere() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null || !level.isRaining()) {
            return false;
        }
        return level.canSeeSky(minecraft.player.blockPosition());
    }

    /** Vanilla rain should give way to the black rain while the player stands in the gloom. */
    public static boolean hideVanillaRain() {
        return current > 0.2F && rainingHere();
    }

    /** Takes the fog colour (red, green and blue in x, y and z) and pulls it toward the overcast. */
    public static void onFogColor(Camera camera, Vector3f color) {
        float gloom = strength(camera.getPosition());
        if (gloom <= 0) {
            return;
        }
        // Pull the horizon toward a dark, slightly brown overcast.
        ColorRamp.pull(color, 0.75F * gloom, 0.213F, 0.173F, 0.147F);
    }

    /** One blast's gloom: where, how big a blast, the client time it began, and how long it lasts before lifting. */
    private record Gloom(Vec3 center, float yield, long started, int duration) {
    }
}
