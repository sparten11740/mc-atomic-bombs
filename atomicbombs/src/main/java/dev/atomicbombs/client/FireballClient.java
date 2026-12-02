package dev.atomicbombs.client;

import dev.atomicbombs.detonation.blast.MushroomCloud;
import dev.atomicbombs.network.SkyPlumePayload;
import dev.atomicbombs.registry.ModParticles;
import dev.atomicbombs.registry.ModSounds;
import dev.atomicbombs.util.ClientClock;
import dev.atomicbombs.util.ColorRamp;
import dev.atomicbombs.util.Easing;
import java.util.function.DoubleUnaryOperator;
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
 * Being inside a blast's fireball. From further off the fireball is the particle cloud's glowing head, but a player
 * inside it has those puffs all round and out of sight, so this draws the fire for them instead. As the flash clears
 * the fog turns white-hot, then yellow, orange and a deep red as the fire cools to smoke, closing in round the player
 * and opening out again, while tongues of flame stream past outward from ground zero. Then the blast's dust takes over
 * ({@link BlastFogClient}).
 *
 * <p>Started by the sky plume every blast sends to everyone in the level, which says where it went off and how big it
 * was. A Fat Man's fireball reaches as far as its particle cloud's does; Sundial's swallows everything near it.
 */
public final class FireballClient {
    /** Everything this close to a ten-gigaton blast is inside its fire. */
    private static final double SUNDIAL_REACH = 240.0;
    /** How long the fire lasts round the player, from the flash to the last of the smoke. */
    private static final int NUKE_TICKS = 20 * 6;
    /** The same for Sundial's fire, which burns longer. */
    private static final int SUNDIAL_TICKS = 20 * 10;
    /** Tongues of flame per tick round the player at full strength, while the fire still burns. */
    private static final int FLAMES_PER_TICK = 18;
    /**
     * A tongue is a few small, quick puffs in a row along the way it flies, TONGUE_SPACING blocks apart, close enough
     * to run into each other: a streak to the eye, where one round puff is only a blob.
     */
    private static final int TONGUE_PUFFS = 6;
    /** How far apart a tongue's puffs are, in blocks. */
    private static final double TONGUE_SPACING = 0.28;
    /**
     * The flames start this far from the camera, never so close that one fills the view and all inside the space the
     * fog leaves clear, and stream outward from ground zero at this speed, in blocks per tick.
     */
    private static final double FLAME_NEAR = 5.0;
    /** The furthest from the camera a flame starts. */
    private static final double FLAME_FAR = 16.0;
    /** How fast the flames stream outward, in blocks per tick, before each is varied a little. */
    private static final double FLAME_SPEED = 1.1;
    /** The share of the fire's life the flames last; after that it is cooling smoke. */
    private static final float FLAME_SHARE = 0.65F;
    /**
     * How close the fire closes in round the player at its thickest, and how far it has opened out as it dies: never
     * so close that the flames streaming past are lost in it.
     */
    private static final float FOG_NEAREST = 36.0F;
    /** How far the fog has opened out as the fire dies. */
    private static final float FOG_OPEN = 140.0F;
    /** The fog starts this share of the way out, leaving the space round the player clear for the flames. */
    private static final float FOG_CLEAR_SHARE = 0.4F;
    /**
     * The colours the fire passes through as it cools (red, green, blue), and when, as a share of its life. The flash
     * is the white heat; the fire comes out of it already yellow and is soon a deep orange red, so the flames, a
     * brighter yellow, stand out against it.
     */
    private static final ColorRamp COLORS = new ColorRamp(new float[] {0.0F, 0.12F, 0.32F, 0.6F, 1.0F}, new float[][] {
        {1.0F, 0.86F, 0.55F}, {1.0F, 0.6F, 0.2F}, {0.85F, 0.28F, 0.07F}, {0.45F, 0.1F, 0.04F}, {0.15F, 0.11F, 0.09F},
    });

    /** The fire round the player; only the strongest counts. */
    private static Fire fire;

    private FireballClient() {
    }

    /** A class of blast's fire: how far out from ground zero a yield's fire reaches, and how long it burns. */
    private record Kind(DoubleUnaryOperator reach, int ticks) {
        static final Kind NUKE = new Kind(MushroomCloud::fireballRadius, NUKE_TICKS);
        static final Kind SUNDIAL = new Kind(yield -> SUNDIAL_REACH, SUNDIAL_TICKS);
    }

    /**
     * One blast's fire round the player: where ground zero is, when it started, for how long, how fierce, and how much
     * of it is there from the start (what a fire it took over from was still showing, so the fog does not blink open).
     */
    private record Fire(Vec3 center, long started, int ticks, float strength, float head) {
        /** 0..1 through the fire's life at a time, past 1 once it is over. */
        double progress(double now) {
            return (now - started) / ticks;
        }

