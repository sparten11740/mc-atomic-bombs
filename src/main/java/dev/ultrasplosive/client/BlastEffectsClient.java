package dev.ultrasplosive.client;

import dev.ultrasplosive.network.BlastEffectsPayload;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

public final class BlastEffectsClient {
    private static final int SHAKE_TICKS = 70;
    private static final int FLASH_TICKS = 12;
    private static final List<Effect> EFFECTS = new ArrayList<>();
    private static ClientLevel activeLevel;

    private BlastEffectsClient() {
    }

    public static void receive(BlastEffectsPayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        if (activeLevel != level) {
            EFFECTS.clear();
            activeLevel = level;
        }
        if (EFFECTS.size() == 4) {
            EFFECTS.removeFirst();
        }
        EFFECTS.add(new Effect(level.getGameTime(), Math.max(0, Math.min(1, payload.intensity())), payload.flash()));
    }

    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        ClientLevel level = currentLevel();
        if (level == null) {
            return;
        }
        double now = level.getGameTime() + event.getPartialTick();
        double yaw = 0;
        double pitch = 0;
        double roll = 0;
        for (Effect effect : EFFECTS) {
            double elapsed = now - effect.started;
            if (elapsed >= 0 && elapsed < SHAKE_TICKS) {
                double amplitude = effect.intensity * Math.pow(1 - elapsed / SHAKE_TICKS, 1.5);
                yaw += Math.sin(elapsed * 1.8) * 1.6 * amplitude;
                pitch += Math.sin(elapsed * 2.2) * 1.3 * amplitude;
                roll += Math.sin(elapsed * 1.4) * 0.6 * amplitude;
            }
        }
        event.setYaw(event.getYaw() + (float) Math.max(-3, Math.min(3, yaw)));
        event.setPitch(event.getPitch() + (float) Math.max(-3, Math.min(3, pitch)));
        event.setRoll(event.getRoll() + (float) Math.max(-2, Math.min(2, roll)));
    }

    public static void onRenderGui(RenderGuiEvent.Post event) {
        ClientLevel level = currentLevel();
        if (level == null) {
            return;
        }
        long now = level.getGameTime();
        float whiteness = 0;
        for (Iterator<Effect> iterator = EFFECTS.iterator(); iterator.hasNext();) {
            Effect effect = iterator.next();
            long elapsed = now - effect.started;
            if (elapsed >= SHAKE_TICKS) {
                iterator.remove();
            } else if (effect.flash && elapsed >= 0 && elapsed < FLASH_TICKS) {
                float fade = 1 - elapsed / (float) FLASH_TICKS;
                whiteness = Math.max(whiteness, (0.55F + 0.45F * effect.intensity) * fade * fade);
            }
        }
        if (whiteness > 0) {
            int alpha = Math.min(255, (int) (whiteness * 255));
            Minecraft minecraft = Minecraft.getInstance();
            event.getGuiGraphics().fill(0, 0, minecraft.getWindow().getGuiScaledWidth(),
                minecraft.getWindow().getGuiScaledHeight(), (alpha << 24) | 0xFFFFFF);
        }
    }

    private static ClientLevel currentLevel() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != activeLevel) {
            EFFECTS.clear();
            activeLevel = level;
        }
        return level;
    }

    private record Effect(long started, float intensity, boolean flash) {
    }
}
