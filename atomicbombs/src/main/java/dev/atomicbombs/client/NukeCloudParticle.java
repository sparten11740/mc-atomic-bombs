package dev.atomicbombs.client;

import dev.atomicbombs.detonation.GnomonBurst;
import dev.atomicbombs.util.ColorRamp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
//? if >=1.21.9 {
/*import net.minecraft.client.particle.SingleQuadParticle;
*///?} else {
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
//?}
//? if >=26.1 {
/*import net.minecraft.util.LightCoordsUtil;
*///?} else {
import net.minecraft.client.renderer.LightTexture;
//?}

/**
 * A single huge, slow, long-lived puff. The mushroom cloud is built from a few thousand of these rather than
 * tens of thousands of vanilla smoke particles, which keeps it under the client's particle cap and cheap to tick.
 */
//? if >=1.21.9 {
/*public final class NukeCloudParticle extends SingleQuadParticle {
*///?} else {
public final class NukeCloudParticle extends TextureSheetParticle {
//?}

    private static final int MIN_BLOCK_LIGHT = 7;
    /** How long a smoke puff lives, in ticks: the cloud lingers this long at most after the last is sent out. */
    private static final int SMOKE_LIFETIME_MIN = 420;
    public static final int SMOKE_LIFETIME_MAX = 760;
    /**
     * Fire: white-hot to orange in the first 12% of life, then a long slide through deep red that only chokes into
     * soot over the last 20%. The red stage is where the cloud looks most threatening.
     */
    private static final ColorRamp FIRE_COLORS = new ColorRamp(new float[] {0.0F, 0.12F, 0.8F, 1.0F}, new float[][] {
        {1.0F, 0.88F, 0.50F}, {1.0F, 0.45F, 0.08F}, {0.62F, 0.10F, 0.06F}, {0.20F, 0.18F, 0.18F},
    });
    /**
     * Gnomon's fireball: out of the white heat into a hard orange at once, red soon after, and black smoke for the
     * last third, so the puffs that have gone furthest curl round the fire as a dark rim.
     */
    private static final ColorRamp FIREBALL_COLORS = new ColorRamp(new float[] {0.0F, 0.15F, 0.45F, 0.7F, 1.0F}, new float[][] {
        {1.0F, 0.95F, 0.70F}, {1.0F, 0.55F, 0.06F}, {0.90F, 0.22F, 0.03F}, {0.20F, 0.10F, 0.08F}, {0.10F, 0.09F, 0.09F},
    });
    /**
     * A flame streaming past inside a blast's fireball: a hard yellow, brighter than the fire it flies through and
     * never as pale as the flash still clearing, burning down to red.
     */
    private static final ColorRamp FLAME_COLORS = new ColorRamp(new float[] {0.0F, 0.3F, 1.0F}, new float[][] {
        {1.0F, 0.95F, 0.55F}, {1.0F, 0.70F, 0.12F}, {0.95F, 0.32F, 0.04F},
    });
    /** Scratch for the colour ramps: particles only tick on the client thread, one at a time. */
    private static final float[] RGB = new float[3];
    /** The share of its life a puff of each kind of fire glows by itself; after that it is smoke, lit by the world. */
    private static final float FIRE_GLOW_SHARE = 0.8F;
    private static final float FIREBALL_GLOW_SHARE = 0.6F;
    private static final float EMBER_GLOW_SHARE = 0.7F;
    /** On every beat of Gnomon's fireball its puffs swell by this share of their size, and flare this much whiter. */
    private static final float THROB_SWELL = 0.3F;
    private static final float THROB_FLARE = 0.45F;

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
        /**
         * A short, fierce burst of fire: Gnomon's fireball boiling out of Sundial in the second before Sundial follows.
         * Thrown out fast, it brakes hard, swells and cools from white-hot to black smoke within a couple of seconds,
         * throbbing to the fireball's beat while it burns.
         */
        FIREBALL,
        /**
         * A small, quick lick of flame that flies straight and is gone within a second: the fire streaming past a
         * player inside a fireball, the white heat at the heart of Gnomon's. Drawn solid, ahead of every other puff:
         * a puff hides whatever is drawn after it and lies behind it, even where it is all but clear, so among the
         * puffs of a cloud a flame drawn as they are would hardly ever show. Its fading eats it away from the edge.
         */
        FLAME
    }

    private record Look(
        int lifetime, float baseSize, float growth, float peakAlpha, float fadeInEnd, float fadeOutStart,
        float horizontalDrag, float verticalDrag, float shade
    ) {
        static Look of(Kind kind, RandomSource random) {
            return switch (kind) {
                // Big, dark, slow and long-lived: the cloud should dominate the sky for the better part of a minute.
                case SMOKE -> new Look(SMOKE_LIFETIME_MIN + random.nextInt(SMOKE_LIFETIME_MAX - SMOKE_LIFETIME_MIN), 3.8F + random.nextFloat() * 3.0F, 0.9F, 0.86F,
                    0.025F, 0.55F, 0.985F, 0.989F, 0.30F + random.nextFloat() * 0.32F);
                // Pops in at once and swells fast, so a fireball built of them boils within the second it has; some
                // are smoke within half of it, others burn to the end.
                case FIREBALL -> new Look(16 + random.nextInt(28), 1.6F + random.nextFloat() * 2.2F, 1.6F, 1.0F,
                    0.04F, 0.75F, 0.92F, 0.94F, 0.0F);
                // No drag: a flame keeps its pace past the player for the half second it lasts.
                case FLAME -> new Look(8 + random.nextInt(10), 0.35F + random.nextFloat() * 0.4F, 0.6F, 1.0F,
                    0.1F, 0.5F, 1.0F, 1.0F, 0.0F);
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
                    0.08F, 0.50F, 0.985F, 0.990F, 0.90F + random.nextFloat() * 0.08F);
                // Small and slow; the shade field carries the per-ember warmth (0 red-hot .. 1 yellow).
                case EMBER -> new Look(60 + random.nextInt(60), 0.7F + random.nextFloat() * 0.8F, 0.4F, 0.6F,
                    0.2F, 0.45F, 0.98F, 0.995F, random.nextFloat());
            };
        }
    }

    private final Kind kind;
    private final Look look;
    /** How much larger than usual this puff is drawn; larger clouds use larger puffs. */
    private final float size;
    private final float spin;
    /** Culling box, refreshed once per tick rather than allocated every frame. */
    private AABB renderBox;

    private NukeCloudParticle(
        ClientLevel level, double x, double y, double z, double xd, double yd, double zd, TextureAtlasSprite sprite, Kind kind, float size
    ) {
        //? if >=1.21.9 {
        /*super(level, x, y, z, sprite);
        *///?} else {
        super(level, x, y, z);
        setSprite(sprite);
        //?}
        this.kind = kind;
        this.look = Look.of(kind, random);
        this.size = size;
        this.xd = xd;
        this.yd = yd;
        this.zd = zd;
        // The cloud lives in open air; skipping block collision is the biggest per-particle CPU saving available.
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.lifetime = look.lifetime();
        this.quadSize = look.baseSize() * size;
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

    private AABB boxAround() {
        // The default box is ~1 block; a 10-block quad would be frustum-culled while still partly on screen. The
        // margin also covers the interpolation between the last tick's position and this one.
        double reach = quadSize * 1.5;
        return new AABB(x - reach, y - reach, z - reach, x + reach, y + reach, z + reach);
    }

    private void updateAppearance(float t) {
        quadSize = look.baseSize() * size * (1.0F + look.growth() * t);
        renderBox = boxAround();
        float fadeIn = Mth.clamp(t / look.fadeInEnd(), 0.0F, 1.0F);
        float fadeOut = Mth.clamp((1.0F - t) / (1.0F - look.fadeOutStart()), 0.0F, 1.0F);
        // Out toward the edge of the render distance the puff fades away as the sky cloud takes over.
        alpha = look.peakAlpha() * fadeIn * fadeOut * (1.0F - SkyPlumeClient.handover(distanceToCamera(), SkyPlumeClient.renderReach()));

        switch (kind) {
            case FIRE -> color(FIRE_COLORS.at(t, RGB));
            case FLAME -> color(FLAME_COLORS.at(t, RGB));
            case FIREBALL -> {
                color(FIREBALL_COLORS.at(t, RGB));
                // Most of the fireball's puffs are thrown out on a beat, so by their own age they all swell and flare
                // together on every beat after it; the few thrown out between beats ripple against them.
                float throb = (float) GnomonBurst.swell(age) * Math.max(0.0F, 1.0F - t / FIREBALL_GLOW_SHARE);
                quadSize *= 1.0F + THROB_SWELL * throb;
                gCol = Math.min(1.0F, gCol + THROB_FLARE * throb);
                bCol = Math.min(1.0F, bCol + THROB_FLARE * throb);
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
        }
    }

    /** How far the puff is from the camera across the ground, the way the game's fog measures it. */
    private double distanceToCamera() {
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return Math.hypot(x - camera.x, z - camera.z);
    }

    private void color(float[] rgb) {
        rCol = rgb[0];
        gCol = rgb[1];
        bCol = rgb[2];
    }

    /** Whether the puff still burns, and so shows at full brightness whatever the light where it is. */
    private boolean glowing() {
        float glowShare = switch (kind) {
            case FIRE -> FIRE_GLOW_SHARE;
            case FIREBALL -> FIREBALL_GLOW_SHARE;
            case EMBER -> EMBER_GLOW_SHARE;
            case FLAME -> 1.0F;
            default -> 0.0F;
        };
        return age < lifetime * glowShare;
    }

    @Override
    //? if >=26.1 {
    /*protected int getLightCoords(float partialTick) {
        if (glowing()) {
            return LightCoordsUtil.FULL_BRIGHT;
        }
        int light = super.getLightCoords(partialTick);
    *///?} else {
    protected int getLightColor(float partialTick) {
        if (glowing()) {
            return LightTexture.FULL_BRIGHT;
        }
        int light = super.getLightColor(partialTick);
    //?}
        // Never let the cloud go fully black at night: floor the block-light term, keep the sky-light term.
        int block = Math.max((light >> 4) & 0xF, MIN_BLOCK_LIGHT);
        int sky = (light >> 20) & 0xF;
        return sky << 20 | block << 4;
    }

    /**
     * The box the puff fills: culling it by its centre alone, as the game does for particles, would make a puff
     * many blocks across vanish while most of it is still on screen.
     */
    public AABB cullingBox() {
        return renderBox;
    }

    // NeoForge 1.21.1 culls particles against this box; on 26.x the mod culls its own puffs (QuadParticleGroupMixin).
    //? if neoforge && <1.21.9 {
    @Override
    public AABB getRenderBoundingBox(float partialTicks) {
        return renderBox;
    }
    //?}

    //? if >=1.21.9 {
    /*@Override
    protected Layer getLayer() {
        return kind == Kind.FLAME ? Layer.OPAQUE : Layer.TRANSLUCENT;
    }
    *///?} else {
    @Override
    public ParticleRenderType getRenderType() {
        return kind == Kind.FLAME ? ParticleRenderType.PARTICLE_SHEET_OPAQUE : ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
    //?}

    public record Provider(SpriteSet sprites, Kind kind, float size) implements ParticleProvider<SimpleParticleType> {
        public Provider(SpriteSet sprites, Kind kind) {
            this(sprites, kind, 1.0F);
        }

        @Override
        //? if >=1.21.9 {
        /*public Particle createParticle(
            SimpleParticleType type, ClientLevel level, double x, double y, double z, double xd, double yd, double zd, RandomSource random
        ) {
        *///?} else {
        public Particle createParticle(
            SimpleParticleType type, ClientLevel level, double x, double y, double z, double xd, double yd, double zd
        ) {
            RandomSource random = level.getRandom();
        //?}
            return new NukeCloudParticle(level, x, y, z, xd, yd, zd, sprites.get(random), kind, size);
        }
    }
}
