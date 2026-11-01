package dev.ultrasplosive.client;

import dev.ultrasplosive.network.SundialPlumePayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Sundial's fireball and mushroom cloud as seen from far away, beyond where the particle cloud reaches: drawn into
 * the sky on 26.x by SkyRendererMixin, so they stand over the horizon wherever the player is in the dimension. This
 * class keeps the blasts and works out, for a frame, where each one stands in the sky and how bright it glows; the
 * mixin only draws what it is given.
 *
 * <p>Sky units: the sprites are drawn on a plane 100 units in front of the camera, toward the blast, so a point
 * {@code h} blocks above the camera and {@code d} blocks away stands {@code 100 h / d} units up.
 */
public final class SkyPlumeClient {
    /** The plane the sprites are drawn on, in sky units in front of the camera. */
    public static final float SKY_DISTANCE = 100.0F;
    /** How tall the cloud stands once risen, in blocks; its sprite is as wide as tall. */
    private static final double PLUME_HEIGHT = 2600.0;
    private static final int PLUME_RISE_TICKS = 20 * 120;
    /** The cloud glows bright while risen, then dims to embers and is gone after this long. */
    private static final int PLUME_GLOW_TICKS = 20 * 120;
    private static final int PLUME_LIFETIME_TICKS = 20 * 60 * 12;
    private static final double FIREBALL_RADIUS = 700.0;
    private static final int FIREBALL_GROW_TICKS = 30;
    private static final int FIREBALL_TICKS = 20 * 30;
    /** Within this the particle cloud is in view and the sky one stays out of its way; it is fully there beyond FAR. */
    private static final double NEAR = 1200.0;
    private static final double FAR = 2000.0;
    /** How far toward embers the fog turns, looking straight at a blast whose cloud glows its brightest. */
    private static final float HORIZON_GLOW = 0.55F;
    private static final List<Plume> PLUMES = new ArrayList<>();
    private static ClientLevel activeLevel;

    private SkyPlumeClient() {
    }

    /** One sprite to draw this frame: its direction, its rectangle on the sky plane and its tint. */
    public record Sprite(float azimuth, float halfWidth, float bottom, float top, float red, float green, float blue, float alpha) {
    }

    /** What to draw for one blast this frame; either may be null. */
    public record Frame(Sprite fireball, Sprite plume) {
    }

    public static void receive(SundialPlumePayload payload) {
        ClientLevel level = currentLevel();
        if (level != null) {
            PLUMES.add(new Plume(new Vec3(payload.x(), payload.y(), payload.z()), level.getGameTime()));
        }
    }

    /** Every blast's sprites, as seen from the camera this frame. */
    public static List<Frame> frames(Vec3 camera, float partialTick) {
        ClientLevel level = currentLevel();
        if (level == null || PLUMES.isEmpty()) {
            return List.of();
        }
        double now = level.getGameTime() + partialTick;
        List<Frame> frames = new ArrayList<>(PLUMES.size());
        for (Plume plume : PLUMES) {
            double dx = plume.center.x - camera.x;
            double dz = plume.center.z - camera.z;
            double distance = Math.hypot(dx, dz);
            float visibility = (float) Mth.clamp((distance - NEAR) / (FAR - NEAR), 0.0, 1.0);
            if (visibility <= 0) {
                continue;
            }
            // Rotating the view by this about the vertical turns straight ahead (-z) toward the blast.
            float azimuth = (float) Math.atan2(-dx, -dz);
            double age = now - plume.started;
            double scale = SKY_DISTANCE / distance;
            double ground = plume.center.y - camera.y;
            frames.add(new Frame(fireball(age, azimuth, ground, scale, visibility), plume(age, azimuth, ground, scale, visibility)));
        }
        return frames;
    }

