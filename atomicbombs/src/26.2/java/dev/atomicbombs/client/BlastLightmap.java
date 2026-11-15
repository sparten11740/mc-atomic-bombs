package dev.atomicbombs.client;

//? if >=26.1 {
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.joml.Vector3f;
//?}

/**
 * What the blast does to the lightmap (applied by LightmapMixin in every dimension). The game draws the lightmap on
 * the GPU from a handful of values, so the blast changes those: under a mushroom cloud the sky light dims while block
 * light (torches, fire, the glowing stem) keeps its strength, so the world goes dim while flames still read as
 * bright; the flash lifts everything toward white, caves and night included.
 */
public final class BlastLightmap {
    private BlastLightmap() {
    }

    //? if >=26.1 {
    public static void adjust(LightmapRenderState state) {
        state.skyFactor = skyFactor(state.skyFactor);
        float flash = BlastEffectsClient.flashLight();
        if (flash > 0) {
            float lift = flash * 1.6F;
            state.ambientColor = new Vector3f(state.ambientColor).add(lift, lift, lift * 0.95F);
        }
    }
    //?} else {
    /*/^*
     * How far the lightmap is mixed toward its ambient colour, white outside the End: the flash lifts it, where 26.x
     * adds the light onto that colour instead.
     ^/
    public static float ambientLight(float ambientLight) {
        float flash = BlastEffectsClient.flashLight();
        return flash > 0 ? Math.min(1.0F, ambientLight + flash * 1.6F) : ambientLight;
    }
    *///?}

    /** How strong the sky light is: dimmed under the gloom. */
    public static float skyFactor(float skyFactor) {
        float gloom = BlastGloomClient.current();
        return gloom > 0 ? skyFactor * (1.0F - gloom * 0.8F) : skyFactor;
    }
}
