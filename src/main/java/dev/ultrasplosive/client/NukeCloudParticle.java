package dev.ultrasplosive.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A single huge, slow, long-lived puff. The mushroom cloud is built from a few thousand of these rather than
 * tens of thousands of vanilla smoke particles, which keeps it under the client's particle cap and cheap to tick.
 */
public final class NukeCloudParticle extends TextureSheetParticle {
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final int MIN_BLOCK_LIGHT = 7;

    /** The looks share one texture and class; only timing, size, color and drag differ. */
    public enum Kind {
        /** Long-lived gray body of the mushroom cloud. */
        SMOKE,
        /** Starts white-hot and cools to soot; the fireball and the glowing stem base. */
        FIRE,
        /** Short-lived pale dust wall that races outward along the ground. */
        WAVE,
        /** Pure white condensation of the Wilson cloud: a dome that flashes into being and is gone in seconds. */
        WILSON,
        /** Steam and spray: the water around ground zero boiling off, the spray column of an underwater burst. */
        STEAM,
        /** Embers: small glowing motes drifting up from the molten crater floor for minutes afterwards. */
        EMBER,
        /** Black rain: a dark drop that falls under gravity and dies where it lands. */
        RAIN
    }

    private record Look(
        int lifetime, float baseSize, float growth, float peakAlpha, float fadeInEnd, float fadeOutStart,
        float horizontalDrag, float verticalDrag, float shade
    ) {
        static Look of(Kind kind, RandomSource random) {
            return switch (kind) {
                // Big, dark, slow and long-lived: the cloud should dominate the sky for the better part of a minute.
                case SMOKE -> new Look(420 + random.nextInt(340), 3.0F + random.nextFloat() * 2.6F, 0.8F, 0.82F,
                    0.08F, 0.55F, 0.985F, 0.996F, 0.30F + random.nextFloat() * 0.32F);
                // The fire lives 13-18 s so the red afterglow lingers in the lower cloud long after the flash.
                case FIRE -> new Look(260 + random.nextInt(100), 2.4F + random.nextFloat() * 2.0F, 0.9F, 0.95F,
                    0.06F, 0.60F, 0.985F, 0.996F, 0.0F);
                case WAVE -> new Look(40 + random.nextInt(20), 3.5F + random.nextFloat() * 2.0F, 1.2F, 0.88F,
                    0.10F, 0.45F, 0.965F, 0.97F, 0.66F + random.nextFloat() * 0.18F);
                // Rides the shell at constant speed (no drag) and fades fast: the dome is there and then it is not.
                case WILSON -> new Look(26 + random.nextInt(14), 5.0F + random.nextFloat() * 3.0F, 0.6F, 0.55F,
                    0.15F, 0.40F, 1.0F, 1.0F, 0.97F);
                // Bright and billowing, longer-lived than dust but not as long as the smoke it mixes with.
                case STEAM -> new Look(180 + random.nextInt(160), 3.2F + random.nextFloat() * 2.4F, 0.9F, 0.78F,
                    0.08F, 0.50F, 0.985F, 0.994F, 0.90F + random.nextFloat() * 0.08F);
                // Small and slow; the shade field carries the per-ember warmth (0 red-hot .. 1 yellow).
                case EMBER -> new Look(60 + random.nextInt(60), 0.7F + random.nextFloat() * 0.8F, 0.4F, 0.6F,
                    0.2F, 0.45F, 0.98F, 0.995F, random.nextFloat());
                // Drawn as a vertical streak (see render), so the size here is the streak's scale, not a quad.
                case RAIN -> new Look(60, 0.22F + random.nextFloat() * 0.12F, 0.0F, 0.9F,
                    0.05F, 0.95F, 1.0F, 1.0F, 0.10F + random.nextFloat() * 0.08F);
            };
        }
    }

    private final Kind kind;
    private final Look look;
    private final float spin;

    private NukeCloudParticle(
        ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites, Kind kind
    ) {
        super(level, x, y, z);
        pickSprite(sprites);
        this.kind = kind;
        this.look = Look.of(kind, random);
        this.xd = xd;
        this.yd = yd;
        this.zd = zd;
        // The cloud lives in open air; skipping block collision is the biggest per-particle CPU saving available.
        // Rain is the exception: it has to stop where it lands.
        this.hasPhysics = kind == Kind.RAIN;
        this.gravity = 0.0F;
        this.lifetime = look.lifetime();
        this.quadSize = look.baseSize();
        this.spin = (random.nextFloat() - 0.5F) * 0.012F;
        this.roll = random.nextFloat() * Mth.TWO_PI;
        this.oRoll = roll;
        updateAppearance(0.0F);
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        oRoll = roll;
        if (age++ >= lifetime || (kind == Kind.RAIN && onGround)) {
            remove();
            return;
        }
        move(xd, yd, zd);
        // Horizontal motion bleeds off; for the cloud the slow vertical decay roughly tracks its easing rise,
        // for the blast wave the stronger drag mirrors the front losing speed as it spreads.
        xd *= look.horizontalDrag();
        zd *= look.horizontalDrag();
        yd *= look.verticalDrag();
        roll += spin;
        updateAppearance((float) age / lifetime);
    }

