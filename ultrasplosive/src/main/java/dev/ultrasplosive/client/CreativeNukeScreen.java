package dev.ultrasplosive.client;

import static dev.ultrasplosive.client.PanelArt.BORDER;
import static dev.ultrasplosive.client.PanelArt.drawFrame;
import static dev.ultrasplosive.client.PanelArt.drawLaunchDisc;
import static dev.ultrasplosive.client.PanelArt.drawTitleBar;

import dev.ultrasplosive.block.CreativeNukeBlock;
import dev.ultrasplosive.block.CreativeNukeBlockEntity;
import dev.ultrasplosive.client.PanelArt.Drip;
import dev.ultrasplosive.client.PanelArt.Slider;
import dev.ultrasplosive.detonation.BlastScale;
import dev.ultrasplosive.detonation.NukeSettings;
import dev.ultrasplosive.network.CreativeNukePayload;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The creative Fat Man's control panel: a modal overlay with a yield slider and the other detonation settings,
 * a big launch button, and enough radioactive set dressing to feel like a bad idea.
 */
public final class CreativeNukeScreen extends Screen {
    private static final int PANEL_W = 312;
    private static final int PANEL_H = 214;
    private static final int SLIDER_WIDTH = 196;

    private static final int COLOR_PANEL = 0xF00C1012;
    private static final int COLOR_PANEL_LIGHT = 0xFF171D20;
    private static final int COLOR_EDGE = 0xFF2B343A;
    private static final int COLOR_TEXT = 0xFFD2DDCB;
    private static final int COLOR_DIM = 0xFF6F7D74;
    private static final int COLOR_GREEN = 0xFF7CFF3A;
    private static final int COLOR_GREEN_DARK = 0xFF2E6B19;
    private static final int COLOR_RED = 0xFFFF3B2F;
    private static final int COLOR_RED_DARK = 0xFF7A1611;
    private static final int COLOR_YELLOW = 0xFFE8C83C;

    private final BlockPos anchor;
    private final RandomSource random = RandomSource.create();
    private final List<Drip> drips = new ArrayList<>();
    private NukeSettings settings = NukeSettings.DEFAULT;
    private int remainingSeconds;
    private int ticks;
    private int panelX;
    private int panelY;
    private LaunchButton launchButton;
    private GeigerLoopSound geiger;

    public CreativeNukeScreen(BlockPos anchor) {
        super(Component.translatable("screen.ultrasplosive.creative_nuke"));
        this.anchor = anchor;
    }

    // --- lifecycle --------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        panelX = (width - PANEL_W) / 2;
        panelY = (height - PANEL_H) / 2;
        CreativeNukeBlockEntity entity = entity();
        if (entity != null) {
            settings = entity.getSettings();
            remainingSeconds = entity.getRemainingSeconds();
        }

        int left = panelX + 18;
        double yieldRange = NukeSettings.MAX_YIELD - NukeSettings.MIN_YIELD;
        addSlider(54, (settings.yield() - NukeSettings.MIN_YIELD) / yieldRange,
            () -> Component.translatable("screen.ultrasplosive.creative_nuke.yield",
                String.format("%.2f", settings.yield()), (int) Math.round(BlastScale.CRATER_RADIUS * settings.yield())),
            value -> update(settings.withYield(Math.round((NukeSettings.MIN_YIELD + value * yieldRange) * 20) / 20.0)));
        int fuseRange = NukeSettings.MAX_FUSE - NukeSettings.MIN_FUSE;
        addSlider(84, (settings.fuseSeconds() - NukeSettings.MIN_FUSE) / (double) fuseRange,
            () -> Component.translatable("screen.ultrasplosive.creative_nuke.fuse", settings.fuseSeconds()),
            value -> update(settings.withFuseSeconds((int) Math.round(NukeSettings.MIN_FUSE + value * fuseRange))));
        addSlider(114, settings.falloutMinutes() / (double) NukeSettings.MAX_FALLOUT,
            () -> settings.falloutMinutes() == 0
                ? Component.translatable("screen.ultrasplosive.creative_nuke.fallout_off")
                : Component.translatable("screen.ultrasplosive.creative_nuke.fallout", settings.falloutMinutes()),
            value -> update(settings.withFalloutMinutes((int) Math.round(value * NukeSettings.MAX_FALLOUT))));
        addRenderableWidget(new ThemedToggle(left, panelY + 146, 94, () -> settings.fires(),
            "screen.ultrasplosive.creative_nuke.fires", () -> update(settings.withFires(!settings.fires()))));
        addRenderableWidget(new ThemedToggle(left + 102, panelY + 146, 94, () -> settings.crater(),
            "screen.ultrasplosive.creative_nuke.crater", () -> update(settings.withCrater(!settings.crater()))));
        launchButton = addRenderableWidget(new LaunchButton(panelX + PANEL_W - 18 - 76, panelY + 54, 76, 112));
        addRenderableWidget(new CloseButton(panelX + PANEL_W - BORDER - 16, panelY + BORDER + 2));

