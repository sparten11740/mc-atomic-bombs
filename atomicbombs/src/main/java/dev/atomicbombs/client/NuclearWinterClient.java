package dev.atomicbombs.client;

import dev.atomicbombs.detonation.NuclearWinter;
import dev.atomicbombs.network.NuclearWinterPayload;
import dev.atomicbombs.util.ClientClock;
import dev.atomicbombs.util.ColorRamp;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * What the nuclear winter looks and sounds like (see {@link NuclearWinter}): ash drifting down with the snow, a grey
 * haze that closes in on every side, an endless wind, and with each day that passes a count of the days without the
 * sun. The sky itself is {@link SootSkyClient}'s. From 1.21.11 the fog, clouds and light follow the winter through
 * the environment attributes; on 1.21.1, which has none, the lightmap and fog colour hooks darken the world instead.
 */
public final class NuclearWinterClient {
    /** How close the haze closes in, in blocks, at full strength. */
    private static final float HAZE_FAR = 80.0F;
    /** Ash flakes spawned round the camera per tick at full strength. */
    private static final int ASH_PER_TICK = 10;
    /** The length of a Minecraft day, by which the winter's days are counted. */
    private static final int DAY_TICKS = 24000;
    /** How long the day count stays on screen. */
    private static final int DAY_TEXT_TICKS = 100;
    //? if <1.21.11 {
    /** How far the winter dims sky-lit pixels on 1.21.1; later versions dim them through the sky light attributes. */
    private static final float GLOOM = 0.75F;
    //?}

    /** The wind while it plays; replaced whenever the sound engine has dropped it. */
    private static WinterWindSound wind;
    /** Whole days the winter has lasted, as last shown; 0 for none. */
    private static int daysShown;
    /** Client time the day count last came up. */
    private static long dayShownAt = Long.MIN_VALUE;

    private NuclearWinterClient() {
    }

    /** The server's word on the winter in the player's level, kept where NuclearWinter can read it. */
    public static void receive(NuclearWinterPayload payload) {
        ClientLevel level = ClientLevels.current();
        if (level != null) {
            NuclearWinter.receive(level, payload);
        }
    }

    /** 0..1: how far the winter has set in, in the client's level. */
    private static float strength() {
        ClientLevel level = ClientLevels.current();
        return level != null ? NuclearWinter.strength(level) : 0.0F;
    }

    /**
     * Forgets the winter, its wind and the days counted as the player leaves the level: the server tells the next one's
     * winter, if any, within a few seconds.
     */
    public static void forget() {
        NuclearWinter.forgetClient();
        wind = null;
        daysShown = 0;
        dayShownAt = Long.MIN_VALUE;
    }

    /** Keeps the wind playing while the winter lasts, counts its days and drifts ash down round the camera. */
    public static void onClientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = ClientLevels.current();
        if (level == null || minecraft.player == null || minecraft.isPaused()) {
            return;
        }
        float strength = strength();
        // The sound engine drops every sound when the player changes level or the countdown's silence falls, without
        // marking them stopped, so whether it is still playing is asked of the engine.
        if (strength > 0 && (wind == null || !minecraft.getSoundManager().isActive(wind))) {
            wind = new WinterWindSound(level);
            minecraft.getSoundManager().play(wind);
        }
        countDays(level);
        if (minecraft.player.isUnderWater()) {
            return;
        }
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        ClientParticles.fallingAsh(level, camera, Math.round(strength * ASH_PER_TICK), 48, 2, 20, true);
    }

    /** Each time another day passes under the soot, says how many. */
    private static void countDays(ClientLevel level) {
        long age = NuclearWinter.ageTicks(level);
        if (age < 0) {
            daysShown = 0;
            return;
        }
        int days = (int) (age / DAY_TICKS);
        if (days > daysShown) {
            dayShownAt = ClientClock.ticks(level);
            daysShown = days;
        }
    }

    /** After the rest of the HUD: the day count, fading in and out at the top of the screen. */
    public static void onRenderGui(GuiGraphics graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || daysShown == 0) {
            return;
        }
        long shown = ClientClock.ticks(level) - dayShownAt;
        if (shown < 0 || shown >= DAY_TEXT_TICKS) {
            return;
        }
        float alpha = Math.clamp(Math.min(shown, DAY_TEXT_TICKS - shown) / 30.0F, 0.0F, 1.0F) * 0.85F;
        int color = Math.max(0x10, (int) (alpha * 255)) << 24 | 0xC8C8C8;
        int x = minecraft.getWindow().getGuiScaledWidth() / 2;
        int y = minecraft.getWindow().getGuiScaledHeight() / 4;
        graphics.drawCenteredString(minecraft.font, Component.translatable("atomicbombs.winter_day", daysShown + 1), x, y, color);
    }

    /** The haze's far edge this frame, or 0 without a winter; the nearer of it and the dust fog wins. */
    public static float hazeFar(Camera camera, FogType type, float farPlaneDistance) {
        float strength = hazeDepth();
        if (type != FogType.NONE || strength <= 0) {
            return 0.0F;
        }
        return Mth.lerp(strength, farPlaneDistance, Math.min(farPlaneDistance, HAZE_FAR));
    }

    /** 0..1: how far the haze has closed in. It holds off through the first half of the winter's ramp: the cloud comes first. */
    public static float hazeDepth() {
        float share = Math.clamp(strength() * 2.0F - 1.0F, 0.0F, 1.0F);
        return share * share * (3.0F - 2.0F * share);
    }

    /** How much the winter dims sky-lit pixels, for the lightmap hook; 0 from 1.21.11, where the attributes do it. */
    public static float gloom() {
        //? if <1.21.11 {
        return GLOOM * strength();
        //?} else {
        /*return 0.0F;
        *///?}
    }

    /**
     * On 1.21.1 pulls the fog colour (red, green and blue in x, y and z) toward a dead grey; from 1.21.11 the
     * environment attributes do it.
     */
    public static void onFogColor(Camera camera, Vector3f color) {
        //? if <1.21.11 {
        float strength = strength();
        if (strength > 0) {
            ColorRamp.pull(color, 0.85F * strength, 0.106F, 0.106F, 0.118F);
        }
        //?}
    }
}
