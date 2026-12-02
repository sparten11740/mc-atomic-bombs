package dev.atomicbombs.client;

import dev.atomicbombs.detonation.blast.MushroomCloud;
import dev.atomicbombs.network.SkyPlumePayload;
import dev.atomicbombs.util.ClientClock;
import dev.atomicbombs.util.ColorRamp;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * A blast's fireball and mushroom cloud as seen from far away, beyond where the particle cloud reaches: drawn into
 * the sky by the version's sky mixin, so they stand over the horizon from anywhere in the dimension. The particles
 * fade out at the edge of the render distance, and this cloud fades in across that same edge to take over.
 * This class keeps the blasts and works out, for a frame, where each one stands in the sky and what colour it is;
 * the mixin only draws what it is given.
 *
 * <p>Each cloud is three sprites: its body, dark smoke laid over the sky, then the fire inside it and the fireball,
 * glows added on top, so the cloud is a black pillar by day and a red one by night.
 *
 * <p>Sky units: the sprites are drawn on a plane 100 units in front of the camera, toward the blast, so a point
 * {@code h} blocks above the camera and {@code d} blocks away stands {@code 100 h / d} units up.
 */
public final class SkyPlumeClient {
    /** The plane the sprites are drawn on, in sky units in front of the camera. */
    public static final float SKY_DISTANCE = 100.0F;
    /**
     * A blast's cloud at yield 1, matching the particle column (130 blocks of stem under the cap) and its timing:
     * it thins away with the particle cloud and is gone when the last smoke puffs the blast sent out at full strength
     * are. Everything scales with the yield. Sundial's is the cloud that towers over the whole dimension.
     */
    private static final Profile NUKE = new Profile(190.0, MushroomCloud.RISE_TICKS, 20 * 8, 20 * 25, 0.0F, 0.7F,
        MushroomCloud.FULL_EMIT_TICKS + NukeCloudParticle.SMOKE_LIFETIME_MAX, 24.0, 110, 170, 0.25);
    /** Sundial's cloud, which towers over the whole dimension and glows on as embers. */
    private static final Profile SUNDIAL = new Profile(2600.0, 20 * 120, 20 * 120, 20 * 60 * 10, 0.15F, 0.9F,
        MushroomCloud.SUNDIAL_FULL_EMIT_TICKS + NukeCloudParticle.SMOKE_LIFETIME_MAX, 700.0, 30, 20 * 30, 1.0);
    /** How many times the body is drawn over itself; see {@link #addPlume}. */
    private static final int BODY_PASSES = 3;
    /**
     * The sky cloud fades in from this share of the particles' reach outward. At the edge of the render distance that
     * is the last tenth, where the game's fog swallows the particle cloud. Any nearer and it would hang in the sky
     * behind a particle cloud still in plain view, its cap above theirs.
     */
    private static final double FADE_IN_START = 0.9;
    /** How far toward embers the fog turns, looking straight at a blast whose cloud glows its brightest. */
    private static final float HORIZON_GLOW = 0.55F;
    /** The blasts whose clouds are still in the sky. */
    private static final List<Plume> PLUMES = new ArrayList<>();

    private SkyPlumeClient() {
    }

    /**
     * The shape and timing of one kind of cloud: how tall it stands once risen (its sprite is as wide as tall), how
     * long it takes to rise, how long the fire inside glows at full strength, how long it then takes to dim and to
     * what share of its strength (a Fat Man's fire goes out in half a minute; Sundial's keeps glowing as embers), how
     * bright the glow is at most, how long the cloud lasts, the fireball's radius, how long it takes to swell and how
     * long it lasts, and how far round the horizon its glow tints the fog for each unit of its size (up to all of it).
     */
    private record Profile(
        double height, int riseTicks, int glowTicks, int glowFadeTicks, float glowFloor, float glowStrength, int lifetimeTicks,
        double fireballRadius, int fireballGrowTicks, int fireballTicks, double horizonPerSize
    ) {
    }

    /** One sprite to draw this frame: its direction, its rectangle on the sky plane, its tint and how it blends. */
    public record Sprite(Kind kind, float azimuth, float halfWidth, float bottom, float top, float red, float green, float blue, float alpha) {
        /** Whether the sprite is light added onto the sky (the glows) or smoke laid over it (the body). */
        public boolean additive() {
            return kind != Kind.BODY;
        }
    }

    /** Which texture a sprite is drawn with: the plume for the body and its glow, the fireball for itself. */
    public enum Kind {
        BODY, GLOW, FIREBALL
    }

    /** A blast has gone off: puts its cloud in the sky from now, sized for its yield, or Sundial's. */
    public static void receive(SkyPlumePayload payload) {
        ClientLevel level = currentLevel();
        if (level != null) {
            Vec3 center = new Vec3(payload.x(), payload.y(), payload.z());
            PLUMES.add(new Plume(center, ClientClock.ticks(level), payload.sundial() ? SUNDIAL : NUKE, payload.sundial() ? 1.0 : payload.yield(),
                MushroomCloud.particleReach(payload.yield())));
        }
    }

