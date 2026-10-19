package dev.ultrasplosive.client;

import static dev.ultrasplosive.client.PanelArt.BORDER;
import static dev.ultrasplosive.client.PanelArt.drawFrame;
import static dev.ultrasplosive.client.PanelArt.drawLaunchDisc;
import static dev.ultrasplosive.client.PanelArt.drawTitleBar;

import dev.ultrasplosive.block.SundialBlockEntity;
import dev.ultrasplosive.client.PanelArt.CloseButton;
import dev.ultrasplosive.client.PanelArt.Drip;
import dev.ultrasplosive.client.PanelArt.PanelButton;
import dev.ultrasplosive.network.SundialPanelPayload;
import dev.ultrasplosive.platform.ClientPlatform;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;

/**
 * Sundial's control panel: what it is, what it will do, and the big red button that arms it (and, armed, aborts
 * the countdown). Only creative players can actually arm it; the server checks.
 */
public final class SundialScreen extends PanelScreen {
    private static final int PANEL_W = 312;
    private static final int PANEL_H = 214;

    private static final int COLOR_TEXT = 0xFFD2DDCB;
    private static final int COLOR_DIM = 0xFF6F7D74;
    private static final int COLOR_RED = 0xFFFF3B2F;
    private static final int COLOR_RED_DARK = 0xFF7A1611;
    private static final int COLOR_GREEN_DARK = 0xFF2E6B19;
    private static final int COLOR_YELLOW = 0xFFE8C83C;

    private final BlockPos anchor;
    private final RandomSource random = RandomSource.create();
    private final List<Drip> drips = new ArrayList<>();
    private int ticks;
    private int panelX;
    private int panelY;

    public SundialScreen(BlockPos anchor) {
        super(Component.translatable("screen.ultrasplosive.sundial"));
        this.anchor = anchor;
    }

    @Override
    protected void init() {
        panelX = (width - PANEL_W) / 2;
        panelY = (height - PANEL_H) / 2;
        addRenderableWidget(new LaunchButton(panelX + PANEL_W - 18 - 96, panelY + 50, 96, 120));
        addRenderableWidget(new CloseButton(panelX + PANEL_W - BORDER - 16, panelY + BORDER + 2, this::onClose));
        if (drips.isEmpty()) {
            for (int i = 0; i < 9; i++) {
                drips.add(Drip.spawn(random, PANEL_W));
            }
        }
    }

    @Override
    public void tick() {
        ticks++;
        if (entity() == null) {
            // Sundial is gone: it went off, or someone took it apart.
            onClose();
            return;
        }
        for (Drip drip : drips) {
            drip.tick(random, PANEL_W, PANEL_H);
        }
    }

    @Nullable
    private SundialBlockEntity entity() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && minecraft.level.getBlockEntity(anchor) instanceof SundialBlockEntity entity ? entity : null;
    }

    private boolean armed() {
        SundialBlockEntity entity = entity();
        return entity != null && entity.isArmed();
    }

    private long remainingSeconds() {
        SundialBlockEntity entity = entity();
        Minecraft minecraft = Minecraft.getInstance();
        if (entity == null || minecraft.level == null) {
            return 0;
        }
        return (entity.remainingTicks(minecraft.level.getGameTime()) + 19) / 20;
    }

    @Override
    protected void renderPanel(GuiGraphics graphics, float partialTick) {
        int x0 = panelX;
        int y0 = panelY;
        drawFrame(graphics, x0, y0, x0 + PANEL_W, y0 + PANEL_H, ticks, partialTick);
        drawTitleBar(graphics, font, Component.translatable("screen.ultrasplosive.sundial.title"), x0, y0, x0 + PANEL_W);
        for (Drip drip : drips) {
            drip.render(graphics, x0, y0 + BORDER);
        }
    }

    @Override
    protected void renderOverlay(GuiGraphics graphics) {
        int x0 = panelX + 18;
        int y0 = panelY;
        graphics.drawString(font, Component.translatable("screen.ultrasplosive.sundial.yield"), x0, y0 + 50, COLOR_YELLOW, true);
        graphics.drawString(font, Component.translatable("screen.ultrasplosive.sundial.warning"), x0, y0 + 74, COLOR_TEXT, false);
        graphics.drawString(font, Component.translatable("screen.ultrasplosive.sundial.warning_clear"), x0, y0 + 88, COLOR_DIM, false);
        Component status;
        int color;
        if (armed()) {
            boolean blink = (ticks / 10) % 2 == 0;
            status = Component.translatable("screen.ultrasplosive.sundial.armed", remainingSeconds());
            color = blink ? COLOR_RED : COLOR_RED_DARK;
        } else {
            status = Component.translatable("screen.ultrasplosive.sundial.safe");
            color = COLOR_GREEN_DARK;
        }
        graphics.drawString(font, status, x0, y0 + 124, color, true);
        graphics.drawString(font, Component.translatable("screen.ultrasplosive.sundial.hint"),
            x0, y0 + PANEL_H - BORDER - 13, 0xFF3F4A44, false);
    }

    /** The big red one: arms Sundial when it is safe, aborts the countdown when it is armed. */
    private final class LaunchButton extends PanelButton {
        LaunchButton(int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty());
        }

        @Override
        protected void press() {
            boolean abort = armed();
            ClientPlatform.sendToServer(new SundialPanelPayload(anchor, !abort));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                abort ? SoundEvents.BEACON_DEACTIVATE : SoundEvents.LEVER_CLICK, abort ? 0.7F : 1.0F, abort ? 1.3F : 0.4F));
        }

        @Override
        protected void draw(GuiGraphics graphics, float partialTick) {
            drawLaunchDisc(graphics, getX() + width / 2, getY() + height / 2, Math.min(width, height) / 2,
                isHoveredOrFocused(), armed(), ticks + partialTick);
        }
    }
}
