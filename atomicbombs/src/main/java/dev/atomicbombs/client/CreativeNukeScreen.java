package dev.atomicbombs.client;

import static dev.atomicbombs.client.PanelArt.BORDER;
import static dev.atomicbombs.client.PanelArt.COLOR_DIM;

import dev.atomicbombs.block.CreativeNukeBlockEntity;
import dev.atomicbombs.client.PanelArt.LampButton;
import dev.atomicbombs.client.PanelArt.LaunchButton;
import dev.atomicbombs.client.PanelArt.Slider;
import dev.atomicbombs.detonation.BlastScale;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.network.CreativeNukePayload;
import dev.atomicbombs.network.PanelAction;
import dev.atomicbombs.platform.ClientPlatform;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * The creative Fat Man's control panel: a modal overlay with a yield slider and the other detonation settings,
 * a big launch button, and enough radioactive set dressing to feel like a bad idea.
 */
public final class CreativeNukeScreen extends PanelScreen {
    /** The sliders' width, leaving room for the launch button beside them. */
    private static final int SLIDER_WIDTH = 196;

    /** The bomb's anchor, which holds its settings. */
    private final BlockPos anchor;
    /** The settings as the panel shows them; read from the bomb when the panel opens. */
    private NukeSettings settings = NukeSettings.DEFAULT;
    /** Seconds left on the countdown, as the bomb last said; 0 while it is safe. */
    private int remainingSeconds;

    /** The panel for the creative bomb at an anchor. */
    public CreativeNukeScreen(BlockPos anchor) {
        super(Component.translatable("screen.atomicbombs.creative_nuke"), 7, true);
        this.anchor = anchor;
    }

    @Override
    protected Component panelTitle() {
        return Component.translatable("screen.atomicbombs.creative_nuke.title");
    }

    @Override
    protected void addControls() {
        CreativeNukeBlockEntity entity = entity();
        if (entity != null) {
            settings = entity.getSettings();
            remainingSeconds = entity.getRemainingSeconds();
        }
        int left = panelX + 18;
        double yieldRange = NukeSettings.MAX_YIELD - NukeSettings.MIN_YIELD;
        addSlider(54, (settings.yield() - NukeSettings.MIN_YIELD) / yieldRange,
            () -> Component.translatable("screen.atomicbombs.creative_nuke.yield",
                String.format("%.2f", settings.yield()), (int) Math.round(BlastScale.CRATER_RADIUS * settings.yield())),
            value -> update(settings.withYield(Math.round((NukeSettings.MIN_YIELD + value * yieldRange) * 20) / 20.0)));
        int fuseRange = NukeSettings.MAX_FUSE - NukeSettings.MIN_FUSE;
        addSlider(84, (settings.fuseSeconds() - NukeSettings.MIN_FUSE) / (double) fuseRange,
            () -> Component.translatable("screen.atomicbombs.creative_nuke.fuse", settings.fuseSeconds()),
            value -> update(settings.withFuseSeconds((int) Math.round(NukeSettings.MIN_FUSE + value * fuseRange))));
        addSlider(114, settings.falloutMinutes() / (double) NukeSettings.MAX_FALLOUT,
            () -> settings.falloutMinutes() == 0
                ? Component.translatable("screen.atomicbombs.creative_nuke.fallout_off")
                : Component.translatable("screen.atomicbombs.creative_nuke.fallout", settings.falloutMinutes()),
            value -> update(settings.withFalloutMinutes((int) Math.round(value * NukeSettings.MAX_FALLOUT))));
        addToggle(left, () -> settings.fires(), "screen.atomicbombs.creative_nuke.fires",
            () -> update(settings.withFires(!settings.fires())));
        addToggle(left + 102, () -> settings.crater(), "screen.atomicbombs.creative_nuke.crater",
            () -> update(settings.withCrater(!settings.crater())));
        addRenderableWidget(new LaunchButton(panelX + PANEL_W - 18 - 76, panelY + 54, 76, 112, this::armed,
            () -> send(PanelAction.ARM), () -> send(PanelAction.ABORT), () -> ticks));
    }

