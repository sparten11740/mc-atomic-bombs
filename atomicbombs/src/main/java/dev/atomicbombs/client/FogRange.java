package dev.atomicbombs.client;

//? if >=1.21.6
/*import net.minecraft.client.renderer.fog.FogData;*/

/** Where a blast effect's fog starts and ends round the camera, which the effects draw in this frame; always spherical. */
public record FogRange(float near, float far) {
    //? if >=1.21.6 {
    /*// Into the game's fog for the frame, with the sky and the clouds fading into it as well.
    public void applyTo(FogData fog) {
        fog.environmentalStart = near;
        fog.environmentalEnd = far;
        fog.skyEnd = Math.min(fog.skyEnd, far);
        fog.cloudEnd = Math.min(fog.cloudEnd, far);
    }
    *///?}
}