    private void updateAppearance(float t) {
        quadSize = look.baseSize() * (1.0F + look.growth() * t);
        float fadeIn = Mth.clamp(t / look.fadeInEnd(), 0.0F, 1.0F);
        float fadeOut = Mth.clamp((1.0F - t) / (1.0F - look.fadeOutStart()), 0.0F, 1.0F);
        alpha = look.peakAlpha() * fadeIn * fadeOut;

        switch (kind) {
            case FIRE -> {
                // White-hot -> orange in the first 12% of life, then a long slide through deep red that only
                // chokes into soot over the last 20%. The red stage is where the cloud looks most threatening.
                if (t < 0.12F) {
                    float k = 1.0F - t / 0.12F;
                    rCol = 1.0F;
                    gCol = Mth.lerp(k, 0.45F, 0.88F);
                    bCol = Mth.lerp(k, 0.08F, 0.50F);
                } else if (t < 0.8F) {
                    float k = (t - 0.12F) / 0.68F;
                    rCol = Mth.lerp(k, 1.0F, 0.62F);
                    gCol = Mth.lerp(k, 0.45F, 0.10F);
                    bCol = Mth.lerp(k, 0.08F, 0.06F);
                } else {
                    float k = (t - 0.8F) / 0.2F;
                    rCol = Mth.lerp(k, 0.62F, 0.20F);
                    gCol = Mth.lerp(k, 0.10F, 0.18F);
                    bCol = Mth.lerp(k, 0.06F, 0.18F);
                }
            }
            case SMOKE -> {
                // Smoke lightens slightly as it ages and thins out.
                float c = look.shade() * (0.78F + 0.22F * t);
                rCol = c;
                gCol = c;
                bCol = Math.min(1.0F, c * 1.04F);
            }
            case WAVE -> {
                // Pale, faintly warm dust.
                float c = look.shade();
                rCol = c;
                gCol = c * 0.96F;
                bCol = c * 0.90F;
            }
            case WILSON -> {
                rCol = look.shade();
                gCol = look.shade();
                bCol = 1.0F;
            }
            case STEAM -> {
                // White with a cool cast that greys slightly as it thins.
                float c = look.shade() * (1.0F - 0.12F * t);
                rCol = c * 0.97F;
                gCol = c * 0.99F;
                bCol = Math.min(1.0F, c * 1.03F);
            }
            case EMBER -> {
                // Orange to yellow when young, dulling to deep red as it rises and cools.
                float cool = 1.0F - t;
                rCol = 0.55F + 0.45F * cool;
                gCol = (0.18F + 0.35F * look.shade()) * cool;
                bCol = 0.04F * cool;
            }
            case RAIN -> {
                float c = look.shade();
                rCol = c;
                gCol = c;
                bCol = c * 1.15F;
            }
        }
    }

    @Override
    protected int getLightColor(float partialTick) {
        if ((kind == Kind.FIRE && age < lifetime * 0.8F) || (kind == Kind.EMBER && age < lifetime * 0.7F)) {
            return FULL_BRIGHT;
        }
        // Never let the cloud go fully black at night: floor the block-light term, keep the sky-light term.
        int light = super.getLightColor(partialTick);
        int block = Math.max((light >> 4) & 0xF, MIN_BLOCK_LIGHT);
        int sky = (light >> 20) & 0xF;
        return sky << 20 | block << 4;
    }

    /** Rain is drawn as a thin vertical streak that turns to face the camera, like vanilla's weather does. */
    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTicks) {
        if (kind != Kind.RAIN) {
            super.render(buffer, camera, partialTicks);
            return;
        }
        Vec3 cameraPos = camera.getPosition();
        float px = (float) (Mth.lerp(partialTicks, xo, x) - cameraPos.x());
        float py = (float) (Mth.lerp(partialTicks, yo, y) - cameraPos.y());
        float pz = (float) (Mth.lerp(partialTicks, zo, z) - cameraPos.z());
        Quaternionf rotation = new Quaternionf().rotationY((float) Math.toRadians(-camera.getYRot()));
        float halfWidth = quadSize * 0.16F;
        float halfHeight = quadSize * 2.4F;
        Vector3f[] corners = {
            new Vector3f(-halfWidth, -halfHeight, 0.0F), new Vector3f(-halfWidth, halfHeight, 0.0F),
            new Vector3f(halfWidth, halfHeight, 0.0F), new Vector3f(halfWidth, -halfHeight, 0.0F),
        };
        for (Vector3f corner : corners) {
            corner.rotate(rotation).add(px, py, pz);
        }
        int light = getLightColor(partialTicks);
        float u0 = getU0();
        float u1 = getU1();
        float v0 = getV0();
        float v1 = getV1();
        buffer.addVertex(corners[0].x(), corners[0].y(), corners[0].z()).setUv(u1, v1).setColor(rCol, gCol, bCol, alpha).setLight(light);
        buffer.addVertex(corners[1].x(), corners[1].y(), corners[1].z()).setUv(u1, v0).setColor(rCol, gCol, bCol, alpha).setLight(light);
        buffer.addVertex(corners[2].x(), corners[2].y(), corners[2].z()).setUv(u0, v0).setColor(rCol, gCol, bCol, alpha).setLight(light);
        buffer.addVertex(corners[3].x(), corners[3].y(), corners[3].z()).setUv(u0, v1).setColor(rCol, gCol, bCol, alpha).setLight(light);
    }

    @Override
    public AABB getRenderBoundingBox(float partialTicks) {
        // The default box is ~1 block; a 10-block quad would be frustum-culled while still partly on screen.
        double reach = quadSize * 1.5;
        return new AABB(x - reach, y - reach, z - reach, x + reach, y + reach, z + reach);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public record Provider(SpriteSet sprites, Kind kind) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(
            SimpleParticleType type, ClientLevel level, double x, double y, double z, double xd, double yd, double zd
        ) {
            return new NukeCloudParticle(level, x, y, z, xd, yd, zd, sprites, kind);
        }
    }
}