    /** A slider in the panel's left column: its label is re-read as it moves, and each step goes through onChange. */
    private void addSlider(int top, double initial, Supplier<Component> label, DoubleConsumer onChange) {
        addRenderableWidget(new Slider(panelX + 18, panelY + top, SLIDER_WIDTH, initial) {
            @Override
            protected Component label() {
                return label.get();
            }

            @Override
            protected void applyValue() {
                onChange.accept(value);
            }
        });
    }

    /** An on/off switch under the sliders, its label saying which. */
    private void addToggle(int x, BooleanSupplier on, String key, Runnable onToggle) {
        addRenderableWidget(new LampButton(x, panelY + 146, 94, null, on, () -> Component.translatable(key, Component.translatable(
            on.getAsBoolean() ? "screen.atomicbombs.creative_nuke.on" : "screen.atomicbombs.creative_nuke.off")), onToggle));
    }

    /** The bomb is gone, most likely because it went off. */
    @Override
    protected boolean bombPresent() {
        return entity() != null;
    }

    /** Follows the countdown, for the status readout and the launch button. */
    @Override
    protected void tickPanel() {
        CreativeNukeBlockEntity entity = entity();
        if (entity != null) {
            remainingSeconds = entity.getRemainingSeconds();
        }
    }

    /** The bomb's block entity, or null once the bomb is gone. */
    @Nullable
    private CreativeNukeBlockEntity entity() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && minecraft.level.getBlockEntity(anchor) instanceof CreativeNukeBlockEntity entity ? entity : null;
    }

    /** Whether the bomb is counting down. */
    private boolean armed() {
        return remainingSeconds > 0;
    }

    /** Stores a changed setting; a slider moving within one step changes nothing, and sends nothing. */
    private void update(NukeSettings updated) {
        if (updated.equals(settings)) {
            return;
        }
        settings = updated;
        send(PanelAction.SAVE);
    }

    /** Sends the panel's settings and what to do; true, as the request always goes. */
    private boolean send(PanelAction action) {
        ClientPlatform.sendToServer(new CreativeNukePayload(anchor, settings, action));
        return true;
    }

    @Override
    protected void renderLabels(GuiGraphics graphics) {
        graphics.drawString(font, Component.translatable("screen.atomicbombs.creative_nuke.section_yield"), panelX + 18, panelY + 44, COLOR_DIM, false);
    }

    @Override
    protected void renderOverlay(GuiGraphics graphics) {
        // Status readout in the title bar, mirroring the bomb's display, clear of the title and of the close button.
        boolean armed = armed();
        String status = (armed
            ? Component.translatable("screen.atomicbombs.creative_nuke.armed", remainingSeconds)
            : Component.translatable("screen.atomicbombs.creative_nuke.safe")).getString();
        int statusX = panelX + PANEL_W - BORDER - 24 - font.width(status);
        graphics.drawString(font, status, statusX, panelY + BORDER + 8, PanelArt.statusColor(armed, ticks), true);

        // Footer: what this yield actually does, in blocks.
        String footer = Component.translatable("screen.atomicbombs.creative_nuke.footer",
            (int) Math.round(BlastScale.CRATER_RADIUS * settings.yield()), (int) Math.round(BlastScale.CRATER_DEPTH * settings.yield()),
            (int) Math.round(BlastScale.BLAST_WAVE_RADIUS * settings.yield()), (int) Math.round(BlastScale.THERMAL_RADIUS * settings.yield())).getString();
        graphics.drawString(font, footer, panelX + 18, panelY + PANEL_H - BORDER - 24, COLOR_DIM, false);
        drawHint(graphics, Component.translatable("screen.atomicbombs.creative_nuke.hint"));
    }
}