        /** 0..1 how much of the fire there is: up as the flash clears, dying away in the last of the smoke. */
        float presence(double now) {
            double life = progress(now);
            if (life < 0 || life >= 1) {
                return 0;
            }
            float rise = (float) Math.min(1.0, Math.max(head, life / 0.05));
            float fall = 1.0F - Easing.smoothstep(0.55F, 1.0F, (float) life);
            return strength * rise * fall;
        }
    }

    /**
     * A blast has gone off: if the player is inside its fireball, starts its fire round them, unless a fiercer one is
     * already burning, and sounds the rush of wind.
     */
    public static void receive(SkyPlumePayload payload) {
        ClientLevel level = ClientLevels.current();
        Minecraft minecraft = Minecraft.getInstance();
        if (level == null || minecraft.player == null) {
            return;
        }
        Vec3 center = new Vec3(payload.x(), payload.y(), payload.z());
        Kind kind = payload.sundial() ? Kind.SUNDIAL : Kind.NUKE;
        double reach = kind.reach().applyAsDouble(payload.yield());
        double distance = minecraft.player.getEyePosition().distanceTo(center);
        if (distance >= reach) {
            return;
        }
        // Full strength in the inner half of the fireball, thinning to nothing at its edge.
        float strength = (float) Math.clamp(2.0 * (1.0 - distance / reach), 0.0, 1.0);
        long now = ClientClock.ticks(level);
        float showing = fire == null ? 0.0F : fire.presence(now);
        if (strength >= showing) {
            fire = new Fire(center, now, kind.ticks(), strength, strength > 0 ? showing / strength : 0.0F);
            Vec3 eye = minecraft.player.getEyePosition();
            level.playLocalSound(eye.x, eye.y, eye.z, ModSounds.NUKE_WIND.get(), SoundSource.WEATHER, 1.5F * strength,
                0.6F + level.getRandom().nextFloat() * 0.1F, false);
        }
    }

    /** 0..1 how much fire is round the player right now. */
    public static float presence() {
        ClientLevel level = ClientLevels.current();
        return fire == null || level == null ? 0.0F : fire.presence(ClientLevels.frameTime(level));
    }

    /** Streams this tick's flames past the player, fewer as the fire cools, and puts the fire out once it is over. */
    public static void onClientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = ClientLevels.current();
        if (fire == null || level == null || minecraft.isPaused()) {
            return;
        }
        double now = ClientClock.ticks(level);
        double life = fire.progress(now);
        if (life >= 1) {
            fire = null;
            return;
        }
        if (life < FLAME_SHARE) {
            int count = Math.round(FLAMES_PER_TICK * fire.presence(now) * (1.0F - (float) life / FLAME_SHARE));
            streamFlames(level, minecraft.gameRenderer.getMainCamera().getPosition(), count);
        }
    }

    /** Tongues of flame all round the camera, rushing outward from ground zero past the player. */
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
            Vec3 velocity = outward.scale(FLAME_SPEED * (0.7 + 0.6 * random.nextDouble())).add(0, 0.08, 0);
            for (int puff = 0; puff < TONGUE_PUFFS; puff++) {
                Vec3 link = at.subtract(outward.scale(TONGUE_SPACING * puff));
                level.addAlwaysVisibleParticle(ModParticles.NUKE_FLAME.get(), true, link.x, link.y, link.z,
                    velocity.x, velocity.y, velocity.z);
            }
        }
    }

    /** How close the fire draws the fog in this frame, given the far plane the game would use; null without fire. */
    public static FogRange onRenderFog(Camera camera, FogType type, float farPlaneDistance) {
        ClientLevel level = ClientLevels.current();
        if (type != FogType.NONE || fire == null || level == null) {
            return null;
        }
        double now = ClientLevels.frameTime(level);
        float presence = fire.presence(now);
        if (presence <= 0) {
            return null;
        }
        float open = Easing.smoothstep(0.35F, 1.0F, (float) fire.progress(now));
        float fireFar = Mth.lerp(open, FOG_NEAREST, FOG_OPEN);
        float far = Mth.lerp(presence, farPlaneDistance, Math.min(farPlaneDistance, fireFar));
        return new FogRange(far * FOG_CLEAR_SHARE, far);
    }

    /** Pulls the fog colour (red, green and blue in x, y and z) toward the fire's as it cools. */
    public static void onFogColor(Camera camera, Vector3f color) {
        ClientLevel level = ClientLevels.current();
        if (fire == null || level == null) {
            return;
        }
        double now = ClientLevels.frameTime(level);
        float presence = fire.presence(now);
        if (presence <= 0) {
            return;
        }
        float[] hot = COLORS.at((float) fire.progress(now), new float[3]);
        ColorRamp.pull(color, presence, hot[0], hot[1], hot[2]);
    }

    /** Puts the fire out as the player leaves the level. */
    public static void forget() {
        fire = null;
    }
}
