package dev.atomicbombs.client;

import dev.atomicbombs.util.ClientClock;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The black rain that follows a burst: the storm the blast seeded is drawn as a vanilla-style curtain of streaks,
 * one per block column around the camera, but sooty dark instead of blue-white and falling in every biome
 * (fallout rains out of the cloud, not the local climate). Each column is drawn twice with the streaks shifted half
 * a texture across so it is noticeably denser than ordinary rain, and lit full-bright so the gloom's dimmed
 * lightmap cannot swallow it. The game draws the columns; WeatherEffectRendererMixin hands them over.
 */
public final class BlackRainRenderer {
    private static final int RED = 43;
    private static final int GREEN = 41;
    private static final int BLUE = 38;
    private static final int PASSES = 2;
    private static final int FULL_BRIGHT = LightCoordsUtil.FULL_BRIGHT;
    /** Reseeded per column, like vanilla's weather random; render thread only. */
    private static final RandomSource RANDOM = RandomSource.create();
    /** Whether this frame's weather is the black rain; set when it is worked out, read as it is drawn. */
    private static boolean active;

    private BlackRainRenderer() {
    }

    /** Replaces the frame's rain and snow with the black rain while the player stands in the gloom. */
    public static void extract(Level level, float partialTick, Vec3 camera, WeatherRenderState state) {
        active = BlastGloomClient.hideVanillaRain();
        if (!active) {
            return;
        }
        state.rainColumns.clear();
        state.snowColumns.clear();
        if (state.intensity <= 0) {
            return;
        }
        int radius = state.radius;
        int cx = Mth.floor(camera.x);
        int cy = Mth.floor(camera.y);
        int cz = Mth.floor(camera.z);
        long ticks = ClientClock.ticks(level) & 131071L;
        for (int pass = 0; pass < PASSES; pass++) {
            for (int z = cz - radius; z <= cz + radius; z++) {
                for (int x = cx - radius; x <= cx + radius; x++) {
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
                    float scroll = (-(ticks + phase + partialTick) / 32.0F * speed) % 32.0F;
                    state.rainColumns.add(new WeatherEffectRenderer.ColumnInstance(
                        x, z, bottom, top, pass * 0.5F, scroll, FULL_BRIGHT));
                }
            }
        }
    }

    /** The colour the game is about to draw a column in, turned sooty while the black rain falls. */
    public static int tint(int color) {
        return active ? ARGB.color(ARGB.alpha(color), RED, GREEN, BLUE) : color;
    }
}
