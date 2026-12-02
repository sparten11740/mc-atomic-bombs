package dev.atomicbombs.client;

import static dev.atomicbombs.client.PanelArt.BORDER;
import static dev.atomicbombs.client.PanelArt.drawFrame;
import static dev.atomicbombs.client.PanelArt.drawTitleBar;

import dev.atomicbombs.client.PanelArt.CloseButton;
import dev.atomicbombs.client.PanelArt.Drip;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;

/**
 * A bomb's control panel screen, whichever bomb: the panel in the middle of the screen with its frame, title bar and
 * close button, ooze dripping from the top edge, an optional Geiger counter ticking while it is open, and closing by
 * itself once the bomb is gone. The panel art is drawn with the background, behind the widgets, and the readouts over
 * them; the game runs on behind it. This is also where the screen meets the game's render calls, which 26.1 renamed.
 */
abstract class PanelScreen extends Screen {
    /** The panel's width in GUI pixels, frame included. */
    protected static final int PANEL_W = 312;
    /** The panel's height in GUI pixels, frame included. */
    protected static final int PANEL_H = 214;

    /** For the ooze, and anything else on the panel that wants to vary. */
    protected final RandomSource random = RandomSource.create();
    /** The runs of ooze crawling down the face. */
    private final List<Drip> drips = new ArrayList<>();
    /** How many runs of ooze the panel has. */
    private final int dripCount;
    /** Whether a Geiger counter ticks while the panel is open. */
    private final boolean geigerTicks;
    /** The Geiger counter while it ticks. */
    private GeigerLoopSound geiger;
    /** Ticks since the panel opened, for blinking and pulsing. */
    protected int ticks;
    /** The panel's left edge on the screen. */
    protected int panelX;
    /** The panel's top edge on the screen. */
    protected int panelY;

    /** A panel with some drips of ooze, and a Geiger counter ticking while it is open if asked for. */
    protected PanelScreen(Component title, int dripCount, boolean geigerTicks) {
        super(title);
        this.dripCount = dripCount;
        this.geigerTicks = geigerTicks;
    }

    /** Whether the bomb the panel is for is still there: once it is gone (gone off, armed away, taken apart), it closes. */
    protected abstract boolean bombPresent();

    /** What the title bar says. */
    protected abstract Component panelTitle();

    /** Reads the bomb's settings and adds the panel's own widgets, once panelX and panelY are set. */
    protected abstract void addControls();

    /** Section labels and the like, over the frame and under the ooze and the widgets. */
    protected void renderLabels(GuiGraphics graphics) {
    }

    /** Readouts over the widgets. */
    protected abstract void renderOverlay(GuiGraphics graphics);

    /** Whatever else the panel follows each tick while its bomb is there. */
    protected void tickPanel() {
    }

    /** Centres the panel and adds its widgets; the first time, also starts the ooze and the Geiger counter. */
    @Override
    protected final void init() {
        panelX = (width - PANEL_W) / 2;
        panelY = (height - PANEL_H) / 2;
        addControls();
        addRenderableWidget(new CloseButton(panelX + PANEL_W - BORDER - 16, panelY + BORDER + 2, this::onClose));
        if (drips.isEmpty()) {
            for (int i = 0; i < dripCount; i++) {
                drips.add(Drip.spawn(random, PANEL_W));
            }
        }
        if (geigerTicks && geiger == null) {
            geiger = new GeigerLoopSound();
            Minecraft.getInstance().getSoundManager().play(geiger);
        }
    }

    /** Closes once the bomb has gone; otherwise ticks the panel and its ooze. */
    @Override
    public final void tick() {
        ticks++;
        if (!bombPresent()) {
            onClose();
            return;
        }
        tickPanel();
        for (Drip drip : drips) {
            drip.tick(random, PANEL_W, PANEL_H);
        }
    }

    /** Stops the Geiger counter as the screen closes. */
    @Override
    public void removed() {
        if (geiger != null) {
            geiger.requestStop();
            geiger = null;
        }
        super.removed();
    }

    /** The hint along the bottom of the panel. */
    protected void drawHint(GuiGraphics graphics, Component hint) {
        graphics.drawString(font, hint, panelX + 18, panelY + PANEL_H - BORDER - 13, PanelArt.COLOR_HINT, false);
    }

    /** The frame, the title bar, the panel's labels and the ooze, under the widgets. */
    private void renderPanel(GuiGraphics graphics, float partialTick) {
        drawFrame(graphics, panelX, panelY, panelX + PANEL_W, panelY + PANEL_H, ticks, partialTick);
        drawTitleBar(graphics, font, panelTitle(), panelX, panelY, panelX + PANEL_W);
        renderLabels(graphics);
        for (Drip drip : drips) {
            drip.render(graphics, panelX, panelY + BORDER);
        }
    }

    // The panel goes in with the background: drawn any earlier, the background's blur would smear it.
    //? if >=26.4 {
    /*@Override
    public void extractBackground(GuiGraphics graphics) {
        super.extractBackground(graphics);
        renderPanel(graphics, graphics.partialTicks());
    }

    @Override
    public void extractRenderState(GuiGraphics graphics) {
        super.extractRenderState(graphics);
        renderOverlay(graphics);
    }
    *///?} else if >=26.1 {
    /*@Override
    public void extractBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics, partialTick);
    }

    @Override
    public void extractRenderState(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        renderOverlay(graphics);
    }
    *///?} else {
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics, partialTick);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderOverlay(graphics);
    }
    //?}

    /** The game runs on behind the panel, so a countdown can be watched from it. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
