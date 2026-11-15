package dev.atomicbombs.client;

import dev.atomicbombs.AtomicBombs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
//? if >=1.21.6
/*import net.minecraft.client.renderer.RenderPipelines;*/
//? if >=1.21.9
/*import net.minecraft.client.input.InputWithModifiers;*/
//? if <1.21.6
import com.mojang.blaze3d.systems.RenderSystem;

/** Drawing helpers shared by the bombs' control panel screens: discs, rings and hazard stripes. */
public final class PanelArt {
    private static final ResourceLocation HAZARD = ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "textures/gui/hazard.png");

    public static final int BORDER = 6;
    private static final ResourceLocation TREFOIL = ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "textures/gui/trefoil.png");
    private static final int COLOR_PANEL = 0xF00C1012;
    private static final int COLOR_PANEL_LIGHT = 0xFF171D20;
    private static final int COLOR_EDGE = 0xFF2B343A;
    private static final int COLOR_GREEN = 0xFF7CFF3A;
    private static final int COLOR_GREEN_DARK = 0xFF2E6B19;
    private static final int COLOR_TEXT = 0xFFD2DDCB;
    private static final int COLOR_DIM = 0xFF6F7D74;

    private PanelArt() {
    }

    /** Filled circle from scanlines; plenty good at GUI scale. */
    public static void drawDisc(GuiGraphics graphics, int cx, int cy, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int half = (int) Math.floor(Math.sqrt(radius * radius - dy * dy));
            graphics.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
        }
    }

    public static void drawRing(GuiGraphics graphics, int cx, int cy, int radius, int thickness, int color) {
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
    public static void drawHazardDisc(GuiGraphics graphics, int cx, int cy, int radius) {
        for (int dy = -radius; dy <= radius; dy++) {
            int half = (int) Math.floor(Math.sqrt(radius * radius - dy * dy));
            int y = cy + dy;
            for (int x = cx - half; x <= cx + half; x += 16) {
                int w = Math.min(16, cx + half + 1 - x);
                blit(graphics, HAZARD, x, y, Math.floorMod(x, 16), Math.floorMod(y, 8), w, 1, 16, 8, 0xFFFFFFFF);
            }
        }
    }

    /** Part of a texture, tinted with an ARGB colour (opaque white leaves it as it is). */
    private static void blit(
        GuiGraphics graphics, ResourceLocation texture, int x, int y, int u, int v, int width, int height,
        int textureWidth, int textureHeight, int color
    ) {
        //? if >=1.21.6 {
        /*graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, width, height, textureWidth, textureHeight, color);
        *///?} else {
        // This blit does not blend by itself, so without this the tint's alpha would be ignored.
        RenderSystem.enableBlend();
        graphics.setColor((color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F, (color >>> 24) / 255.0F);
        graphics.blit(texture, x, y, u, v, width, height, textureWidth, textureHeight);
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
        //?}
    }

    public static int blend(int from, int to, float t) {
        int a = (int) Mth.lerp(t, (from >>> 24) & 0xFF, (to >>> 24) & 0xFF);
        int r = (int) Mth.lerp(t, (from >>> 16) & 0xFF, (to >>> 16) & 0xFF);
        int g = (int) Mth.lerp(t, (from >>> 8) & 0xFF, (to >>> 8) & 0xFF);
        int b = (int) Mth.lerp(t, from & 0xFF, to & 0xFF);
        return a << 24 | r << 16 | g << 8 | b;
    }

    public static void drawHazardBand(GuiGraphics graphics, int x0, int y0, int x1, int y1) {
        for (int x = x0; x < x1; x += 16) {
            int w = Math.min(16, x1 - x);
            for (int y = y0; y < y1; y += 8) {
                int h = Math.min(8, y1 - y);
                blit(graphics, HAZARD, x, y, 0, 0, w, h, 16, 8, 0xFFFFFFFF);
            }
        }
    }
    /** The panel's hazard-striped frame, steel face, scanlines and pulsing trefoil watermark. */
    public static void drawFrame(GuiGraphics graphics, int x0, int y0, int x1, int y1, int ticks, float partialTick) {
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
        int size = 150;
        blit(graphics, TREFOIL, x1 - BORDER - size - 6, y1 - BORDER - size + 10, 0, 0, size, size, size, size,
            (int) (pulse * 255) << 24 | 0xFFFFFF);
    }

    /** The dark title strip with a green underline and the title in toxic green. */
    public static void drawTitleBar(GuiGraphics graphics, Font font, Component title, int x0, int y0, int x1) {
        graphics.fill(x0 + BORDER, y0 + BORDER + 1, x1 - BORDER, y0 + BORDER + 22, COLOR_PANEL_LIGHT);
        graphics.fill(x0 + BORDER, y0 + BORDER + 22, x1 - BORDER, y0 + BORDER + 23, COLOR_GREEN_DARK);
        graphics.drawString(font, title, x0 + 18, y0 + BORDER + 8, COLOR_GREEN, true);
    }

    /**
     * The big red button: a hazard ring around a steel bezel, then the domed red cap. {@code abort} is the lit,
     * pulsing state of an armed bomb; {@code time} is ticks plus partial tick.
     */
    public static void drawLaunchDisc(GuiGraphics graphics, int cx, int cy, int radius, boolean hot, boolean abort, float time) {
        drawDisc(graphics, cx, cy, radius, 0xFF101416);
        drawHazardDisc(graphics, cx, cy, radius - 2);
        drawDisc(graphics, cx, cy, radius - 8, COLOR_EDGE);
        drawDisc(graphics, cx, cy, radius - 10, 0xFF07090B);

        int cap = radius - 12;
        int pressed = hot ? 1 : 0;
        float pulse = abort ? 0.5F + 0.5F * Mth.sin(time * 0.45F) : 0.0F;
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

    /** A run of toxic ooze crawling down the panel face. */
    public static final class Drip {
        private float x;
        private float y;
        private float speed;
        private float width;
        private float maxLength;

        /** A drip already part-way down, so the panel opens with ooze on it rather than all of it starting at once. */
        public static Drip spawn(RandomSource random, int panelWidth) {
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

        public void tick(RandomSource random, int panelWidth, int panelHeight) {
            // Ooze slows as it stretches, then lets go and a new run starts somewhere else.
            y += speed * Math.max(0.25F, 1.0F - y / maxLength);
            if (y > maxLength || y > panelHeight - 2 * BORDER - 6) {
                reset(random, panelWidth);
            }
        }

        public void render(GuiGraphics graphics, int originX, int originY) {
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

    /**
     * A panel button: {@link #press} when clicked, {@link #draw} to show it. This is where the buttons meet the game's
     * widget calls, which 1.21.9 and 26.1 renamed.
     */
    public abstract static class PanelButton extends AbstractButton {
        protected PanelButton(int x, int y, int width, int height, Component message) {
            super(x, y, width, height, message);
        }

        protected abstract void press();

        protected abstract void draw(GuiGraphics graphics, float partialTick);

        @Override
        //? if >=1.21.9 {
        /*public void onPress(InputWithModifiers input) {
        *///?} else {
        public void onPress() {
        //?}
            press();
        }

        @Override
        //? if >=26.1 {
        /*protected void extractContents(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        *///?} else if >=1.21.11 {
        /*protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        *///?} else {
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        //?}
            draw(graphics, partialTick);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** The small "x" in a panel's title bar. */
    public static final class CloseButton extends PanelButton {
        private static final int COLOR_RED_DARK = 0xFF7A1611;
        private final Runnable onClose;

        public CloseButton(int x, int y, Runnable onClose) {
            super(x, y, 12, 12, Component.literal("x"));
            this.onClose = onClose;
        }

        @Override
        protected void press() {
            onClose.run();
        }

        @Override
        protected void draw(GuiGraphics graphics, float partialTick) {
            boolean hot = isHoveredOrFocused();
            graphics.fill(getX(), getY(), getX() + width, getY() + height, hot ? COLOR_RED_DARK : 0xFF0B0F11);
            graphics.drawCenteredString(Minecraft.getInstance().font, "x", getX() + width / 2, getY() + 2, hot ? COLOR_TEXT : COLOR_DIM);
        }
    }

    /** A slider drawn as a dark channel with a toxic green fill and a steel knob, all greyed out while inactive. */
    public abstract static class Slider extends AbstractSliderButton {
        protected Slider(int x, int y, int width, double value) {
            super(x, y, width, 20, Component.empty(), Mth.clamp(value, 0.0, 1.0));
            updateMessage();
        }

        protected abstract Component label();

        @Override
        protected void updateMessage() {
            setMessage(label());
        }

        @Override
        //? if >=26.1 {
        /*public void extractWidgetRenderState(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        *///?} else {
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        //?}
            int x0 = getX();
            int y0 = getY();
            int x1 = x0 + width;
            int y1 = y0 + height;
            boolean hot = active && isHoveredOrFocused();
            graphics.fill(x0, y0, x1, y1, 0xFF05080A);
            graphics.fill(x0, y0, x1, y0 + 1, COLOR_EDGE);
            graphics.fill(x0, y1 - 1, x1, y1, COLOR_EDGE);
            int fill = x0 + 1 + (int) Math.round((width - 2) * value);
            if (active) {
                graphics.fillGradient(x0 + 1, y0 + 1, fill, y1 - 1, hot ? 0xFF3E8B1F : 0xFF2E6B19, hot ? 0xFF7CFF3A : 0xFF5BC42A);
            } else {
                graphics.fill(x0 + 1, y0 + 1, fill, y1 - 1, 0xFF2A322D);
            }
            int knob = x0 + (int) Math.round((width - 6) * value);
            graphics.fill(knob, y0 - 1, knob + 6, y1 + 1, hot ? 0xFFE6ECE8 : active ? 0xFFB8C2BC : 0xFF5E6762);
            graphics.fill(knob + 2, y0 + 2, knob + 4, y1 - 2, 0xFF3A4347);
            Minecraft minecraft = Minecraft.getInstance();
            graphics.drawString(minecraft.font, getMessage(), x0 + 6, y0 + (height - 8) / 2, active ? COLOR_TEXT : COLOR_DIM, true);
        }
    }
}
