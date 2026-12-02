package dev.atomicbombs.client;

import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.detonation.NuclearWinter;
import dev.atomicbombs.util.ClientClock;
import dev.atomicbombs.util.Easing;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * The sky after Sundial: the soot its blast threw up closes over the whole sky of the dimension and stays for as long
 * as the nuclear winter lasts. In place of the game's sky, sun, moon and stars there is a low, churning overcast,
 * charcoal overhead by day and near black by night, with the glow of the burning land smouldering under it round the
 * horizon (fiercer while the firestorm rages, in the first minutes) and, by day, the sun no more than a dim smudge
 * through the murk. The game's own clouds fade out beneath it (LevelRendererSkyMixin on 1.21.1, the cloud colour
 * attribute from 1.21.11): this is the cloud now.
 *
 * <p>It closes over the sky as the soot spreads ({@link NuclearWinter#skyCover}), laid over the game's sky until it
 * hides it completely; from then on the version's sky mixin leaves the game's sky out and draws only this. The far-off
 * plumes ({@link SkyPlumeClient}) are drawn after it, standing in front.
 *
 * <p>The sky is a sphere round the camera in {@link Layer}s, worked out anew every frame by {@link #prepare} and handed
 * to the version's sky mixin by {@link #emit}; the mixin only uploads and draws what it is given. Colours are worked
 * out here rather than left to the fog, so the horizon meets the fogged land in exactly the fog's colour on both
 * versions, whatever their shaders do with fog. None of the layers blends by alpha but the first: 1.21.1's textured
 * shader throws away pixels fainter than a tenth, which would cut hard edges into thin smoke, so the clouds are added
 * on as light or darken by their colour instead. Render thread only: the vertices live in arrays reused every frame.
 */
public final class SootSkyClient {
    private static final ResourceLocation CLOUDS_TEXTURE =
        AtomicBombs.id("textures/environment/soot_clouds.png");
    private static final ResourceLocation SUN_TEXTURE =
        AtomicBombs.id("textures/environment/soot_sun.png");
    /** The sphere the sky is drawn on, in blocks round the camera: inside the far plane at the shortest render distance. */
    private static final float RADIUS = 100.0F;
    private static final int SEGMENTS = 48;
    /** The rings' elevations in degrees, closest together just above the horizon, where the glow changes fastest. */
    private static final float[] RING_ELEVATIONS = {-90, -20, -6, 0, 1.5F, 3, 5, 7.5F, 10.5F, 14, 18.5F, 24, 31, 39, 48, 58, 69, 80, 90};
    private static final int RINGS = RING_ELEVATIONS.length;
    /** The first ring at the horizon: there is no cloud to see below it, only haze. */
    private static final int HORIZON_RING = firstRingAtHorizon();
    private static final int VERTICES = RINGS * (SEGMENTS + 1);

    /** The overcast straight up and low down, by day and by night; heights below are the sine of the elevation. */
    private static final float[] ZENITH_DAY = {0.085F, 0.08F, 0.078F};
    private static final float[] ZENITH_NIGHT = {0.012F, 0.011F, 0.012F};
    private static final float[] LOW_DAY = {0.14F, 0.122F, 0.112F};
    private static final float[] LOW_NIGHT = {0.032F, 0.024F, 0.021F};
    /** Up to this height the overcast darkens from its low colour to its zenith's. */
    private static final float GRADIENT_HEIGHT = 0.75F;
    /** Below this height the overcast fades into the haze, in the fog's own colour, so it meets the fogged land exactly. */
    private static final float HAZE_HEIGHT = 0.22F;
    /** By day the soot is a little lighter round where the sun is: by this much, gathered this tightly round it. */
    private static final float[] SUN_GLARE = {0.07F, 0.06F, 0.045F};
    private static final float SUN_GLARE_POWER = 5.0F;
    /** The sun's smudge: its tint, how bright it shows through at noon, and its half width on the sphere. */
    private static final float[] SUN_TINT = {1.0F, 0.8F, 0.58F};
    private static final float SUN_GLIMMER = 0.16F;
    private static final float SUN_HALF_WIDTH = 18.0F;
    /** Fainter than this, the sun's smudge is not drawn at all. */
    private static final float SUN_MIN_BRIGHTNESS = 0.002F;

    /** The glow of the burning land, lighting the haze and the soot from below round the horizon. */
    private static final float[] EMBER = {1.0F, 0.34F, 0.09F};
    /** How brightly the glow smoulders for good, and how much brighter it burns at the height of the firestorm. */
    private static final float SMOULDER = 0.3F;
    private static final float FLARE = 0.55F;
    /** The firestorm flares up over FLARE_RISE_TICKS, rages for FLARE_TICKS and dies down over as long again. */
    private static final int FLARE_RISE_TICKS = 60;
    private static final int FLARE_TICKS = 20 * 120;
    /** The glow is brightest this high and fades by 1/e over its reach above that: low while it smoulders, higher in the firestorm. */
    private static final float GLOW_PEAK = 0.06F;
    private static final float SMOULDER_REACH = 0.13F;
    private static final float FLARE_REACH = 0.32F;
    /** On the soot's underside the glow reaches this many times as high as on the haze, at this share of its brightness. */
    private static final float UNDERGLOW_REACH = 1.8F;
    private static final float UNDERGLOW = 0.6F;
    /**
     * The glow wanders round the horizon as fires flare and die: waves of different lengths drifting round it at their
     * own pace, each as {waves per turn, radians per second, phase, weight}; the weights add up to 1. The brightest
     * stretch burns at full strength, the dimmest at GLOW_FLOOR.
     */
    private static final double[][] GLOW_WAVES = {{2, 0.043, 0.0, 0.5}, {3, -0.029, 1.7, 0.3}, {5, 0.071, 4.1, 0.2}};
    private static final double GLOW_FLOOR = 0.24;
    /** And it wavers: by this share, in this many waves round the horizon, this many radians a second. */
    private static final double FLICKER = 0.08;
    private static final int FLICKER_WAVES = 7;
    private static final double FLICKER_SPEED = 1.3;

    /** The light on the billows' tops by day and by night; the glow lights their undersides near the horizon. */
    private static final float[] BILLOW_DAY = {0.065F, 0.06F, 0.058F};
    private static final float[] BILLOW_NIGHT = {0.012F, 0.009F, 0.009F};
    /** How much the thickest soot darkens the sky behind it. */
    private static final float SOOT_DARKNESS = 0.6F;
    /**
     * The clouds lie on a plane over the camera, which a direction d meets at d.xz / (d.y + PLANE_LIFT): they recede
     * toward the horizon, and the lift keeps them from stretching without end on the way.
     */
    private static final float PLANE_LIFT = 0.35F;
    /** Texture tiles per unit of the plane: the soot is finer than the billows and turned against them by SOOT_TURN radians. */
    private static final float BILLOW_SCALE = 0.45F;
    private static final float SOOT_SCALE = 0.7F;
    private static final float SOOT_TURN = 0.65F;
    /** How fast each layer drifts, in tiles a second along u and v: the soot crosses the billows at an angle, so they churn. */
    private static final double BILLOW_DRIFT_U = 0.0021;
    private static final double BILLOW_DRIFT_V = 0.0009;
    private static final double SOOT_DRIFT_U = -0.0012;
    private static final double SOOT_DRIFT_V = 0.003;

    /** Unit directions of the sphere's vertices, ring by ring from straight down, x, y and z after each other. */
    private static final float[] DIRECTIONS = directions();
    /** This frame's colours (red, green, blue), soot shades and texture coordinates (u, v) for each vertex. */
    private static final float[] SKY_COLORS = new float[VERTICES * 3];
    private static final float[] BILLOW_COLORS = new float[VERTICES * 3];
    private static final float[] SOOT_SHADES = new float[VERTICES];
    private static final float[] BILLOW_UVS = new float[VERTICES * 2];
    private static final float[] SOOT_UVS = new float[VERTICES * 2];
    /** This frame's cover, the sun's angle and how brightly its smudge shows. */
    private static float frameCover;
    private static float frameSunAngle;
    private static float sunBrightness;

    private SootSkyClient() {
    }

    /** How a layer is drawn onto what is already there. */
    public enum Blend {
        /** Laid over by its alpha. */
        OVER,
        /** Added on as light. */
        ADD,
        /** Darkens what is under it by its colour: black leaves it as it is, white blacks it out. */
        DARKEN
    }

    /** The sky's layers, drawn in this order. */
    public enum Layer {
        /** The sky itself: the haze at the horizon, the glow above it and the dark overhead, laid over the game's sky. */
        SKY(null, Blend.OVER),
        /** By day, the sun: a dim smudge, under the soot that drifts across it. */
        SUN(SUN_TEXTURE, Blend.ADD),
        /** Billows of soot catching what light there is, and the glow from below near the horizon. */
        BILLOWS(CLOUDS_TEXTURE, Blend.ADD),
        /** Thicker soot drifting across the billows another way and darkening them. */
        SOOT(CLOUDS_TEXTURE, Blend.DARKEN);

        /** See {@link #texture()}. */
        @Nullable
        private final ResourceLocation texture;
        /** See {@link #blend()}. */
        private final Blend blend;

        /** A layer drawn with a texture, or none, and a way of blending. */
        Layer(@Nullable ResourceLocation texture, Blend blend) {
            this.texture = texture;
            this.blend = blend;
        }

        /** The texture the layer is drawn with, sampled smoothly and repeating; null for the plain-coloured SKY. */
        @Nullable
        public ResourceLocation texture() {
            return texture;
        }

        /** How the layer is drawn onto what is already there. */
        public Blend blend() {
            return blend;
        }
    }

    /** Takes the sky's vertices: a position round the camera (in blocks, along the world's axes), texture coordinates and a colour. */
    @FunctionalInterface
    public interface VertexSink {
        /** Takes one vertex. */
        void vertex(float x, float y, float z, float u, float v, float red, float green, float blue, float alpha);
    }

    /** 0..1: how much of the sky the soot covers in the client's level now. */
    public static float cover() {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null ? NuclearWinter.skyCover(level) : 0.0F;
    }

    /**
     * Whether the soot covers the sky completely, so the version's sky mixin can leave out the game's own (its sky
     * dome, sunrise and sunset, sun, moon and stars) and draw only this.
     */
    public static boolean hidesSky() {
        return cover() >= 1.0F;
    }

    /**
     * Works out this frame's sky, given the sun's angle (as the game turns the sun by: 0 at noon) and the fog's colour
     * this frame. Returns false, and leaves the sky out, while there is no soot.
     */
    public static boolean prepare(float partialTick, float sunAngle, float fogRed, float fogGreen, float fogBlue) {
        ClientLevel level = Minecraft.getInstance().level;
        frameCover = level != null ? NuclearWinter.skyCover(level) : 0.0F;
        if (frameCover <= 0.0F) {
            return false;
        }
        frameSunAngle = sunAngle;
        double seconds = ClientClock.time(level, partialTick) / 20.0;
        float flare = flare(level, partialTick);
        float glow = SMOULDER + FLARE * flare;
        float reach = Mth.lerp(flare, SMOULDER_REACH, FLARE_REACH);
        // The sun's direction is (-sin, cos, 0): it rises in the east (+x) and sets in the west.
        float sunX = -Mth.sin(sunAngle);
        float sunY = Mth.cos(sunAngle);
        float daylight = Easing.smoothstep(-0.2F, 0.3F, sunY);
        sunBrightness = SUN_GLIMMER * Easing.smoothstep(-0.05F, 0.25F, sunY) * frameCover;
        float[] fog = {fogRed, fogGreen, fogBlue};
        float billowU = (float) ((seconds * BILLOW_DRIFT_U) % 1.0);
        float billowV = (float) ((seconds * BILLOW_DRIFT_V) % 1.0);
        float sootU = (float) ((seconds * SOOT_DRIFT_U) % 1.0);
        float sootV = (float) ((seconds * SOOT_DRIFT_V) % 1.0);
        float turnCos = Mth.cos(SOOT_TURN);
        float turnSin = Mth.sin(SOOT_TURN);
        for (int segment = 0; segment <= SEGMENTS; segment++) {
            float around = glow * glowAround(segment, seconds);
            for (int ring = 0; ring < RINGS; ring++) {
                int point = ring * (SEGMENTS + 1) + segment;
                float x = DIRECTIONS[point * 3];
                float y = DIRECTIONS[point * 3 + 1];
                float z = DIRECTIONS[point * 3 + 2];
                float gradient = Easing.smoothstep(0.0F, GRADIENT_HEIGHT, y);
                float haze = 1.0F - Easing.smoothstep(0.0F, HAZE_HEIGHT, y);
                float glare = daylight * (float) Math.pow(Math.max(0.0F, x * sunX + y * sunY), SUN_GLARE_POWER);
                float band = Easing.smoothstep(0.0F, GLOW_PEAK, y) * (float) Math.exp(-Math.max(0.0F, y - GLOW_PEAK) / reach);
                float lit = Easing.smoothstep(0.03F, 0.35F, y);
                float underglow = UNDERGLOW * Easing.smoothstep(0.01F, 0.08F, y)
                    * (float) Math.exp(-Math.max(0.0F, y - 0.08F) / (reach * UNDERGLOW_REACH));
                for (int channel = 0; channel < 3; channel++) {
                    float low = Mth.lerp(daylight, LOW_NIGHT[channel], LOW_DAY[channel]);
                    float zenith = Mth.lerp(daylight, ZENITH_NIGHT[channel], ZENITH_DAY[channel]);
                    float overcast = Mth.lerp(gradient, low, zenith) + SUN_GLARE[channel] * glare;
                    SKY_COLORS[point * 3 + channel] = Mth.lerp(haze, overcast, fog[channel]) + EMBER[channel] * around * band;
                    float light = Mth.lerp(daylight, BILLOW_NIGHT[channel], BILLOW_DAY[channel]) * lit;
                    BILLOW_COLORS[point * 3 + channel] = (light + EMBER[channel] * around * underglow) * frameCover;
                }
                SOOT_SHADES[point] = SOOT_DARKNESS * Easing.smoothstep(0.0F, 0.2F, y) * frameCover;
                float plane = 1.0F / (Math.max(0.0F, y) + PLANE_LIFT);
                float planeX = x * plane;
                float planeZ = z * plane;
                BILLOW_UVS[point * 2] = planeX * BILLOW_SCALE + billowU;
                BILLOW_UVS[point * 2 + 1] = planeZ * BILLOW_SCALE + billowV;
                SOOT_UVS[point * 2] = (planeX * turnCos - planeZ * turnSin) * SOOT_SCALE + sootU;
                SOOT_UVS[point * 2 + 1] = (planeX * turnSin + planeZ * turnCos) * SOOT_SCALE + sootV;
            }
        }
        return true;
    }

    /**
     * Hands a layer of the sky last {@link #prepare prepared} to the sink as quads, four vertices each, and returns how
     * many vertices it handed over (none for the sun by night).
     */
    public static int emit(Layer layer, VertexSink sink) {
        return switch (layer) {
            case SKY -> emitSphere(layer, 0, sink);
            case SUN -> emitSun(sink);
            case BILLOWS, SOOT -> emitSphere(layer, HORIZON_RING, sink);
        };
    }

    /** The sphere from a ring up to straight overhead, in the layer's colours. */
    private static int emitSphere(Layer layer, int firstRing, VertexSink sink) {
        for (int ring = firstRing; ring < RINGS - 1; ring++) {
            for (int segment = 0; segment < SEGMENTS; segment++) {
                int below = ring * (SEGMENTS + 1) + segment;
                int above = below + SEGMENTS + 1;
                emitVertex(layer, below, sink);
                emitVertex(layer, below + 1, sink);
                emitVertex(layer, above + 1, sink);
                emitVertex(layer, above, sink);
            }
        }
        return (RINGS - 1 - firstRing) * SEGMENTS * 4;
    }

    /** Hands one point of the sphere to the sink, in the layer's colour and texture coordinates. */
    private static void emitVertex(Layer layer, int point, VertexSink sink) {
        float x = DIRECTIONS[point * 3] * RADIUS;
        float y = DIRECTIONS[point * 3 + 1] * RADIUS;
        float z = DIRECTIONS[point * 3 + 2] * RADIUS;
        switch (layer) {
            case SKY -> sink.vertex(x, y, z, 0.0F, 0.0F,
                SKY_COLORS[point * 3], SKY_COLORS[point * 3 + 1], SKY_COLORS[point * 3 + 2], frameCover);
            case BILLOWS -> sink.vertex(x, y, z, BILLOW_UVS[point * 2], BILLOW_UVS[point * 2 + 1],
                BILLOW_COLORS[point * 3], BILLOW_COLORS[point * 3 + 1], BILLOW_COLORS[point * 3 + 2], 1.0F);
            case SOOT -> sink.vertex(x, y, z, SOOT_UVS[point * 2], SOOT_UVS[point * 2 + 1],
                SOOT_SHADES[point], SOOT_SHADES[point], SOOT_SHADES[point], 1.0F);
            case SUN -> throw new IllegalArgumentException("The sun is a quad of its own");
        }
    }

    /** The sun's smudge: a square on the sphere where the game would draw the sun, facing the camera. */
    private static int emitSun(VertexSink sink) {
        if (sunBrightness <= SUN_MIN_BRIGHTNESS) {
            return 0;
        }
        float sin = Mth.sin(frameSunAngle);
        float cos = Mth.cos(frameSunAngle);
        float centerX = -sin * RADIUS;
        float centerY = cos * RADIUS;
        // Across it: along its path through the sky, and north to south.
        float alongX = cos * SUN_HALF_WIDTH;
        float alongY = sin * SUN_HALF_WIDTH;
        float red = SUN_TINT[0] * sunBrightness;
        float green = SUN_TINT[1] * sunBrightness;
        float blue = SUN_TINT[2] * sunBrightness;
        sink.vertex(centerX - alongX, centerY - alongY, -SUN_HALF_WIDTH, 0.0F, 0.0F, red, green, blue, 1.0F);
        sink.vertex(centerX + alongX, centerY + alongY, -SUN_HALF_WIDTH, 1.0F, 0.0F, red, green, blue, 1.0F);
        sink.vertex(centerX + alongX, centerY + alongY, SUN_HALF_WIDTH, 1.0F, 1.0F, red, green, blue, 1.0F);
        sink.vertex(centerX - alongX, centerY - alongY, SUN_HALF_WIDTH, 0.0F, 1.0F, red, green, blue, 1.0F);
        return 4;
    }

    /** 0..1: how fiercely the firestorm burns: it flares up as the winter begins, then dies down to a smoulder. */
    private static float flare(ClientLevel level, float partialTick) {
        long age = NuclearWinter.ageTicks(level);
        if (age < 0) {
            return 0.0F;
        }
        float ticks = age + partialTick;
        return Math.min(1.0F, ticks / FLARE_RISE_TICKS) * Math.clamp(2.0F - ticks / FLARE_TICKS, 0.0F, 1.0F);
    }

    /** GLOW_FLOOR..1, wavering a little: how brightly the glow burns toward a segment of the horizon now. */
    private static float glowAround(int segment, double seconds) {
        double azimuth = segment * Math.PI * 2 / SEGMENTS;
        double waves = 0;
        for (double[] wave : GLOW_WAVES) {
            waves += wave[3] * Math.sin(wave[0] * azimuth + wave[1] * seconds + wave[2]);
        }
        double strength = GLOW_FLOOR + (1 - GLOW_FLOOR) * (waves + 1) / 2;
        return (float) (strength * (1 + FLICKER * Math.sin(FLICKER_WAVES * azimuth + FLICKER_SPEED * seconds)));
    }

    /** The first ring at or above the horizon, which the soot layers start from. */
    private static int firstRingAtHorizon() {
        int ring = 0;
        while (RING_ELEVATIONS[ring] < 0) {
            ring++;
        }
        return ring;
    }

    /** The unit direction of every point of the sphere, ring by ring from the bottom, as x, y and z in a row. */
    private static float[] directions() {
        float[] directions = new float[VERTICES * 3];
        for (int ring = 0; ring < RINGS; ring++) {
            float elevation = RING_ELEVATIONS[ring] * Mth.DEG_TO_RAD;
            for (int segment = 0; segment <= SEGMENTS; segment++) {
                float azimuth = segment * (float) (Math.PI * 2) / SEGMENTS;
                int offset = (ring * (SEGMENTS + 1) + segment) * 3;
                directions[offset] = Mth.cos(elevation) * Mth.cos(azimuth);
                directions[offset + 1] = Mth.sin(elevation);
                directions[offset + 2] = Mth.cos(elevation) * Mth.sin(azimuth);
            }
        }
        return directions;
    }
}
