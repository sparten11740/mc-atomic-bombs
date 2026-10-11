package dev.ultrasplosive.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import org.joml.Vector3f;

/**
 * Overworld rendering with one addition: under a mushroom cloud the lightmap darkens, strongest for sky-lit
 * pixels and gentler where block light (torches, fire, the glowing stem) dominates, so the world goes dim while
 * flames still read as bright.
 */
public final class GloomOverworldEffects extends DimensionSpecialEffects.OverworldEffects {
    public static void register(RegisterDimensionSpecialEffectsEvent event) {
        event.register(BuiltinDimensionTypes.OVERWORLD_EFFECTS, new GloomOverworldEffects());
    }

    /** Inside the gloom the storm falls as black rain; {@link BlackRainRenderer} takes over the weather pass. */
    @Override
    public boolean renderSnowAndRain(ClientLevel level, int ticks, float partialTick, LightTexture lightTexture, double camX, double camY, double camZ) {
        return BlackRainRenderer.render(level, ticks, partialTick, lightTexture, camX, camY, camZ);
    }

    @Override
    public void adjustLightmapColors(
        ClientLevel level, float partialTicks, float skyDarken, float blockLightRedFlicker, float skyLight,
        int pixelX, int pixelY, Vector3f colors
    ) {
        super.adjustLightmapColors(level, partialTicks, skyDarken, blockLightRedFlicker, skyLight, pixelX, pixelY, colors);
        float gloom = BlastGloomClient.current();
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