    /** Every blast's sprites, as seen from the camera this frame, in the order they are to be drawn. */
    public static List<Sprite> sprites(Vec3 camera, float partialTick) {
        ClientLevel level = currentLevel();
        if (level == null || PLUMES.isEmpty()) {
            return List.of();
        }
        double now = ClientClock.time(level, partialTick);
        // Daylight on the smoke: by night the body is as dark as the sky and only the glow shows.
        float daylight = 1.0F - level.getSkyDarken() / 11.0F;
        List<Sprite> sprites = new ArrayList<>(PLUMES.size() * 3);
        for (Plume plume : PLUMES) {
            double dx = plume.center.x - camera.x;
            double dz = plume.center.z - camera.z;
            double distance = Math.hypot(dx, dz);
            float visibility = visibility(plume, distance);
            if (visibility <= 0) {
                continue;
            }
            // Rotating the view by this about the vertical turns straight ahead (-z) toward the blast.
            float azimuth = (float) Math.atan2(-dx, -dz);
            double age = now - plume.started;
            double scale = SKY_DISTANCE / distance;
            double ground = plume.center.y - camera.y;
            addPlume(sprites, plume, age, azimuth, ground, scale, visibility, daylight);
            Sprite fireball = fireball(plume, age, azimuth, ground, scale, visibility);
            if (fireball != null) {
                sprites.add(fireball);
            }
        }
        return sprites;
    }

    /**
     * 0..1: how much of a blast's sky cloud shows at a distance. Its particle cloud fades out toward the edge of the
     * render distance (or stops where the blast no longer sends puffs, if that is nearer), and the sky cloud fades in
     * over the same span to take its place.
     */
    private static float visibility(Plume plume, double distance) {
        return handover(distance, Math.min(plume.particleReach, renderReach()));
    }

    /**
     * 0..1: how far the sky has taken over from the particles at a distance from the camera, out of a reach: not at all
     * short of the last part of it, wholly at its edge. The particle cloud fades out across the same span
     * (NukeCloudParticle) as the sky cloud fades in: the fog alone would leave it standing there, a pale ghost in the
     * fog's colour, in front of the sky cloud.
     */
    public static float handover(double distance, double reach) {
        double near = reach * FADE_IN_START;
        return (float) Math.clamp((distance - near) / (reach - near), 0.0, 1.0);
    }

    /** How far the world is drawn, in blocks: the fog closes in toward it. */
    public static double renderReach() {
        return Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0;
    }

    /**
     * The reach the particle cloud standing over a spot hands over to the sky cloud across: the same as the sky cloud
     * of the blast nearest that spot fades in over, so the two never show at once.
     */
    public static double reachAt(double x, double z) {
        double reach = renderReach();
        double nearest = Double.MAX_VALUE;
        for (Plume plume : PLUMES) {
            double dx = plume.center.x - x;
            double dz = plume.center.z - z;
            double distance = dx * dx + dz * dz;
            if (distance < nearest) {
                nearest = distance;
                reach = Math.min(plume.particleReach, renderReach());
            }
        }
        return reach;
    }

    /** The fireball: swells in a moment, white-hot, and climbs as it cools to orange and fades. */
    private static Sprite fireball(Plume plume, double age, float azimuth, double ground, double scale, float visibility) {
        Profile profile = plume.profile;
        if (age >= profile.fireballTicks) {
            return null;
        }
        float life = (float) (age / profile.fireballTicks);
        double full = profile.fireballRadius * plume.size;
        double radius = full * Math.min(1.0, 0.25 + age / profile.fireballGrowTicks);
        double middle = ground + radius + full * 1.5 * life;
        float fade = (1 - life) * (1 - life) * visibility;
        return new Sprite(Kind.FIREBALL, azimuth, (float) (radius * scale), (float) ((middle - radius) * scale), (float) ((middle + radius) * scale),
            1.0F, Mth.lerp(life, 0.95F, 0.55F), Mth.lerp(life, 0.85F, 0.2F), fade);
    }

