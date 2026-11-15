package dev.atomicbombs.client;

import dev.atomicbombs.detonation.blast.MushroomCloud;
import dev.atomicbombs.network.SkyPlumePayload;
import dev.atomicbombs.registry.ModParticles;
import dev.atomicbombs.registry.ModSounds;
import dev.atomicbombs.util.Easing;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Being inside a blast's fireball. From further off the fireball is the particle cloud's glowing head, but from inside
 * it those puffs are all round the player and out of sight, so up close the flash only gave way to pale dust. Within
 * the fireball's reach the world now drowns in fire as the flash clears: the fog turns white-hot, then yellow, orange
 * and a deep red as the fire cools to smoke, closing in round the player and opening out again, while flames stream
 * past outward from ground zero. Then the blast's dust takes over ({@link BlastFogClient}).
 *
 * <p>Started by the sky plume every blast sends to everyone in the level, which says where it went off and how big it
 * was. A Fat Man's fireball reaches as far as its particle cloud's does; Sundial's swallows everything near it.
 */
public final class FireballClient {
    /** Everything this close to a ten-gigaton blast is inside its fire. */
    private static final double SUNDIAL_REACH = 240.0;
    /** How long the fire lasts round the player, from the flash to the last of the smoke. */
    private static final int NUKE_TICKS = 20 * 6;
    private static final int SUNDIAL_TICKS = 20 * 10;
    /** Flames per tick round the player at full strength, while the fire still burns. */
    private static final int FLAMES_PER_TICK = 32;
    /**
     * The flames start this far from the camera, never so close that one fills the view, and stream outward from
     * ground zero at this speed, in blocks per tick.
     */
    private static final double FLAME_NEAR = 6.0;
    private static final double FLAME_FAR = 22.0;
    private static final double FLAME_SPEED = 1.1;
    /** The share of the fire's life the flames last; after that it is cooling smoke. */
    private static final float FLAME_SHARE = 0.65F;
    /**
     * How close the fire closes in round the player at its thickest, and how far it has opened out as it dies: never
     * so close that the flames streaming past are lost in it.
     */
    private static final float FOG_NEAREST = 36.0F;
    private static final float FOG_OPEN = 140.0F;
    /** The fog starts this share of the way out, leaving the space round the player clear for the flames. */
    private static final float FOG_CLEAR_SHARE = 0.4F;
    /**
     * The colours the fire passes through as it cools (red, green, blue), and when, as a share of its life. The flash
     * is the white heat; the fire comes out of it already yellow and is soon a deep orange red, so the flames, a
     * brighter yellow, stand out against it.
     */
    private static final float[][] COLORS = {
        {1.0F, 0.86F, 0.55F}, {1.0F, 0.6F, 0.2F}, {0.85F, 0.28F, 0.07F}, {0.45F, 0.1F, 0.04F}, {0.15F, 0.11F, 0.09F},
    };
    private static final float[] COLOR_STOPS = {0.0F, 0.12F, 0.32F, 0.6F, 1.0F};

    /** The fire round the player; only the strongest counts. */
    private static Fire fire;
    private static ClientLevel activeLevel;

    private FireballClient() {
    }

    /** One blast's fire round the player: where ground zero is, when it started, for how long, and how fierce. */
    private record Fire(Vec3 center, long started, int ticks, float strength) {
        /** 0..1 through the fire's life at a time, past 1 once it is over. */
        double progress(double now) {
            return (now - started) / ticks;
        }

        /** 0..1 how much of the fire there is: up as the flash clears, dying away in the last of the smoke. */
        float presence(double now) {
            double t = progress(now);
            if (t < 0 || t >= 1) {
                return 0;
            }
            float rise = (float) Math.min(1.0, t / 0.05);
            float fall = 1.0F - Easing.smoothstep(0.55F, 1.0F, (float) t);
            return strength * rise * fall;
        }
    }

    public static void receive(SkyPlumePayload payload) {
        ClientLevel level = currentLevel();
        Minecraft minecraft = Minecraft.getInstance();
        if (level == null || minecraft.player == null) {
            return;
        }
        Vec3 center = new Vec3(payload.x(), payload.y(), payload.z());
        double reach = payload.sundial() ? SUNDIAL_REACH : MushroomCloud.fireballRadius(payload.yield());
        double distance = minecraft.player.getEyePosition().distanceTo(center);
        if (distance >= reach) {
            return;
        }
        // Full strength in the inner half of the fireball, thinning to nothing at its edge.
        float strength = (float) Mth.clamp(2.0 * (1.0 - distance / reach), 0.0, 1.0);
        long now = level.getGameTime();
        if (fire == null || strength >= fire.presence(now)) {
            fire = new Fire(center, now, payload.sundial() ? SUNDIAL_TICKS : NUKE_TICKS, strength);
            Vec3 eye = minecraft.player.getEyePosition();
            level.playLocalSound(eye.x, eye.y, eye.z, ModSounds.NUKE_WIND.get(), SoundSource.WEATHER, 1.5F * strength,
                0.6F + level.getRandom().nextFloat() * 0.1F, false);
        }
    }

