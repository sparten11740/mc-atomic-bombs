package dev.atomicbombs.client;

import dev.atomicbombs.AtomicBombs;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
//? if >=26.4
/*import net.minecraft.core.Holder;*/
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
//? if >=26.4
/*import net.minecraft.client.gui.GuiPipeline;*/
//? if >=1.21.6 && <26.4
/*import net.minecraft.client.renderer.RenderPipelines;*/
//? if >=1.21.9
/*import net.minecraft.client.input.InputWithModifiers;*/
//? if <1.21.6
import com.mojang.blaze3d.systems.RenderSystem;

/** What the bombs' control panel screens share: their palette, discs, rings, hazard stripes and widgets. */
public final class PanelArt {
    /** The yellow and black hazard stripes: a 16 by 8 tile repeated, so a whole band or disc line is one draw. */
    private static final ResourceLocation HAZARD = AtomicBombs.id("textures/gui/hazard.png");
    /** The hazard texture's size, a whole number of tiles each way. */
    private static final int HAZARD_WIDTH = 512;
    private static final int HAZARD_HEIGHT = 256;

    /** How wide the hazard-striped frame round a panel is, in GUI pixels. */
    public static final int BORDER = 6;
    /** The radiation trefoil watermarked on every panel. */
    private static final ResourceLocation TREFOIL = AtomicBombs.id("textures/gui/trefoil.png");
    // The panels' palette, shared by every panel screen.
    /** The panel's face, nearly opaque. */
    static final int COLOR_PANEL = 0xF00C1012;
    /** Raised strips on the face: the title bar, a hovered lamp. */
    static final int COLOR_PANEL_LIGHT = 0xFF171D20;
    /** Steel edges and bezels. */
    static final int COLOR_EDGE = 0xFF2B343A;
    /** Toxic green: titles and lit lamps. */
    static final int COLOR_GREEN = 0xFF7CFF3A;
    /** Unlit green: the title's underline and a safe bomb's status. */
    static final int COLOR_GREEN_DARK = 0xFF2E6B19;
    /** Ordinary text. */
    static final int COLOR_TEXT = 0xFFD2DDCB;
    /** Text for what is off or inactive. */
    static final int COLOR_DIM = 0xFF6F7D74;
    /** Warning red, an armed bomb's status at its brightest. */
    static final int COLOR_RED = 0xFFFF3B2F;
    /** Dark red, the other half of the armed status's blink. */
    static final int COLOR_RED_DARK = 0xFF7A1611;
    /** Caution yellow, for figures that should stand out: Sundial's yield. */
    static final int COLOR_YELLOW = 0xFFE8C83C;
    /** The hint line at the foot of a panel, barely off the face. */
    static final int COLOR_HINT = 0xFF3F4A44;

    private PanelArt() {
    }

