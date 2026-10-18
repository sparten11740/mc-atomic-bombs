package dev.ultrasplosive.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * A bomb's control panel screen: the panel art is drawn with the background, behind the widgets, and the readouts
 * over them. The panel leaves the game running behind it. This is where the screen meets the game's render calls,
 * which 26.1 renamed.
 */
abstract class PanelScreen extends Screen {
    protected PanelScreen(Component title) {
        super(title);
    }

    /** The frame and the labels, under the widgets. */
    protected abstract void renderPanel(GuiGraphics graphics, float partialTick);

    /** Readouts over the widgets. */
    protected abstract void renderOverlay(GuiGraphics graphics);

    // The panel goes in with the background: drawn any earlier, the background's blur would smear it.
    //? if >=26.1 {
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

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