    /**
     * The cloud: rises glowing orange from the fire inside, then dims to a dull red and is gone. Its body is drawn
     * first, soot that lightens to grey as the fire dies, and the glow is added over it.
     */
    private static void addPlume(
        List<Sprite> sprites, Plume plume, double age, float azimuth, double ground, double scale, float visibility, float daylight
    ) {
        Profile profile = plume.profile;
        // Eased out the same way as the particle column's rise (MushroomCloud.riseFraction), so the two climb together.
        double risen = 1 - Math.pow(1 - Math.min(1.0, age / profile.riseTicks), 2.0);
        double height = profile.height * plume.size * Math.max(0.12, risen);
        // The sprite is the finished mushroom, but the particle cloud's cap only spreads over its first seconds
        // (MushroomCloud's cap timeline, the same at every yield): the sprite starts narrow, a column with a small
        // head, and widens to its full cap at the same pace, so the two agree where both are in view.
        double capGrowth = Math.clamp((age - MushroomCloud.CAP_START_TICKS)
            / (double) (MushroomCloud.CAP_FULL_TICKS - MushroomCloud.CAP_START_TICKS), 0.0, 1.0);
        double width = height * (0.35 + 0.65 * capGrowth * (2.0 - capGrowth));
        float halfWidth = (float) (width / 2 * scale);
        float bottom = (float) (ground * scale);
        float top = (float) ((ground + height) * scale);
        float glow = glow(profile, age);
        float cooling = (float) Math.clamp(age / profile.lifetimeTicks * 2, 0.0, 1.0);
        float presence = presence(profile, age) * visibility;
        // Soot while the fire still glows inside, greying as it cools and thins; a little of the glow's warmth leaks
        // into the body's colour, so its outline reads against a dusk sky. The plume sprite is at most about half
        // opaque where the smoke is thickest (it was drawn as a glow), so the body is laid down several times to
        // read as a solid mass rather than a haze.
        float shade = (0.10F + 0.22F * cooling) * (0.35F + 0.65F * daylight);
        Sprite body = new Sprite(Kind.BODY, azimuth, halfWidth, bottom, top,
            shade + 0.1F * glow, shade + 0.04F * glow, shade, presence * 0.92F);
        for (int pass = 0; pass < BODY_PASSES; pass++) {
            sprites.add(body);
        }
        sprites.add(new Sprite(Kind.GLOW, azimuth, halfWidth, bottom, top,
            1.0F, Mth.lerp(cooling, 0.62F, 0.3F), Mth.lerp(cooling, 0.32F, 0.12F), glow * visibility * profile.glowStrength));
    }

    /** 0..1: how much of the cloud is there at an age: it forms over the first seconds and thins away at the end. */
    private static float presence(Profile profile, double age) {
        float fadeIn = (float) Math.min(1.0, age / 60.0);
        int fadeOut = profile.lifetimeTicks / 4;
        float end = (float) Math.clamp(1.0 - (age - (profile.lifetimeTicks - fadeOut)) / fadeOut, 0.0, 1.0);
        return fadeIn * end;
    }

    /** 0..1: how brightly the cloud glows at an age: fully at first, then dimming to its floor until it is gone. */
    private static float glow(Profile profile, double age) {
        float fadeIn = (float) Math.min(1.0, age / 60.0);
        float glow = 1.0F;
        if (age >= profile.glowTicks) {
            glow = (float) Math.clamp(1.0 - (age - profile.glowTicks) / profile.glowFadeTicks, 0.0, 1.0);
            glow = profile.glowFloor + (1.0F - profile.glowFloor) * glow * glow;
        }
        float end = (float) Math.clamp(1.0 - (age - (profile.lifetimeTicks - 1200)) / 1200.0, 0.0, 1.0);
        return fadeIn * glow * end;
    }

    /**
     * The fire on the horizon: looking toward a blast while its cloud still glows pulls the fog colour (red, green and
     * blue in x, y and z) toward embers, so wherever the player is, they can tell which way the world ended. A Fat
     * Man's cloud does it in proportion to its size.
     */
    public static void onFogColor(Camera camera, Vector3f color) {
        ClientLevel level = currentLevel();
        if (level == null || PLUMES.isEmpty()) {
            return;
        }
        Vec3 position = camera.getPosition();
        Vector3fc look = camera.getLookVector();
        double lookLength = Math.hypot(look.x(), look.z());
        if (lookLength < 1.0E-3) {
            return;
        }
        double now = ClientClock.ticks(level);
        float strongest = 0;
        for (Plume plume : PLUMES) {
            double dx = plume.center.x - position.x;
            double dz = plume.center.z - position.z;
            double distance = Math.hypot(dx, dz);
            if (distance < 1.0) {
                continue;
            }
            double facing = (dx * look.x() + dz * look.z()) / (distance * lookLength);
            if (facing > 0) {
                float reach = (float) Math.min(1.0, plume.size * plume.profile.horizonPerSize);
                // Closer in the particle cloud itself is in view, and tinting the fog would only paint the land over;
                // the tint comes in with the sky cloud as it takes over.
                strongest = Math.max(strongest, (float) (facing * facing * facing) * glow(plume.profile, now - plume.started)
                    * reach * visibility(plume, distance));
            }
        }
        float weight = HORIZON_GLOW * strongest;
        if (weight > 0) {
            ColorRamp.pull(color, weight, 0.62F, 0.22F, 0.07F);
        }
    }

    /** The client's level (see ClientLevels), with the plumes that have burned out dropped. */
    private static ClientLevel currentLevel() {
        ClientLevel level = ClientLevels.current();
        if (level != null) {
            long now = ClientClock.ticks(level);
            PLUMES.removeIf(plume -> now - plume.started > plume.profile.lifetimeTicks);
        }
        return level;
    }

    /** Drops every plume as the player leaves the level. */
    public static void forget() {
        PLUMES.clear();
    }

    /**
     * One blast's cloud: where, when, which kind, its size relative to the kind's yield-1 shape, and how far off its
     * particle cloud can be seen ({@link MushroomCloud#particleReach}).
     */
    private record Plume(Vec3 center, long started, Profile profile, double size, double particleReach) {
    }
}