    /** The fireball: swells in a moment, white-hot, and climbs as it cools to orange and fades in half a minute. */
    private static Sprite fireball(double age, float azimuth, double ground, double scale, float visibility) {
        if (age >= FIREBALL_TICKS) {
            return null;
        }
        float life = (float) (age / FIREBALL_TICKS);
        double radius = FIREBALL_RADIUS * Math.min(1.0, 0.25 + age / FIREBALL_GROW_TICKS);
        double middle = ground + radius + FIREBALL_RADIUS * 1.5 * life;
        float fade = (1 - life) * (1 - life) * visibility;
        return new Sprite(azimuth, (float) (radius * scale), (float) ((middle - radius) * scale), (float) ((middle + radius) * scale),
            1.0F, Mth.lerp(life, 0.95F, 0.55F), Mth.lerp(life, 0.85F, 0.2F), fade);
    }

    /** The cloud: rises for two minutes glowing orange from the fire inside, then dims to a dull red and is gone. */
    private static Sprite plume(double age, float azimuth, double ground, double scale, float visibility) {
        double risen = 1 - Math.pow(1 - Math.min(1.0, age / PLUME_RISE_TICKS), 2.5);
        double height = PLUME_HEIGHT * Math.max(0.12, risen);
        float cooling = (float) Mth.clamp(age / PLUME_LIFETIME_TICKS * 2, 0.0, 1.0);
        return new Sprite(azimuth, (float) (height / 2 * scale), (float) (ground * scale), (float) ((ground + height) * scale),
            1.0F, Mth.lerp(cooling, 0.62F, 0.3F), Mth.lerp(cooling, 0.32F, 0.12F), glow(age) * visibility * 0.9F);
    }

    /** 0..1: how brightly the cloud glows at an age: fully while it rises, then dimming to embers until it is gone. */
    private static float glow(double age) {
        float fadeIn = (float) Math.min(1.0, age / 60.0);
        float glow = 1.0F;
        if (age >= PLUME_GLOW_TICKS) {
            glow = (float) Mth.clamp(1.0 - (age - PLUME_GLOW_TICKS) / (PLUME_LIFETIME_TICKS - PLUME_GLOW_TICKS), 0.0, 1.0);
            glow = 0.15F + 0.85F * glow * glow;
        }
        float end = (float) Mth.clamp(1.0 - (age - (PLUME_LIFETIME_TICKS - 1200)) / 1200.0, 0.0, 1.0);
        return fadeIn * glow * end;
    }

    /**
     * The fire on the horizon: looking toward a blast while its cloud still glows pulls the fog colour (red, green and
     * blue in x, y and z) toward embers, so wherever the player is, they can tell which way the world ended.
     */
    public static void onFogColor(Camera camera, Vector3f color) {
        ClientLevel level = currentLevel();
        if (level == null || PLUMES.isEmpty() || camera.getFluidInCamera() != FogType.NONE) {
            return;
        }
        Vec3 position = camera.getPosition();
        Vector3fc look = camera.getLookVector();
        double lookLength = Math.hypot(look.x(), look.z());
        if (lookLength < 1.0E-3) {
            return;
        }
        double now = level.getGameTime();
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
                // Closer in the cloud itself is in view, and tinting the fog would only paint the land over.
                float beyondCloud = (float) Mth.clamp((distance - NEAR) / (FAR - NEAR), 0.0, 1.0);
                strongest = Math.max(strongest, (float) (facing * facing * facing) * glow(now - plume.started) * beyondCloud);
            }
        }
        float weight = HORIZON_GLOW * strongest;
        if (weight > 0) {
            color.set(Mth.lerp(weight, color.x(), 0.62F), Mth.lerp(weight, color.y(), 0.22F), Mth.lerp(weight, color.z(), 0.07F));
        }
    }

    /** The level the plumes belong to; switching worlds or dimensions drops them, and burned-out ones go too. */
    private static ClientLevel currentLevel() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != activeLevel) {
            PLUMES.clear();
            activeLevel = level;
        }
        if (level != null) {
            long now = level.getGameTime();
            PLUMES.removeIf(plume -> now - plume.started > PLUME_LIFETIME_TICKS);
        }
        return level;
    }

    private record Plume(Vec3 center, long started) {
    }
}
