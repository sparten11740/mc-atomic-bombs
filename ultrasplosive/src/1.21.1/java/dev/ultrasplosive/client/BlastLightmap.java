package dev.ultrasplosive.client;

import org.joml.Vector3f;

/**
 * What the blast does to the lightmap (applied by LightTextureMixin in every dimension). Under a mushroom cloud (or
 * in Sundial's nuclear winter) it darkens, strongest for sky-lit pixels and gentler where block light (torches, fire,
 * the glowing stem) dominates, so the world goes dim while flames still read as bright; the flash pushes everything
 * toward white.
 */
public final class BlastLightmap {
    private BlastLightmap() {
    }

    /** Adjusts one lightmap entry: pixelX is the block light level, pixelY the sky light level, both 0..15. */
    public static void adjust(int pixelX, int pixelY, Vector3f colors) {
        float gloom = Math.max(BlastGloomClient.current(), NuclearWinterClient.gloom());
        if (gloom > 0) {
            float skyWeight = pixelY / 15.0F;
            float blockWeight = pixelX / 15.0F;
            float factor = 1.0F - gloom * 0.8F * skyWeight * (1.0F - 0.6F * blockWeight);
            colors.mul(factor);
        }
        // The flash lights everything, caves and night included: push every lightmap entry toward white.
        float flash = BlastEffectsClient.flashLight();
        if (flash > 0) {
            float lift = flash * 1.6F;
            colors.add(lift, lift, lift * 0.95F);
        }
    }
}