        if (drips.isEmpty()) {
            for (int i = 0; i < 7; i++) {
                drips.add(Drip.spawn(random, PANEL_W));
            }
        }
        if (geiger == null) {
            geiger = new GeigerLoopSound();
            Minecraft.getInstance().getSoundManager().play(geiger);
        }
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

    @Override
    public void tick() {
        ticks++;
        CreativeNukeBlockEntity entity = entity();
        if (entity == null) {
            // The bomb is gone, most likely because it went off.
            onClose();
            return;
        }
        remainingSeconds = entity.getRemainingSeconds();
        for (Drip drip : drips) {
            drip.tick(random, PANEL_W, PANEL_H);
        }
    }

    @Override
    public void removed() {
        if (geiger != null) {
            geiger.requestStop();
            geiger = null;
        }
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private CreativeNukeBlockEntity entity() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && minecraft.level.getBlockEntity(anchor) instanceof CreativeNukeBlockEntity entity ? entity : null;
    }

    private boolean armed() {
        return remainingSeconds > 0;
    }

    private void update(NukeSettings updated) {
        settings = updated;
        send(CreativeNukeBlock.PanelAction.SAVE);
    }

    private void send(CreativeNukeBlock.PanelAction action) {
        PacketDistributor.sendToServer(new CreativeNukePayload(anchor, settings, action));
    }

