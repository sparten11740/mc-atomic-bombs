package dev.atomicbombs.client;

import static dev.atomicbombs.client.PanelArt.COLOR_DIM;
import static dev.atomicbombs.client.PanelArt.COLOR_TEXT;
import static dev.atomicbombs.client.PanelArt.COLOR_YELLOW;

import dev.atomicbombs.block.SundialBlockEntity;
import dev.atomicbombs.client.PanelArt.LaunchButton;
import dev.atomicbombs.client.PanelArt.Slider;
import dev.atomicbombs.network.PanelAction;
import dev.atomicbombs.network.SundialPanelPayload;
import dev.atomicbombs.platform.ClientPlatform;
import dev.atomicbombs.util.ClientClock;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * Sundial's control panel: what it is, what it will do, how long its countdown runs, and the big red button that arms
 * it (and, armed, aborts the countdown). Only creative players can actually arm it; the server checks.
 */
public final class SundialScreen extends PanelScreen {
    /** The slider's width, leaving room for the launch button beside it. */
    private static final int SLIDER_WIDTH = 168;

    /** Sundial's anchor, which holds the countdown. */
    private final BlockPos anchor;
    /** The countdown the slider is set to, in seconds; read from the bomb when the panel opens. */
    private int countdownSeconds = SundialBlockEntity.MAX_COUNTDOWN_SECONDS;
    /** The countdown's slider, greyed out while a countdown runs. */
    private Slider countdownSlider;

    /** The panel for the Sundial at an anchor. */
    public SundialScreen(BlockPos anchor) {
        super(Component.translatable("screen.atomicbombs.sundial"), 9, true);
        this.anchor = anchor;
    }

    @Override
    protected Component panelTitle() {
        return Component.translatable("screen.atomicbombs.sundial.title");
    }

    @Override
    protected void addControls() {
        SundialBlockEntity entity = entity();
        if (entity != null) {
            countdownSeconds = entity.countdownSeconds();
        }
        int range = SundialBlockEntity.MAX_COUNTDOWN_SECONDS - SundialBlockEntity.MIN_COUNTDOWN_SECONDS;
        countdownSlider = addRenderableWidget(new Slider(panelX + 18, panelY + 98, SLIDER_WIDTH,
            (countdownSeconds - SundialBlockEntity.MIN_COUNTDOWN_SECONDS) / (double) range) {
            @Override
            protected Component label() {
                return Component.translatable("screen.atomicbombs.sundial.countdown", countdownSeconds);
            }

            @Override
            protected void applyValue() {
                int seconds = (int) Math.round(SundialBlockEntity.MIN_COUNTDOWN_SECONDS + value * range);
                if (seconds != countdownSeconds) {
                    // Kept on the bomb straight away, so a redstone signal arms it with this countdown too.
                    countdownSeconds = seconds;
                    send(PanelAction.SAVE);
                }
            }
        });
        countdownSlider.active = !armed();
        addRenderableWidget(new LaunchButton(panelX + PANEL_W - 18 - 96, panelY + 50, 96, 120, this::armed,
            () -> send(PanelAction.ARM), () -> send(PanelAction.ABORT), () -> ticks));
    }

    /** Sundial is gone: it went off, or someone took it apart. */
    @Override
    protected boolean bombPresent() {
        return entity() != null;
    }

    @Override
    protected void tickPanel() {
        // A running countdown keeps the length it started with.
        countdownSlider.active = !armed();
    }

    /** Sends the panel's countdown and what to do; true, as the request always goes. */
    private boolean send(PanelAction action) {
        ClientPlatform.sendToServer(new SundialPanelPayload(anchor, countdownSeconds, action));
        return true;
    }

    /** The anchor's block entity, or null once Sundial is gone. */
    @Nullable
    private SundialBlockEntity entity() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && minecraft.level.getBlockEntity(anchor) instanceof SundialBlockEntity entity ? entity : null;
    }

    /** Counting down, or going off: Gnomon's last second counts as armed, at T-0. */
    private boolean armed() {
        SundialBlockEntity entity = entity();
        return entity != null && (entity.isArmed() || entity.hasFired());
    }

    /** Seconds left on the countdown, as the bomb's displays show them; 0 while safe. */
    private long remainingSeconds() {
        SundialBlockEntity entity = entity();
        Minecraft minecraft = Minecraft.getInstance();
        if (entity == null || minecraft.level == null) {
            return 0;
        }
        return entity.remainingSeconds(ClientClock.ticks(minecraft.level));
    }

    @Override
    protected void renderOverlay(GuiGraphics graphics) {
        int x0 = panelX + 18;
        int y0 = panelY;
        graphics.drawString(font, Component.translatable("screen.atomicbombs.sundial.yield"), x0, y0 + 50, COLOR_YELLOW, true);
        graphics.drawString(font, Component.translatable("screen.atomicbombs.sundial.warning"), x0, y0 + 74, COLOR_TEXT, false);
        graphics.drawString(font, Component.translatable("screen.atomicbombs.sundial.warning_clear"), x0, y0 + 88, COLOR_DIM, false);
        boolean armed = armed();
        Component status = armed
            ? Component.translatable("screen.atomicbombs.sundial.armed", remainingSeconds())
            : Component.translatable("screen.atomicbombs.sundial.safe");
        graphics.drawString(font, status, x0, y0 + 128, PanelArt.statusColor(armed, ticks), true);
        drawHint(graphics, Component.translatable("screen.atomicbombs.sundial.hint"));
    }
}
