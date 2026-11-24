package dev.atomicbombs.client;

import dev.atomicbombs.block.BombPanels;
import dev.atomicbombs.block.CreativeNukeBlock;
import dev.atomicbombs.block.SeekerBlock;
import dev.atomicbombs.block.SundialBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** The bombs' control panels on the client: which screen each kind of bomb opens, and opening one. */
public final class Panels {
    private Panels() {
    }

    /** Has each kind of bomb block open its panel (see BombPanels). */
    public static void install() {
        BombPanels.setOpener(CreativeNukeBlock.class, anchor -> open(new CreativeNukeScreen(anchor)));
        BombPanels.setOpener(SeekerBlock.class, pos -> open(new SeekerScreen(pos)));
        BombPanels.setOpener(SundialBlock.class, anchor -> open(new SundialScreen(anchor)));
    }

    /** Shows a screen. */
    public static void open(Screen screen) {
        //? if >=26.2 {
        /*Minecraft.getInstance().gui.setScreen(screen);
        *///?} else {
        Minecraft.getInstance().setScreen(screen);
        //?}
    }
}