    // --- rendering --------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderOverlayText(graphics);
    }

    private void renderPanel(GuiGraphics graphics, float partialTick) {
        int x0 = panelX;
        int y0 = panelY;
        int x1 = panelX + PANEL_W;
        int y1 = panelY + PANEL_H;

        drawFrame(graphics, x0, y0, x1, y1, ticks, partialTick);
        drawTitleBar(graphics, font, Component.translatable("screen.ultrasplosive.creative_nuke.title"), x0, y0, x1);

        // Section labels.
        graphics.drawString(font, Component.translatable("screen.ultrasplosive.creative_nuke.section_yield"), x0 + 18, y0 + 44, COLOR_DIM, false);

        // Toxic ooze working its way down from the top edge, behind the controls.
        for (Drip drip : drips) {
            drip.render(graphics, x0, y0 + BORDER);
        }
    }

    private void renderOverlayText(GuiGraphics graphics) {
        int x0 = panelX;
        int y0 = panelY;

        // Status readout under the title, mirroring the bomb's display.
        String status;
        int color;
        if (armed()) {
            boolean blink = (ticks / 10) % 2 == 0;
            status = Component.translatable("screen.ultrasplosive.creative_nuke.armed", remainingSeconds).getString();
            color = blink ? COLOR_RED : COLOR_RED_DARK;
        } else {
            status = Component.translatable("screen.ultrasplosive.creative_nuke.safe").getString();
            color = COLOR_GREEN_DARK;
        }
        // Right-aligned in the title bar, clear of the title and of the close button.
        int statusX = x0 + PANEL_W - BORDER - 24 - font.width(status);
        graphics.drawString(font, status, statusX, y0 + BORDER + 8, color, true);

        // Footer: what this yield actually does, in blocks.
        String footer = Component.translatable("screen.ultrasplosive.creative_nuke.footer",
            (int) Math.round(BlastScale.CRATER_RADIUS * settings.yield()), (int) Math.round(BlastScale.CRATER_DEPTH * settings.yield()),
            (int) Math.round(BlastScale.BLAST_WAVE_RADIUS * settings.yield()), (int) Math.round(BlastScale.THERMAL_RADIUS * settings.yield())).getString();
        graphics.drawString(font, footer, x0 + 18, y0 + PANEL_H - BORDER - 24, COLOR_DIM, false);
        String hint = Component.translatable("screen.ultrasplosive.creative_nuke.hint").getString();
        graphics.drawString(font, hint, x0 + 18, y0 + PANEL_H - BORDER - 13, 0xFF3F4A44, false);
    }

    // --- widgets ----------------------------------------------------------------------------------------------

    /** An on/off switch that reads like an indicator lamp. */
    private static final class ThemedToggle extends AbstractButton {
        private final BooleanSupplier state;
        private final String key;
        private final Runnable onToggle;

        ThemedToggle(int x, int y, int width, BooleanSupplier state, String key, Runnable onToggle) {
            super(x, y, width, 20, Component.empty());
            this.state = state;
            this.key = key;
            this.onToggle = onToggle;
        }

        @Override
        public void onPress() {
            onToggle.run();
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.LEVER_CLICK, 0.8F, 0.6F));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean on = state.getAsBoolean();
            boolean hot = isHoveredOrFocused();
            int x0 = getX();
            int y0 = getY();
            graphics.fill(x0, y0, x0 + width, y0 + height, hot ? COLOR_PANEL_LIGHT : 0xFF0B0F11);
            graphics.fill(x0, y0, x0 + width, y0 + 1, COLOR_EDGE);
            graphics.fill(x0, y0 + height - 1, x0 + width, y0 + height, COLOR_EDGE);
            // Indicator lamp.
            int lamp = on ? COLOR_GREEN : 0xFF2A3A2E;
            graphics.fill(x0 + 6, y0 + 6, x0 + 14, y0 + 14, 0xFF05080A);
            graphics.fill(x0 + 7, y0 + 7, x0 + 13, y0 + 13, lamp);
            if (on) {
                graphics.fill(x0 + 8, y0 + 8, x0 + 10, y0 + 10, 0xFFE2FFCF);
            }
            Component text = Component.translatable(key, Component.translatable(on
                ? "screen.ultrasplosive.creative_nuke.on" : "screen.ultrasplosive.creative_nuke.off"));
            graphics.drawString(Minecraft.getInstance().font, text, x0 + 20, y0 + (height - 8) / 2, on ? COLOR_TEXT : COLOR_DIM, true);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** The big red one. Launches when safe, aborts when armed. */
    private final class LaunchButton extends AbstractButton {
        LaunchButton(int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty());
        }

        @Override
        public void onPress() {
            if (armed()) {
                send(CreativeNukeBlock.PanelAction.ABORT);
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BEACON_DEACTIVATE, 0.7F, 1.3F));
            } else {
                send(CreativeNukeBlock.PanelAction.LAUNCH);
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.LEVER_CLICK, 1.0F, 0.5F));
            }
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean hot = isHoveredOrFocused();
            boolean abort = armed();
            int cx = getX() + width / 2;
            int cy = getY() + height / 2;
            int radius = Math.min(width, height) / 2;

            drawLaunchDisc(graphics, cx, cy, radius, hot, abort, ticks + partialTick);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    private final class CloseButton extends AbstractButton {
        CloseButton(int x, int y) {
            super(x, y, 12, 12, Component.literal("x"));
        }

        @Override
        public void onPress() {
            onClose();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean hot = isHoveredOrFocused();
            graphics.fill(getX(), getY(), getX() + width, getY() + height, hot ? COLOR_RED_DARK : 0xFF0B0F11);
            graphics.drawCenteredString(Minecraft.getInstance().font, "x", getX() + width / 2, getY() + 2, hot ? COLOR_TEXT : COLOR_DIM);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