    /** Filled circle from scanlines; plenty good at GUI scale. */
    public static void drawDisc(GuiGraphics graphics, int cx, int cy, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int half = (int) Math.floor(Math.sqrt(radius * radius - dy * dy));
            graphics.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
        }
    }

    /** A circle's outline, thickness pixels deep, from scanlines like {@link #drawDisc}. */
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
            int x = cx - half;
            int y = cy + dy;
            blit(graphics, HAZARD, x, y, Math.floorMod(x, 16), Math.floorMod(y, 8), 2 * half + 1, 1, HAZARD_WIDTH, HAZARD_HEIGHT,
                0xFFFFFFFF);
        }
    }

    /** Part of a texture at its own size, tinted with an ARGB colour (opaque white leaves it as it is). */
    private static void blit(
        GuiGraphics graphics, ResourceLocation texture, int x, int y, int u, int v, int width, int height,
        int textureWidth, int textureHeight, int color
    ) {
        blitScaled(graphics, texture, x, y, width, height, u, v, width, height, textureWidth, textureHeight, color);
    }

    /**
     * Part of a texture (u, v and the region's size) drawn at a size of its own and tinted with an ARGB colour; for the
     * panels and the HUD alike.
     */
    static void blitScaled(
        GuiGraphics graphics, ResourceLocation texture, int x, int y, int width, int height, float u, float v,
        int regionWidth, int regionHeight, int textureWidth, int textureHeight, int color
    ) {
        //? if >=1.21.6 {
        /*graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, width, height, regionWidth, regionHeight,
            textureWidth, textureHeight, color);
        *///?} else {
        // This blit does not blend by itself, so without this the tint's alpha would be ignored.
        RenderSystem.enableBlend();
        // Setting the colour flushes what is drawn so far, so it is only set for a real tint.
        boolean tinted = color != 0xFFFFFFFF;
        if (tinted) {
            graphics.setColor((color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F, (color >>> 24) / 255.0F);
        }
        graphics.blit(texture, x, y, width, height, u, v, regionWidth, regionHeight, textureWidth, textureHeight);
        if (tinted) {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
        RenderSystem.disableBlend();
        //?}
    }

    /** An ARGB colour a share of the way from one to another. */
    public static int blend(int from, int to, float share) {
        int alpha = (int) Mth.lerp(share, (from >>> 24) & 0xFF, (to >>> 24) & 0xFF);
        int red = (int) Mth.lerp(share, (from >>> 16) & 0xFF, (to >>> 16) & 0xFF);
        int green = (int) Mth.lerp(share, (from >>> 8) & 0xFF, (to >>> 8) & 0xFF);
        int blue = (int) Mth.lerp(share, from & 0xFF, to & 0xFF);
        return alpha << 24 | red << 16 | green << 8 | blue;
    }

    /** Hazard stripes filling a rectangle: one draw for a panel's band, more only past the texture's size. */
    public static void drawHazardBand(GuiGraphics graphics, int x0, int y0, int x1, int y1) {
        for (int x = x0; x < x1; x += HAZARD_WIDTH) {
            for (int y = y0; y < y1; y += HAZARD_HEIGHT) {
                blit(graphics, HAZARD, x, y, 0, 0, Math.min(HAZARD_WIDTH, x1 - x), Math.min(HAZARD_HEIGHT, y1 - y),
                    HAZARD_WIDTH, HAZARD_HEIGHT, 0xFFFFFFFF);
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
        /** Where the run hangs from, across the panel. */
        private float x;
        /** How far down it has crawled. */
        private float y;
        /** How fast it crawls while short. */
        private float speed;
        /** How wide the run is. */
        private float width;
        /** How long it stretches before it lets go. */
        private float maxLength;

        /** A drip already part-way down, so the panel opens with ooze on it rather than all of it starting at once. */
        public static Drip spawn(RandomSource random, int panelWidth) {
            Drip drip = new Drip();
            drip.reset(random, panelWidth);
            drip.y = random.nextFloat() * 120;
            return drip;
        }

        /** Starts a new run at the top, somewhere across the panel. */
        private void reset(RandomSource random, int panelWidth) {
            x = BORDER + 8 + random.nextFloat() * (panelWidth - 2 * BORDER - 16);
            y = 0;
            speed = 0.12F + random.nextFloat() * 0.25F;
            width = 2 + random.nextInt(3);
            maxLength = 40 + random.nextFloat() * 110;
        }

        /** Crawls a tick further, or starts over once it is long enough or reaches the bottom of the face. */
        public void tick(RandomSource random, int panelWidth, int panelHeight) {
            // Ooze slows as it stretches, then lets go and a new run starts somewhere else.
            y += speed * Math.max(0.25F, 1.0F - y / maxLength);
            if (y > maxLength || y > panelHeight - 2 * BORDER - 6) {
                reset(random, panelWidth);
            }
        }

        /** Draws the run hanging from the top of the panel's face, at originX and originY. */
        public void render(GuiGraphics graphics, int originX, int originY) {
            int px = originX + Math.round(x);
            int top = originY;
            int bottom = originY + Math.round(y);
            int runWidth = Math.round(width);
            if (bottom <= top) {
                return;
            }
            // Glow, body, highlight, blob.
            graphics.fill(px - 1, top, px + runWidth + 1, bottom + 1, 0x2240FF20);
            graphics.fillGradient(px, top, px + runWidth, bottom, 0x6050E030, 0xCC7CFF3A);
            graphics.fill(px, top, px + 1, bottom - 2, 0x40CFFFB0);
            int blob = runWidth + 2;
            graphics.fill(px - 1, bottom - 1, px + runWidth + 1, bottom + blob - 1, 0xE07CFF3A);
            graphics.fill(px, bottom + blob - 1, px + runWidth, bottom + blob, 0xE07CFF3A);
            graphics.fill(px, bottom, px + 1, bottom + 1, 0x90E8FFD8);
        }
    }

    /**
     * A panel button: {@link #press} when clicked, {@link #draw} to show it. This is where the buttons meet the game's
     * widget calls, which 1.21.9 and 26.1 renamed.
     */
    public abstract static class PanelButton extends AbstractButton {
        /** A button at x and y of the given size; message is what narration reads out. */
        protected PanelButton(int x, int y, int width, int height, Component message) {
            super(x, y, width, height, message);
        }

        /** What the button does when clicked or activated from the keyboard. */
        protected abstract void press();

        /** Draws the button where it is, lit while hovered or focused as it sees fit. */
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
        //? if >=26.4 {
        /*protected void extractContents(GuiGraphics graphics) {
            float partialTick = graphics.partialTicks();
        *///?} else if >=26.1 {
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

    /** The colour of an armed bomb's status readout, blinking, or of a safe one's. */
    static int statusColor(boolean armed, int ticks) {
        return !armed ? COLOR_GREEN_DARK : (ticks / 10) % 2 == 0 ? COLOR_RED : COLOR_RED_DARK;
    }

    /**
     * A switch that reads like an indicator lamp, lit while its option is on: a toggle, a checkbox or a radio button.
     * It may carry a picture as well as its label, so a panel works for players who cannot read yet.
     */
    static final class LampButton extends PanelButton {
        /** The picture beside the label, or null for none. */
        @Nullable
        private final ItemStack icon;
        /** Whether its option is on, asked each frame. */
        private final BooleanSupplier on;
        /** The label, asked each frame so it can change with the option. */
        private final Supplier<Component> label;
        /** What a click does: flips or picks the option. */
        private final Runnable onPress;

        /** A lamp 20 pixels high at x and y, with an optional item for its picture. */
        LampButton(int x, int y, int width, @Nullable Item icon, BooleanSupplier on, Supplier<Component> label, Runnable onPress) {
            super(x, y, width, 20, Component.empty());
            this.icon = icon != null ? new ItemStack(icon) : null;
            this.on = on;
            this.label = label;
            this.onPress = onPress;
        }

        @Override
        protected void press() {
            onPress.run();
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                //? if >=26.4 {
                /*Holder.direct(SoundEvents.LEVER_CLICK),
                *///?} else {
                SoundEvents.LEVER_CLICK,
                //?}
                0.8F, 0.6F));
        }

        @Override
        protected void draw(GuiGraphics graphics, float partialTick) {
            boolean lit = on.getAsBoolean();
            int x0 = getX();
            int y0 = getY();
            graphics.fill(x0, y0, x0 + width, y0 + height, isHoveredOrFocused() ? COLOR_PANEL_LIGHT : 0xFF0B0F11);
            graphics.fill(x0, y0, x0 + width, y0 + 1, COLOR_EDGE);
            graphics.fill(x0, y0 + height - 1, x0 + width, y0 + height, COLOR_EDGE);
            graphics.fill(x0 + 6, y0 + 6, x0 + 14, y0 + 14, 0xFF05080A);
            graphics.fill(x0 + 7, y0 + 7, x0 + 13, y0 + 13, lit ? COLOR_GREEN : 0xFF2A3A2E);
            if (lit) {
                graphics.fill(x0 + 8, y0 + 8, x0 + 10, y0 + 10, 0xFFE2FFCF);
            }
            int textX = x0 + 20;
            if (icon != null) {
                graphics.renderItem(icon, x0 + 18, y0 + 2);
                textX = x0 + 37;
            }
            graphics.drawString(Minecraft.getInstance().font, label.get(), textX, y0 + (height - 8) / 2, lit ? COLOR_TEXT : COLOR_DIM, true);
        }
    }

    /**
     * The big red one: arms the bomb when it is safe, aborts the countdown when it is armed. `arm` says whether it did
     * anything (a seeker with nothing to hunt does not), and only then does the lever click.
     */
    static final class LaunchButton extends PanelButton {
        /** Whether the bomb is counting down. */
        private final BooleanSupplier armed;
        /** Arms the bomb; false if there was nothing to arm. */
        private final BooleanSupplier arm;
        /** Aborts the countdown. */
        private final Runnable abort;
        /** The screen's tick count, for the armed button's pulse. */
        private final IntSupplier ticks;

        /** The button at x and y, the disc as large as fits its width and height. */
        LaunchButton(int x, int y, int width, int height, BooleanSupplier armed, BooleanSupplier arm, Runnable abort, IntSupplier ticks) {
            super(x, y, width, height, Component.empty());
            this.armed = armed;
            this.arm = arm;
            this.abort = abort;
            this.ticks = ticks;
        }

        @Override
        protected void press() {
            if (armed.getAsBoolean()) {
                abort.run();
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                    //? if >=26.4 {
                    /*Holder.direct(SoundEvents.BEACON_DEACTIVATE),
                    *///?} else {
                    SoundEvents.BEACON_DEACTIVATE,
                    //?}
                    0.7F, 1.3F));
            } else if (arm.getAsBoolean()) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                    //? if >=26.4 {
                    /*Holder.direct(SoundEvents.LEVER_CLICK),
                    *///?} else {
                    SoundEvents.LEVER_CLICK,
                    //?}
                    1.0F, 0.5F));
            }
        }

        @Override
        protected void draw(GuiGraphics graphics, float partialTick) {
            drawLaunchDisc(graphics, getX() + width / 2, getY() + height / 2, Math.min(width, height) / 2,
                isHoveredOrFocused(), armed.getAsBoolean(), ticks.getAsInt() + partialTick);
        }
    }

    /** The small "x" in a panel's title bar. */
    public static final class CloseButton extends PanelButton {
        /** What closing does: usually closes the screen. */
        private final Runnable onClose;

        /** A 12 by 12 button at x and y. */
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
        /** A slider 20 pixels high at x and y, set to value from 0 to 1. */
        protected Slider(int x, int y, int width, double value) {
            super(x, y, width, 20, Component.empty(), Math.clamp(value, 0.0, 1.0));
            updateMessage();
        }

        /** The text on the slider for its current value, such as the name of the setting and what it is set to. */
        protected abstract Component label();

        /** Shows the label for the current value; the game calls this whenever the value moves. */
        @Override
        protected void updateMessage() {
            setMessage(label());
        }

        /** The channel, the green fill up to the value, the knob and the label. */
        @Override
        //? if >=26.4 {
        /*public void extractWidgetRenderState(GuiGraphics graphics) {
        *///?} else if >=26.1 {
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
