package dev.atomicbombs.util;

import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * The colours something passes through as it cools or fades: red, green and blue at each stop, and when each stop
 * comes, as a share of its life rising from 0 to 1.
 */
public record ColorRamp(float[] stops, float[][] colors) {
    /**
     * Writes the colour (red, green, blue) a share of the way through into rgb, and returns it; past either end, the
     * colour of that end. Into an array of the caller's, since particles ask every tick, thousands at a time.
     */
    public float[] at(float life, float[] rgb) {
        for (int i = 1; i < stops.length; i++) {
            if (life <= stops[i]) {
                float share = Math.clamp((life - stops[i - 1]) / (stops[i] - stops[i - 1]), 0.0F, 1.0F);
                float[] from = colors[i - 1];
                float[] to = colors[i];
                for (int channel = 0; channel < 3; channel++) {
                    rgb[channel] = Mth.lerp(share, from[channel], to[channel]);
                }
                return rgb;
            }
        }
        System.arraycopy(colors[colors.length - 1], 0, rgb, 0, 3);
        return rgb;
    }

    /** Pulls a colour (red, green and blue in x, y and z) a share of the way toward another, as the fog effects do. */
    public static void pull(Vector3f color, float share, float red, float green, float blue) {
        color.set(Mth.lerp(share, color.x(), red), Mth.lerp(share, color.y(), green), Mth.lerp(share, color.z(), blue));
    }
}
