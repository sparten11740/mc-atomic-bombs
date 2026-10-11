package dev.ultrasplosive.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The black rain that follows a burst: the storm the blast seeded is drawn as a vanilla-style curtain of streaks,
 * one per block column around the camera, but sooty dark instead of blue-white and falling in every biome
 * (fallout rains out of the cloud, not the local climate). Drawn twice with a half-block offset so it is
 * noticeably denser than ordinary rain, and lit full-bright so the gloom's dimmed lightmap cannot swallow it.
 */
public final class BlackRainRenderer {
    private static final ResourceLocation RAIN_TEXTURE = ResourceLocation.withDefaultNamespace("textures/environment/rain.png");
    private static final float RED = 0.17F;
    private static final float GREEN = 0.16F;
    private static final float BLUE = 0.15F;
    private static final int PASSES = 2;
    /** Per-column quad orientation, perpendicular to the camera's view of the column (vanilla's rainSizeX/Z). */
    private static final float[] SIZE_X = new float[1024];
    private static final float[] SIZE_Z = new float[1024];
    /** Reseeded per column, like vanilla's weather random; render thread only. */
    private static final RandomSource RANDOM = RandomSource.create();

    static {
        for (int i = 0; i < 32; i++) {
            for (int j = 0; j < 32; j++) {
                float f = j - 16;
                float f1 = i - 16;
                float length = Mth.sqrt(f * f + f1 * f1);
                SIZE_X[i << 5 | j] = -f1 / length;
                SIZE_Z[i << 5 | j] = f / length;
            }
        }
    }

    private BlackRainRenderer() {
    }

    /**
     * Called from the overworld's weather hook. Returns true when the black rain took over the weather pass (so
     * vanilla must not draw its own curtain), false to let vanilla render as usual.
     */
    public static boolean render(ClientLevel level, int ticks, float partialTick, LightTexture lightTexture, double camX, double camY, double camZ) {
        if (!BlastGloomClient.hideVanillaRain()) {
            return false;
        }
        float rain = level.getRainLevel(partialTick);
        if (rain <= 0) {
            return true;
        }
        int radius = Minecraft.useFancyGraphics() ? 10 : 6;
        int cx = Mth.floor(camX);
        int cy = Mth.floor(camY);
        int cz = Mth.floor(camZ);

        lightTexture.turnOnLightLayer();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(Minecraft.useShaderTransparency());
        RenderSystem.setShader(GameRenderer::getParticleShader);
        RenderSystem.setShaderTexture(0, RAIN_TEXTURE);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        int light = LightTexture.FULL_BRIGHT;

        for (int pass = 0; pass < PASSES; pass++) {
            double shift = pass * 0.5;
            for (int z = cz - radius; z <= cz + radius; z++) {
                for (int x = cx - radius; x <= cx + radius; x++) {
                    int index = (z - cz + 16) * 32 + x - cx + 16;
                    double dx = SIZE_X[index] * 0.5;
                    double dz = SIZE_Z[index] * 0.5;
                    int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                    int bottom = Math.max(cy - radius, surface);
                    int top = Math.max(cy + radius, surface);
                    if (bottom == top) {
                        continue;
                    }
                    int seed = x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761;
                    RANDOM.setSeed(seed + pass * 7919L);
                    int phase = (seed + pass * 97) & 0xFF;
                    float speed = 3.0F + RANDOM.nextFloat();
                    float scroll = (-((ticks & 131071) + phase + partialTick) / 32.0F * speed) % 32.0F;
                    double ox = x + 0.5 + shift - camX;
                    double oz = z + 0.5 + shift - camZ;
                    float distance = (float) Math.sqrt(ox * ox + oz * oz) / radius;
                    float alpha = Mth.clamp(((1.0F - distance * distance) * 0.5F + 0.5F) * rain * 1.1F, 0.0F, 1.0F);
                    if (alpha <= 0) {
                        continue;
                    }
                    float x0 = (float) (ox - dx);
                    float x1 = (float) (ox + dx);
                    float z0 = (float) (oz - dz);
                    float z1 = (float) (oz + dz);
                    float yTop = (float) (top - camY);
                    float yBottom = (float) (bottom - camY);
                    float vTop = bottom * 0.25F + scroll;
                    float vBottom = top * 0.25F + scroll;
                    buffer.addVertex(x0, yTop, z0).setUv(0.0F, vTop).setColor(RED, GREEN, BLUE, alpha).setLight(light);
                    buffer.addVertex(x1, yTop, z1).setUv(1.0F, vTop).setColor(RED, GREEN, BLUE, alpha).setLight(light);
                    buffer.addVertex(x1, yBottom, z1).setUv(1.0F, vBottom).setColor(RED, GREEN, BLUE, alpha).setLight(light);
                    buffer.addVertex(x0, yBottom, z0).setUv(0.0F, vBottom).setColor(RED, GREEN, BLUE, alpha).setLight(light);
                }
            }
        }

        MeshData mesh = buffer.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        lightTexture.turnOffLightLayer();
        return true;
    }
}
