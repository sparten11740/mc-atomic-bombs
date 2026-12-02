package dev.atomicbombs.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
//? if >=1.21.9 {
/*import net.minecraft.client.particle.SingleQuadParticle;
*///?} else {
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
//?}
import net.minecraft.client.renderer.LightTexture;

/**
 * A torn shard of Sundial's hull, flung out as Gnomon goes off inside it: it tumbles out glowing white-hot, cools
 * through orange to bare steel as it flies, falls and comes to rest on whatever it hits.
 */
//? if >=1.21.9 {
/*public final class ShrapnelParticle extends SingleQuadParticle {
*///?} else {
public final class ShrapnelParticle extends TextureSheetParticle {
//?}
    /** The share of its life a shard glows from the heat; it is bare steel after that. */
    private static final float GLOW_SHARE = 0.5F;
    /** Tints over the light steel texture: white-hot, the orange it cools through, and the steel it ends as. */
    private static final float[] WHITE_HOT = {1.0F, 0.95F, 0.8F};
    /** The orange a shard passes through halfway to cold. */
    private static final float[] ORANGE = {1.0F, 0.55F, 0.2F};
    /** Bare steel, once it has cooled. */
    private static final float[] STEEL = {0.42F, 0.44F, 0.46F};

    /** How fast it tumbles, in radians per tick, slowing as it does. */
    private float spin;

    /** A shard at a place, flung at a speed, with a random size, lifetime and tumble. */
    private ShrapnelParticle(
        ClientLevel level, double x, double y, double z, double xd, double yd, double zd, TextureAtlasSprite sprite
    ) {
        //? if >=1.21.9 {
        /*super(level, x, y, z, sprite);
        *///?} else {
        super(level, x, y, z);
        setSprite(sprite);
        //?}
        this.xd = xd;
        this.yd = yd;
        this.zd = zd;
        this.hasPhysics = true;
        this.gravity = 1.0F;
        this.lifetime = 60 + random.nextInt(60);
        this.quadSize = 0.4F + random.nextFloat() * 0.6F;
        this.spin = (random.nextFloat() - 0.5F) * 0.9F;
        this.roll = random.nextFloat() * Mth.TWO_PI;
        this.oRoll = roll;
        tint();
    }

    /** Falls and collides as the game moves it, tumbles while it flies and cools. */
    @Override
    public void tick() {
        super.tick();
        oRoll = roll;
        // Tumbling while it flies; at rest on the ground it lies still.
        if (Math.abs(xd) + Math.abs(zd) > 0.01) {
            roll += spin;
        }
        spin *= 0.985F;
        tint();
    }

    /** 0..1 how hot the shard still is: white-hot off the hull, cold steel once GLOW_SHARE of its life is past. */
    private float heat() {
        return 1.0F - Math.clamp(age / (lifetime * GLOW_SHARE), 0.0F, 1.0F);
    }

    /** Tints the shard for its heat: steel to orange over the cooler half, orange to white-hot over the hotter. */
    private void tint() {
        float heat = heat();
        float[] from = heat > 0.5F ? ORANGE : STEEL;
        float[] to = heat > 0.5F ? WHITE_HOT : ORANGE;
        float share = heat > 0.5F ? (heat - 0.5F) * 2.0F : heat * 2.0F;
        rCol = Mth.lerp(share, from[0], to[0]);
        gCol = Mth.lerp(share, from[1], to[1]);
        bCol = Mth.lerp(share, from[2], to[2]);
    }

    /** Hot, it shines by its own light; cooled, the world lights it. */
    @Override
    //? if >=26.1 {
    /*protected int getLightCoords(float partialTick) {
        return heat() > 0.15F ? LightTexture.FULL_BRIGHT : super.getLightCoords(partialTick);
    }
    *///?} else {
    protected int getLightColor(float partialTick) {
        return heat() > 0.15F ? LightTexture.FULL_BRIGHT : super.getLightColor(partialTick);
    }
    //?}

    // Drawn solid: a shard is a piece of steel, not a puff.
    //? if >=1.21.9 {
    /*@Override
    protected Layer getLayer() {
        return Layer.OPAQUE;
    }
    *///?} else {
    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
    }
    //?}

    /** Makes shards for the hull shard particle type, each with a random sprite. */
    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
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
            return new ShrapnelParticle(level, x, y, z, xd, yd, zd, sprites.get(random));
        }
    }
}