    /** 0..1 how much fire is round the player right now. */
    public static float presence() {
        ClientLevel level = currentLevel();
        return fire == null || level == null ? 0.0F : fire.presence(level.getGameTime());
    }

    public static void onClientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = currentLevel();
        if (fire == null || level == null || minecraft.isPaused()) {
            return;
        }
        double now = level.getGameTime();
        double t = fire.progress(now);
        if (t >= 1) {
            fire = null;
            return;
        }
        if (t < FLAME_SHARE) {
            int count = Math.round(FLAMES_PER_TICK * fire.presence(now) * (1.0F - (float) t / FLAME_SHARE));
            streamFlames(level, minecraft.gameRenderer.getMainCamera().getPosition(), count);
        }
    }

    /** Flames all round the camera, rushing outward from ground zero past the player. */
    private static void streamFlames(ClientLevel level, Vec3 camera, int count) {
        RandomSource random = level.getRandom();
        for (int i = 0; i < count; i++) {
            // A random direction, flattened a little, and a distance spread so the flames fill the space round the
            // camera evenly.
            Vec3 direction = new Vec3(random.nextGaussian(), random.nextGaussian() * 0.6, random.nextGaussian()).normalize();
            double distance = FLAME_NEAR + Math.sqrt(random.nextDouble()) * (FLAME_FAR - FLAME_NEAR);
            Vec3 at = camera.add(direction.scale(distance));
            Vec3 outward = at.subtract(fire.center);
            outward = outward.lengthSqr() < 1.0E-4 ? new Vec3(0, 1, 0) : outward.normalize();
            double speed = FLAME_SPEED * (0.7 + 0.6 * random.nextDouble());
            level.addAlwaysVisibleParticle(ModParticles.NUKE_FIRE.get(), true, at.x, at.y, at.z,
                outward.x * speed, outward.y * speed + 0.08, outward.z * speed);
        }
    }

    /** How close the fire draws the fog in this frame, given the far plane the game would use; null without fire. */
    public static BlastFogClient.FogRange onRenderFog(Camera camera, FogType type, float farPlaneDistance) {
        ClientLevel level = currentLevel();
        if (type != FogType.NONE || fire == null || level == null) {
            return null;
        }
        double now = level.getGameTime();
        float presence = fire.presence(now);
        if (presence <= 0) {
            return null;
        }
        float open = Easing.smoothstep(0.35F, 1.0F, (float) fire.progress(now));
        float fireFar = Mth.lerp(open, FOG_NEAREST, FOG_OPEN);
        float far = Mth.lerp(presence, farPlaneDistance, Math.min(farPlaneDistance, fireFar));
        return new BlastFogClient.FogRange(far * FOG_CLEAR_SHARE, far);
    }

    /** Pulls the fog colour (red, green and blue in x, y and z) toward the fire's as it cools. */
    public static void onFogColor(Camera camera, Vector3f color) {
        ClientLevel level = currentLevel();
        if (fire == null || camera.getFluidInCamera() != FogType.NONE || level == null) {
            return;
        }
        double now = level.getGameTime();
        float presence = fire.presence(now);
        if (presence <= 0) {
            return;
        }
        float[] hot = colorAt((float) fire.progress(now));
        color.set(Mth.lerp(presence, color.x(), hot[0]), Mth.lerp(presence, color.y(), hot[1]), Mth.lerp(presence, color.z(), hot[2]));
    }

    private static float[] colorAt(float t) {
        for (int i = 1; i < COLOR_STOPS.length; i++) {
            if (t <= COLOR_STOPS[i]) {
                float share = (t - COLOR_STOPS[i - 1]) / (COLOR_STOPS[i] - COLOR_STOPS[i - 1]);
                float[] from = COLORS[i - 1];
                float[] to = COLORS[i];
                return new float[] {Mth.lerp(share, from[0], to[0]), Mth.lerp(share, from[1], to[1]), Mth.lerp(share, from[2], to[2])};
            }
        }
        return COLORS[COLORS.length - 1];
    }

    /** The level the fire belongs to; switching worlds or dimensions puts it out. */
    private static ClientLevel currentLevel() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != activeLevel) {
            fire = null;
            activeLevel = level;
        }
        return level;
    }
}
