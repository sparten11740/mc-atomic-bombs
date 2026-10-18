package dev.ultrasplosive.client;

import net.minecraft.client.renderer.state.LightmapRenderState;
import org.joml.Vector3f;

/**
 * What the blast does to the lightmap (applied by LightmapRenderStateExtractorMixin in every dimension). The game
 * draws the lightmap on the GPU from a handful of values, so the blast changes those: under a mushroom cloud the sky
 * light dims while block light (torches, fire, the glowing stem) keeps its strength, so the world goes dim while
 * flames still read as bright; the flash lifts everything toward white, caves and night included.
 */
public final class BlastLightmap {
    private BlastLightmap() {
    }

    public static void adjust(LightmapRenderState state) {
        float gloom = BlastGloomClient.current();
        if (gloom > 0) {
            state.skyFactor *= 1.0F - gloom * 0.8F;
        }
        float flash = BlastEffectsClient.flashLight();
        if (flash > 0) {
            float lift = flash * 1.6F;
            state.ambientColor = new Vector3f(state.ambientColor).add(lift, lift, lift * 0.95F);
        }
    }
}
