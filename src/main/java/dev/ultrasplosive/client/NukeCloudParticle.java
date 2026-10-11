package dev.ultrasplosive.client;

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
        WAVE
    }

    private record Look(
        int lifetime, float baseSize, float growth, float peakAlpha, float fadeInEnd, float fadeOutStart,
        float horizontalDrag, float verticalDrag, float shade
    ) {
        static Look of(Kind kind, RandomSource random) {
            return switch (kind) {
                case SMOKE -> new Look(320 + random.nextInt(240), 2.2F + random.nextFloat() * 2.0F, 0.7F, 0.72F,
                    0.08F, 0.55F, 0.985F, 0.996F, 0.42F + random.nextFloat() * 0.33F);
                case FIRE -> new Look(120 + random.nextInt(60), 1.8F + random.nextFloat() * 1.4F, 0.7F, 0.95F,
                    0.08F, 0.55F, 0.985F, 0.996F, 0.0F);
                case WAVE -> new Look(32 + random.nextInt(16), 2.4F + random.nextFloat() * 1.6F, 1.2F, 0.80F,
                    0.10F, 0.45F, 0.965F, 0.97F, 0.70F + random.nextFloat() * 0.18F);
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
        this.hasPhysics = false;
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
        if (age++ >= lifetime) {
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
                // White-hot -> orange -> dark red -> soot over the first 60% of life.
                float heat = 1.0F - Mth.clamp(t / 0.6F, 0.0F, 1.0F);
                if (heat > 0.5F) {
                    float k = (heat - 0.5F) * 2.0F;
                    rCol = 1.0F;
                    gCol = Mth.lerp(k, 0.42F, 0.85F);
                    bCol = Mth.lerp(k, 0.08F, 0.45F);
                } else {
                    float k = heat * 2.0F;
                    rCol = Mth.lerp(k, 0.22F, 1.0F);
                    gCol = Mth.lerp(k, 0.20F, 0.42F);
                    bCol = Mth.lerp(k, 0.20F, 0.08F);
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
        }
    }

    @Override
    protected int getLightColor(float partialTick) {
        if (kind == Kind.FIRE && age < lifetime * 0.6F) {
            return FULL_BRIGHT;
        }
        // Never let the cloud go fully black at night: floor the block-light term, keep the sky-light term.
        int light = super.getLightColor(partialTick);
        int block = Math.max((light >> 4) & 0xF, MIN_BLOCK_LIGHT);
        int sky = (light >> 20) & 0xF;
        return sky << 20 | block << 4;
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
