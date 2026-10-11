package dev.ultrasplosive.client;

import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.block.CreativeNukeBlock;
import dev.ultrasplosive.block.CreativeNukeBlockEntity;
import dev.ultrasplosive.explosion.BlastScale;
import dev.ultrasplosive.explosion.NukeSettings;
import dev.ultrasplosive.network.CreativeNukePayload;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The creative Fat Man's control panel: a modal overlay with a yield slider and the other detonation settings,
 * a big launch button, and enough radioactive set dressing to feel like a bad idea.
 */
public final class CreativeNukeScreen extends Screen {
    private static final ResourceLocation TREFOIL = ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "textures/gui/trefoil.png");
    private static final ResourceLocation HAZARD = ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "textures/gui/hazard.png");

    private static final int PANEL_W = 312;
    private static final int PANEL_H = 214;
    private static final int BORDER = 6;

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
        int sliderWidth = 196;
        addRenderableWidget(new ThemedSlider(left, panelY + 54, sliderWidth,
            (settings.yield() - NukeSettings.MIN_YIELD) / (NukeSettings.MAX_YIELD - NukeSettings.MIN_YIELD)) {
            @Override
            protected Component label() {
                return Component.translatable("screen.ultrasplosive.creative_nuke.yield",
                    String.format("%.2f", settings.yield()), (int) Math.round(BlastScale.CRATER_RADIUS * settings.yield()));
            }

            @Override
            protected void applyValue() {
                double yield = NukeSettings.MIN_YIELD + value * (NukeSettings.MAX_YIELD - NukeSettings.MIN_YIELD);
                update(settings.withYield(Math.round(yield * 20) / 20.0));
            }
        });
        addRenderableWidget(new ThemedSlider(left, panelY + 84, sliderWidth,
            (settings.fuseSeconds() - NukeSettings.MIN_FUSE) / (double) (NukeSettings.MAX_FUSE - NukeSettings.MIN_FUSE)) {
            @Override
            protected Component label() {
                return Component.translatable("screen.ultrasplosive.creative_nuke.fuse", settings.fuseSeconds());
            }

            @Override
            protected void applyValue() {
                int seconds = (int) Math.round(NukeSettings.MIN_FUSE + value * (NukeSettings.MAX_FUSE - NukeSettings.MIN_FUSE));
                update(settings.withFuseSeconds(seconds));
            }
        });
        addRenderableWidget(new ThemedSlider(left, panelY + 114, sliderWidth,
            settings.falloutMinutes() / (double) NukeSettings.MAX_FALLOUT) {
            @Override
            protected Component label() {
                return settings.falloutMinutes() == 0
                    ? Component.translatable("screen.ultrasplosive.creative_nuke.fallout_off")
                    : Component.translatable("screen.ultrasplosive.creative_nuke.fallout", settings.falloutMinutes());
            }

            @Override
            protected void applyValue() {
                update(settings.withFalloutMinutes((int) Math.round(value * NukeSettings.MAX_FALLOUT)));
            }
        });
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

        // Hazard-striped frame, then the dark steel face.
        drawHazardBand(graphics, x0, y0, x1, y0 + BORDER);
        drawHazardBand(graphics, x0, y1 - BORDER, x1, y1);
        drawHazardBand(graphics, x0, y0 + BORDER, x0 + BORDER, y1 - BORDER);
        drawHazardBand(graphics, x1 - BORDER, y0 + BORDER, x1, y1 - BORDER);
        graphics.fill(x0 + BORDER, y0 + BORDER, x1 - BORDER, y1 - BORDER, COLOR_PANEL);
        graphics.fill(x0 + BORDER, y0 + BORDER, x1 - BORDER, y0 + BORDER + 1, COLOR_EDGE);
        graphics.fill(x0 + BORDER, y1 - BORDER - 1, x1 - BORDER, y1 - BORDER, COLOR_EDGE);

        // Faint scanlines so the face reads as a lit console rather than flat paint.
        for (int y = y0 + BORDER + 2; y < y1 - BORDER; y += 3) {
            graphics.fill(x0 + BORDER, y, x1 - BORDER, y + 1, 0x14000000);
        }

        // Big trefoil watermark, pulsing gently.
        float pulse = 0.10F + 0.04F * Mth.sin((ticks + partialTick) * 0.08F);
        graphics.setColor(1.0F, 1.0F, 1.0F, pulse);
        int size = 150;
        graphics.blit(TREFOIL, x1 - BORDER - size - 6, y1 - BORDER - size + 10, 0, 0, size, size, size, size);
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);

        // Title bar.
        graphics.fill(x0 + BORDER, y0 + BORDER + 1, x1 - BORDER, y0 + BORDER + 22, COLOR_PANEL_LIGHT);
        graphics.fill(x0 + BORDER, y0 + BORDER + 22, x1 - BORDER, y0 + BORDER + 23, COLOR_GREEN_DARK);
        graphics.drawString(font, Component.translatable("screen.ultrasplosive.creative_nuke.title"), x0 + 18, y0 + BORDER + 8, COLOR_GREEN, true);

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
        int statusX = x0 + PANEL_W - 18 - 76 - 8 - font.width(status);
        graphics.drawString(font, status, statusX, y0 + BORDER + 8, color, true);

        // Footer: what this yield actually does, in blocks.
        String footer = Component.translatable("screen.ultrasplosive.creative_nuke.footer",
            (int) Math.round(BlastScale.CRATER_RADIUS * settings.yield()), (int) Math.round(BlastScale.CRATER_DEPTH * settings.yield()),
            (int) Math.round(BlastScale.BLAST_WAVE_RADIUS * settings.yield()), (int) Math.round(BlastScale.THERMAL_RADIUS * settings.yield())).getString();
        graphics.drawString(font, footer, x0 + 18, y0 + PANEL_H - BORDER - 24, COLOR_DIM, false);
        String hint = Component.translatable("screen.ultrasplosive.creative_nuke.hint").getString();
        graphics.drawString(font, hint, x0 + 18, y0 + PANEL_H - BORDER - 13, 0xFF3F4A44, false);
    }

    /** Filled circle from scanlines; plenty good at GUI scale. */
    private static void drawDisc(GuiGraphics graphics, int cx, int cy, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int half = (int) Math.floor(Math.sqrt(radius * radius - dy * dy));
            graphics.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
        }
    }

    private static void drawRing(GuiGraphics graphics, int cx, int cy, int radius, int thickness, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int outer = (int) Math.floor(Math.sqrt(radius * radius - dy * dy));
            int innerRadius = radius - thickness;
            int inner = Math.abs(dy) < innerRadius ? (int) Math.floor(Math.sqrt(innerRadius * innerRadius - dy * dy)) : -1;
            if (inner < 0) {
                graphics.fill(cx - outer, cy + dy, cx + outer + 1, cy + dy + 1, color);
            } else {
                graphics.fill(cx - outer, cy + dy, cx - inner, cy + dy + 1, color);
                graphics.fill(cx + inner + 1, cy + dy, cx + outer + 1, cy + dy + 1, color);
            }
        }
    }

    /** Hazard stripes clipped to a circle: the striped texture drawn one scanline at a time. */
    private static void drawHazardDisc(GuiGraphics graphics, int cx, int cy, int radius) {
        for (int dy = -radius; dy <= radius; dy++) {
            int half = (int) Math.floor(Math.sqrt(radius * radius - dy * dy));
            int y = cy + dy;
            for (int x = cx - half; x <= cx + half; x += 16) {
                int w = Math.min(16, cx + half + 1 - x);
                graphics.blit(HAZARD, x, y, Math.floorMod(x, 16), Math.floorMod(y, 8), w, 1, 16, 8);
            }
        }
    }

    private static int blend(int from, int to, float t) {
        int a = (int) Mth.lerp(t, (from >>> 24) & 0xFF, (to >>> 24) & 0xFF);
        int r = (int) Mth.lerp(t, (from >>> 16) & 0xFF, (to >>> 16) & 0xFF);
        int g = (int) Mth.lerp(t, (from >>> 8) & 0xFF, (to >>> 8) & 0xFF);
        int b = (int) Mth.lerp(t, from & 0xFF, to & 0xFF);
        return a << 24 | r << 16 | g << 8 | b;
    }

    private void drawHazardBand(GuiGraphics graphics, int x0, int y0, int x1, int y1) {
        for (int x = x0; x < x1; x += 16) {
            int w = Math.min(16, x1 - x);
            for (int y = y0; y < y1; y += 8) {
                int h = Math.min(8, y1 - y);
                graphics.blit(HAZARD, x, y, 0, 0, w, h, 16, 8);
            }
        }
    }

    // --- set dressing -----------------------------------------------------------------------------------------

    /** A run of toxic ooze crawling down the panel face. */
    private static final class Drip {
        private float x;
        private float y;
        private float speed;
        private float width;
        private float maxLength;

        /** A drip already part-way down, so the panel opens with ooze on it rather than all of it starting at once. */
        static Drip spawn(RandomSource random, int panelWidth) {
            Drip drip = new Drip();
            drip.reset(random, panelWidth);
            drip.y = random.nextFloat() * 120;
            return drip;
        }

        private void reset(RandomSource random, int panelWidth) {
            x = BORDER + 8 + random.nextFloat() * (panelWidth - 2 * BORDER - 16);
            y = 0;
            speed = 0.12F + random.nextFloat() * 0.25F;
            width = 2 + random.nextInt(3);
            maxLength = 40 + random.nextFloat() * 110;
        }

        void tick(RandomSource random, int panelWidth, int panelHeight) {
            // Ooze slows as it stretches, then lets go and a new run starts somewhere else.
            y += speed * Math.max(0.25F, 1.0F - y / maxLength);
            if (y > maxLength || y > panelHeight - 2 * BORDER - 6) {
                reset(random, panelWidth);
            }
        }

        void render(GuiGraphics graphics, int originX, int originY) {
            int px = originX + Math.round(x);
            int top = originY;
            int bottom = originY + Math.round(y);
            int w = Math.round(width);
            if (bottom <= top) {
                return;
            }
            // Glow, body, highlight, blob.
            graphics.fill(px - 1, top, px + w + 1, bottom + 1, 0x2240FF20);
            graphics.fillGradient(px, top, px + w, bottom, 0x6050E030, 0xCC7CFF3A);
            graphics.fill(px, top, px + 1, bottom - 2, 0x40CFFFB0);
            int blob = w + 2;
            graphics.fill(px - 1, bottom - 1, px + w + 1, bottom + blob - 1, 0xE07CFF3A);
            graphics.fill(px, bottom + blob - 1, px + w, bottom + blob, 0xE07CFF3A);
            graphics.fill(px, bottom, px + 1, bottom + 1, 0x90E8FFD8);
        }
    }

    // --- widgets ----------------------------------------------------------------------------------------------

    /** A slider drawn as a dark channel with a toxic green fill and a steel knob. */
    private abstract static class ThemedSlider extends AbstractSliderButton {
        ThemedSlider(int x, int y, int width, double value) {
            super(x, y, width, 20, Component.empty(), Mth.clamp(value, 0.0, 1.0));
            updateMessage();
        }

        protected abstract Component label();

        @Override
        protected void updateMessage() {
            setMessage(label());
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x0 = getX();
            int y0 = getY();
            int x1 = x0 + width;
            int y1 = y0 + height;
            boolean hot = isHoveredOrFocused();
            graphics.fill(x0, y0, x1, y1, 0xFF05080A);
            graphics.fill(x0, y0, x1, y0 + 1, COLOR_EDGE);
            graphics.fill(x0, y1 - 1, x1, y1, COLOR_EDGE);
            int fill = x0 + 1 + (int) Math.round((width - 2) * value);
            graphics.fillGradient(x0 + 1, y0 + 1, fill, y1 - 1, hot ? 0xFF3E8B1F : 0xFF2E6B19, hot ? 0xFF7CFF3A : 0xFF5BC42A);
            int knob = x0 + (int) Math.round((width - 6) * value);
            graphics.fill(knob, y0 - 1, knob + 6, y1 + 1, hot ? 0xFFE6ECE8 : 0xFFB8C2BC);
            graphics.fill(knob + 2, y0 + 2, knob + 4, y1 - 2, 0xFF3A4347);
            Minecraft minecraft = Minecraft.getInstance();
            graphics.drawString(minecraft.font, getMessage(), x0 + 6, y0 + (height - 8) / 2, COLOR_TEXT, true);
        }
    }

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

            // Hazard ring around a steel bezel, then the domed red cap. No lettering: it is obvious what it does.
            drawDisc(graphics, cx, cy, radius, 0xFF101416);
            drawHazardDisc(graphics, cx, cy, radius - 2);
            drawDisc(graphics, cx, cy, radius - 8, COLOR_EDGE);
            drawDisc(graphics, cx, cy, radius - 10, 0xFF07090B);

            int cap = radius - 12;
            int pressed = hot ? 1 : 0;
            float pulse = abort ? 0.5F + 0.5F * Mth.sin((ticks + partialTick) * 0.45F) : 0.0F;
            int base = abort ? blend(0xFFB01E15, 0xFFFF6A5A, pulse) : (hot ? 0xFFE8362B : 0xFFC9281F);
            int shadow = abort ? blend(0xFF5A0C08, 0xFF9A1C14, pulse) : 0xFF6E120C;
            drawDisc(graphics, cx, cy + 2, cap, shadow);
            drawDisc(graphics, cx, cy + pressed, cap, base);
            // Soft highlight on the upper left of the dome.
            drawDisc(graphics, cx - cap / 3, cy - cap / 3 + pressed, cap / 3, abort ? 0x66FFE0D8 : 0x55FFD8D0);
            drawDisc(graphics, cx - cap / 3, cy - cap / 3 + pressed, cap / 6, 0x66FFFFFF);
            if (abort) {
                // Lit ring so an armed bomb reads as live even without text.
                drawRing(graphics, cx, cy, radius - 9, 2, blend(0xFF3A1A0A, 0xFFFFC040, pulse));
            }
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
